package com.plantlens

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ln

/* What grows where and when, from iNaturalist observation counts per map cell. Pure Kotlin. */

/** [bonus] is added to the model's score for each label. [status] per label: 0 unknown, 1 native, 2 introduced. */
class Local(val bonus: FloatArray, val status: ByteArray)

private const val STRENGTH = 0.6f        // how much local records count against what the picture shows
private const val SEASON_WEIGHT = 0.5f
private const val OTHER_LIFE_COUNT = 20f // animals and fungi are treated like a moderately common plant

class Regions(data: ByteArray) {
    private class Cell(
        val s: Float, val w: Float, val n: Float, val e: Float,
        val all: IntArray, val seasons: Array<IntArray>?, val introduced: IntArray, val native: IntArray,
    )

    private val cells: List<Cell>

    init {
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        fun u16() = b.short.toInt() and 0xFFFF
        fun counts() = IntArray(b.int * 2) { u16() }
        fun ids() = IntArray(b.int) { u16() }
        cells = List(b.int) {
            val s = b.float; val w = b.float; val n = b.float; val e = b.float
            val seasonal = b.get().toInt() == 1
            val all = counts()
            val seasons = if (seasonal) Array(4) { counts() } else null
            Cell(s, w, n, e, all, seasons, ids(), ids())
        }
    }

    private fun find(lat: Double, lng: Double) =
        cells.firstOrNull { lat >= it.s && lat < it.n && lng >= it.w && lng < it.e && it.all.size >= 60 }

    private fun season(month: Int) = if (month == 12 || month <= 2) 0 else (month - 3) / 3 + 1

    /** Label numbers of the plants most recorded around the spot at this time of year, commonest first. */
    fun nearby(lat: Double, lng: Double, month: Int): IntArray? {
        val cell = find(lat, lng) ?: return null
        // Only detailed cells are split by season; elsewhere, and where a season is thin, use the whole year.
        val counts = cell.seasons?.get(season(month))?.takeIf { it.size >= 80 } ?: cell.all
        return (counts.indices step 2).sortedByDescending { counts[it + 1] }.map { counts[it] }.toIntArray()
    }

    /** Null when there are no records for the spot. [month] is 1..12. Detailed cells are listed first. */
    fun at(lat: Double, lng: Double, month: Int, plant: BooleanArray): Local? {
        val cell = find(lat, lng) ?: return null
        val count = FloatArray(plant.size)
        val season = cell.seasons?.get(season(month))
        val weight = if (season != null) SEASON_WEIGHT else 0f
        for (i in cell.all.indices step 2) count[cell.all[i]] += (1 - weight) * cell.all[i + 1]
        if (season != null) for (i in season.indices step 2) count[season[i]] += weight * 4 * season[i + 1]
        val most = count.maxOrNull() ?: 0f
        val bonus = FloatArray(plant.size) {
            STRENGTH * ln((1f + if (plant[it]) count[it] else OTHER_LIFE_COUNT) / (1f + most))
        }
        val status = ByteArray(plant.size)
        for (i in cell.native) status[i] = 1
        for (i in cell.introduced) status[i] = 2
        return Local(bonus, status)
    }
}
