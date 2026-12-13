package com.plantlens

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.InflaterInputStream

/*
 * The offline plant pages and reference photos. Each file is a table of (label number, offset,
 * length) followed by one record per plant, so a single page is read without loading the rest.
 */
class Pak(private val read: (offset: Long, length: Int) -> ByteArray) {
    private val at = HashMap<Int, LongArray>()

    init {
        val count = ByteBuffer.wrap(read(0, 4)).order(ByteOrder.LITTLE_ENDIAN).int
        val table = ByteBuffer.wrap(read(4, count * 12)).order(ByteOrder.LITTLE_ENDIAN)
        repeat(count) {
            val label = table.int
            val offset = table.int.toLong()
            at[label] = longArrayOf(offset, table.int.toLong())
        }
    }

    val size get() = at.size
    fun has(label: Int) = label in at
    fun record(label: Int): ByteArray? = at[label]?.let { read(it[0], it[1].toInt()) }
}

/** Text about one species, or about its genus when the species has no article ([ofGenus]). */
class Page(
    val article: String, val ofGenus: Boolean, val summary: String, val description: String,
    val habitat: String, val uses: String, val toxicity: String, val culture: String, val history: String,
    val bloomText: String, val bloom: IntArray?,
)

/** A plant's flowering records by month, plus its text. Either part may be missing. */
fun readPage(pak: Pak, label: Int): Page? {
    val packed = pak.record(label) ?: return null
    val o = JSONObject(InflaterInputStream(ByteArrayInputStream(packed)).readBytes().toString(Charsets.UTF_8))
    val months = o.optJSONArray("m")?.let { a -> IntArray(12) { a.getInt(it) } }
    return Page(
        o.optString("w"), o.optBoolean("g"), o.optString("s"), o.optString("d"), o.optString("h"), o.optString("u"),
        o.optString("x"), o.optString("c"), o.optString("y"), o.optString("b"), months,
    )
}

/** Months (1..12) in which flowering is commonly recorded: at least a quarter of the busiest month. */
fun bloomMonths(counts: IntArray?): List<Int> {
    val c = counts ?: return emptyList()
    val most = c.max()
    if (c.sum() < 20) return emptyList()      // too few records to say anything
    return (1..12).filter { c[it - 1] * 4 >= most }
}

private val MONTHS = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")

/** "Apr to Jun", "Nov to Feb", "Mar, Sep to Oct". */
fun monthRange(months: List<Int>): String {
    if (months.isEmpty()) return ""
    if (months.size == 12) return "All year"
    val set = months.toSet()
    // Start each run at a month whose predecessor is not in the set, so runs may wrap past December.
    val starts = months.filter { (if (it == 1) 12 else it - 1) !in set }
    return starts.joinToString(", ") { first ->
        var last = first
        while ((last % 12) + 1 in set) last = (last % 12) + 1
        if (last == first) MONTHS[first - 1] else "${MONTHS[first - 1]} to ${MONTHS[last - 1]}"
    }
}

class Photo(val jpeg: ByteArray, val credit: String)

fun readPhotos(pak: Pak, label: Int): List<Photo> {
    val b = ByteBuffer.wrap(pak.record(label) ?: return emptyList()).order(ByteOrder.LITTLE_ENDIAN)
    return List(b.get().toInt()) {
        val credit = ByteArray(b.short.toInt() and 0xFFFF).also { b.get(it) }
        val jpeg = ByteArray(b.int).also { b.get(it) }
        Photo(jpeg, credit.toString(Charsets.UTF_8))
    }
}

/**
 * A [Pak] stored at some position inside a larger file. [open] gives a fresh stream on that file and the
 * position. Every read opens and closes its own: a stream held on to can be closed by Android's memory
 * cleanup while the app still wants it.
 */
fun streamPak(open: () -> Pair<FileInputStream, Long>): Pak = Pak { offset, length ->
    val (stream, start) = open()
    stream.use {
        val b = ByteBuffer.allocate(length)
        while (b.hasRemaining()) if (it.channel.read(b, start + offset + b.position()) < 0) break
        b.array()
    }
}
