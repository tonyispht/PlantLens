package com.plantlens

/* Is the picture good enough to judge? Works on the square the model sees. Pure Kotlin. */

enum class Flaw(val tip: String, val why: String) {
    DARK("Too dark · turn on the light", "The picture is very dark."),
    BLURRY("Blurry · hold still, tap to focus", "The picture is blurry."),
    SMALL("Move closer · fill the square", "The plant fills only a small part of the picture."),
}

private const val SIDE = 192
private const val TILE = 24             // 8 x 8 tiles
private const val DARK_MEAN = 50f       // 0..255
private const val DARK_HIGH = 115f      // a flower against black is not a dark picture: its bright parts stay bright
private const val BLUR_EDGE = 22f       // 99 in 100 sharp plant photos are above 26
private const val TILE_DETAIL = 5.0f    // mean step between neighbouring pixels in a tile with something in it
private const val SMALL_SHARE = 0.22f   // of the tiles

/** Grey picture of a square ARGB image of side [n], area-averaged down to [SIDE]. */
private fun grey(px: IntArray, n: Int): FloatArray {
    val out = FloatArray(SIDE * SIDE)
    for (y in 0 until SIDE) {
        val y0 = y * n / SIDE
        val y1 = maxOf(y0 + 1, (y + 1) * n / SIDE)
        for (x in 0 until SIDE) {
            val x0 = x * n / SIDE
            val x1 = maxOf(x0 + 1, (x + 1) * n / SIDE)
            var sum = 0f
            for (sy in y0 until y1) for (sx in x0 until x1) {
                val p = px[sy * n + sx]
                sum += 0.299f * ((p shr 16) and 255) + 0.587f * ((p shr 8) and 255) + 0.114f * (p and 255)
            }
            out[y * SIDE + x] = sum / ((y1 - y0) * (x1 - x0))
        }
    }
    return out
}

class Measure(val brightness: Float, val high: Float, val edge: Float, val busy: Float)

fun measure(px: IntArray, n: Int): Measure {
    val g = grey(px, n)
    var total = 0f
    val levels = IntArray(256)
    for (v in g) { total += v; levels[v.toInt().coerceIn(0, 255)]++ }
    var high = 0
    var below = 0
    while (high < 255 && below < g.size * 0.98) { below += levels[high]; high++ }
    val step = FloatArray((SIDE / TILE) * (SIDE / TILE))
    val jumps = IntArray(256)
    var count = 0
    for (y in 0 until SIDE - 1) for (x in 0 until SIDE - 1) {
        val i = y * SIDE + x
        val d = maxOf(kotlin.math.abs(g[i + 1] - g[i]), kotlin.math.abs(g[i + SIDE] - g[i]))
        step[(y / TILE) * (SIDE / TILE) + x / TILE] += d
        jumps[d.toInt().coerceIn(0, 255)]++
        count++
    }
    // The 98th percentile of pixel-to-pixel steps: high wherever anything at all is in focus.
    var seen = 0
    var edge = 0
    while (edge < 255 && seen < count * 0.98) { seen += jumps[edge]; edge++ }
    val busy = step.count { it / (TILE * TILE) >= TILE_DETAIL }.toFloat() / step.size
    return Measure(total / g.size, high.toFloat(), edge.toFloat(), busy)
}

/** The one thing most worth fixing, or null when the picture is usable. */
fun flaw(m: Measure): Flaw? = when {
    m.brightness < DARK_MEAN && m.high < DARK_HIGH -> Flaw.DARK
    m.edge < BLUR_EDGE -> Flaw.BLURRY
    m.busy < SMALL_SHARE -> Flaw.SMALL
    else -> null
}

fun flaw(px: IntArray, n: Int): Flaw? = flaw(measure(px, n))
