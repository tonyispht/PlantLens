package com.plantlens

import kotlin.math.exp
import kotlin.math.sqrt

/* Pure Kotlin (no Android imports) so the same code is tested on a desktop JVM. */

const val INPUT = 224
private const val DIM = 768
private const val INDEX_SCALE = 400.3408f   // int8 value = float * INDEX_SCALE
private val MEAN = floatArrayOf(0.48145466f, 0.4578275f, 0.40821073f)
private val STD = floatArrayOf(0.26862954f, 0.26130258f, 0.27577711f)

/** Square ARGB image of side [n] -> normalised CHW floats at 224x224, area-averaged to avoid aliasing. */
fun preprocess(px: IntArray, n: Int, out: FloatArray = FloatArray(3 * INPUT * INPUT)): FloatArray {
    val step = n.toFloat() / INPUT
    for (y in 0 until INPUT) {
        val y0 = y * step
        val y1 = (y0 + maxOf(step, 1f)).coerceAtMost(n.toFloat())
        for (x in 0 until INPUT) {
            val x0 = x * step
            val x1 = (x0 + maxOf(step, 1f)).coerceAtMost(n.toFloat())
            var r = 0f; var g = 0f; var b = 0f; var w = 0f
            var sy = y0.toInt()
            while (sy < y1 && sy < n) {
                val wy = minOf(y1, sy + 1f) - maxOf(y0, sy.toFloat())
                var sx = x0.toInt()
                while (sx < x1 && sx < n) {
                    val a = wy * (minOf(x1, sx + 1f) - maxOf(x0, sx.toFloat()))
                    val p = px[sy * n + sx]
                    r += a * ((p shr 16) and 255); g += a * ((p shr 8) and 255); b += a * (p and 255); w += a
                    sx++
                }
                sy++
            }
            val i = y * INPUT + x
            out[i] = (r / w / 255f - MEAN[0]) / STD[0]
            out[INPUT * INPUT + i] = (g / w / 255f - MEAN[1]) / STD[1]
            out[2 * INPUT * INPUT + i] = (b / w / 255f - MEAN[2]) / STD[2]
        }
    }
    return out
}

/** kind: 1 = plant, 0 = other living thing, 2 = household object / scenery */
class Label(val kind: Int, val sci: String, val common: String, val genus: String, val family: String, val order: String) {
    val title: String get() = if (common.isEmpty()) sci else common.replaceFirstChar { it.uppercase() }
}

class Guess(val label: Label, val prob: Float)

enum class Level { NO_PLANT, OTHER_LIFE, SPECIES, GENUS, FAMILY, UNSURE }

class Hazard(val danger: Danger, val name: String)

class PetHazard(val fact: PetFact, val name: String)

enum class Origin { UNKNOWN, NATIVE, INTRODUCED, INVASIVE }

class Result(
    val level: Level, val prob: Float, val name: String, val top: List<Guess>,
    val hazard: Hazard? = null, val origin: Origin = Origin.UNKNOWN, val pet: PetHazard? = null,
)

class Identifier(labelLines: List<String>, private val index: ByteArray) {
    private val labels = labelLines.map { val f = it.split('\t'); Label(f[0].toInt(), f[1], f[2], f[3], f[4], f[5]) }
    private var smooth: FloatArray? = null

    init { require(index.size == labels.size * DIM) { "index/label mismatch" } }

    val plantCount = labels.count { it.kind == 1 }
    private val bySci = labels.filter { it.kind == 1 }.associateBy { it.sci }
    fun label(i: Int): Label = labels[i]
    private val indexes by lazy { HashMap<String, Int>().also { m -> labels.forEachIndexed { i, l -> if (l.kind == 1) m[l.sci] = i } } }
    fun indexOf(l: Label): Int = indexes[l.sci] ?: -1
    private val genera by lazy { labels.filter { it.kind == 1 }.groupBy { it.genus } }
    fun inGenus(genus: String, most: Int): List<Label> = genera[genus].orEmpty().take(most)
    fun find(sci: String): Label? = bySci[sci]
    val plants = BooleanArray(labels.size) { labels[it].kind == 1 }

    /** What is known about the user's surroundings; null means weigh every species equally. */
    var local: Local? = null

    fun reset() { smooth = null }

    /** True when the last live reading was of something clearly different from the one before. */
    var changed = false
        private set

    /** Blend with recent frames; start over when the camera is clearly looking at something else. */
    fun identify(embedding: FloatArray): Result {
        val v = normalize(embedding.copyOf())
        val prev = smooth
        val same = prev != null && dot(prev, v) > 0.80f
        changed = prev != null && !same
        if (prev != null && same) {
            for (i in v.indices) v[i] = 0.4f * v[i] + 0.6f * prev[i]
            normalize(v)
        }
        smooth = v
        return rank(v)
    }

    /** Judge a single still photo on its own, without touching the live smoothing. */
    fun identifyOnce(embedding: FloatArray): Result = rank(normalize(embedding.copyOf()))

    /** One answer from several views of the same plant (leaf, bark, fruit ...). */
    fun identifyTogether(embeddings: List<FloatArray>): Result {
        val sum = FloatArray(DIM)
        for (e in embeddings) {
            val v = normalize(e.copyOf())
            for (i in sum.indices) sum[i] += v[i]
        }
        return rank(normalize(sum))
    }

    private fun rank(v: FloatArray): Result {
        val sim = FloatArray(labels.size)
        var offset = 0
        for (row in labels.indices) {
            var s = 0f
            for (i in 0 until DIM) s += v[i] * index[offset + i]
            sim[row] = s / INDEX_SCALE
            offset += DIM
        }
        var bestPlant = -1f; var bestObject = -1f; var bestLiving = -1f
        for (i in sim.indices) when (labels[i].kind) {
            1 -> if (sim[i] > bestPlant) bestPlant = sim[i]
            2 -> if (sim[i] > bestObject) bestObject = sim[i]
        }
        for (i in sim.indices) if (labels[i].kind != 2 && sim[i] > bestLiving) bestLiving = sim[i]
        // Real plant photos beat every household-object description by a clear margin.
        if (bestLiving - bestObject < 0.04f || bestLiving < 0.65f) return Result(Level.NO_PLANT, 0f, "", emptyList())

        val prob = FloatArray(labels.size)
        var total = 0f
        for (i in sim.indices) if (labels[i].kind != 2) {
            prob[i] = 100f * (sim[i] - bestLiving) + (local?.bonus?.get(i) ?: 0f)
        }
        var peak = -Float.MAX_VALUE
        for (i in sim.indices) if (labels[i].kind != 2 && prob[i] > peak) peak = prob[i]
        for (i in sim.indices) if (labels[i].kind != 2) {
            prob[i] = exp(prob[i] - peak); total += prob[i]
        }
        var plantMass = 0f
        var bestOther = -1
        for (i in prob.indices) {
            prob[i] /= total
            if (labels[i].kind == 1) plantMass += prob[i]
            else if (labels[i].kind == 0 && (bestOther < 0 || prob[i] > prob[bestOther])) bestOther = i
        }
        if (plantMass < 0.5f) {
            val o = labels[bestOther]
            return Result(Level.OTHER_LIFE, 1f - plantMass, o.title, emptyList())
        }

        val genus = HashMap<String, Float>()
        val family = HashMap<String, Float>()
        val best = ArrayList<Int>()
        for (i in prob.indices) {
            val l = labels[i]
            if (l.kind != 1) continue
            genus.merge(l.genus, prob[i], Float::plus)
            if (l.family.isNotEmpty()) family.merge(l.family, prob[i], Float::plus)
            if (best.size < 3 || prob[i] > prob[best.last()]) {
                best.add(i); best.sortByDescending { prob[it] }
                if (best.size > 3) best.removeAt(3)
            }
        }
        val top = best.map { Guess(labels[it], prob[it]) }
        val hazard = among(prob, HAZARDS, { it.threshold }, { it.ordinal })?.let { Hazard(it.first, it.second) }
        val pet = among(prob, PET_HAZARDS, { it.threshold }, { if (it.deadly) 0 else 1 })?.let { PetHazard(it.first, it.second) }
        val g = genus.maxByOrNull { it.value }!!
        val f = family.maxByOrNull { it.value }
        return when {
            top[0].prob >= 0.5f ->
                Result(Level.SPECIES, top[0].prob, top[0].label.title, top, hazard, origin(best[0]), pet)
            g.value >= 0.6f -> Result(Level.GENUS, g.value, g.key, top, hazard, pet = pet)
            f != null && f.value >= 0.6f -> Result(Level.FAMILY, f.value, f.key, top, hazard, pet = pet)
            else -> Result(Level.UNSURE, top[0].prob, "", top, hazard, pet = pet)
        }
    }

    private fun origin(i: Int): Origin = when (local?.status?.get(i)?.toInt()) {
        1 -> Origin.NATIVE
        2 -> if (labels[i].sci in INVASIVE) Origin.INVASIVE else Origin.INTRODUCED
        else -> Origin.UNKNOWN
    }

    /**
     * The most serious listed thing that is a real possibility, even if it is not the top answer,
     * with the name of its likeliest member. [severity] orders them, lowest first.
     */
    private fun <T> among(prob: FloatArray, listed: Map<String, T>, threshold: (T) -> Float, severity: (T) -> Int): Pair<T, String>? {
        val mass = HashMap<String, Float>()
        val strongest = HashMap<String, Int>()
        for (i in prob.indices) {
            val l = labels[i]
            if (l.kind != 1 || prob[i] <= 0f) continue
            val key = when { l.sci in listed -> l.sci; l.genus in listed -> l.genus; else -> continue }
            mass.merge(key, prob[i], Float::plus)
            val s = strongest[key]
            if (s == null || prob[i] > prob[s]) strongest[key] = i
        }
        val real = mass.filter { it.value >= threshold(listed.getValue(it.key)) }
        val worst = real.keys.minWithOrNull(compareBy<String> { severity(listed.getValue(it)) }.thenByDescending { real.getValue(it) })
            ?: return null
        return listed.getValue(worst) to labels[strongest.getValue(worst)].title
    }

    private fun dot(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s }

    private fun normalize(v: FloatArray): FloatArray {
        val n = sqrt(dot(v, v))
        for (i in v.indices) v[i] /= n
        return v
    }
}

enum class Tone { GOOD, FAIR, WEAK, NONE }

class Alternative(val name: String, val sci: String, val percent: Int)

/** Everything shown for one identification, both on screen and printed on a saved photo. */
class CardInfo(
    val chip: String, val tone: Tone, val percent: Int?, val title: String,
    val subtitle: String, val detail: String, val others: List<Alternative>,
    val hazard: String? = null, val origin: Origin = Origin.UNKNOWN, val pet: String? = null,
    val twin: String? = null,
)

private fun pct(p: Float) = (p * 100).toInt()

private fun warning(r: Result, banner: String, name: String) =
    "$banner · ${if (r.level == Level.SPECIES && name == r.name) name else "could be $name"}"

fun humanWarning(r: Result): String? = r.hazard?.let { warning(r, it.danger.banner, it.name) }

fun petWarning(r: Result): String? = r.pet?.let { warning(r, it.fact.banner, it.name) }

fun card(r: Result): CardInfo {
    val c = plainCard(r)
    return CardInfo(c.chip, c.tone, c.percent, c.title, c.subtitle, c.detail, c.others,
        humanWarning(r), r.origin, petWarning(r), twinWarning(r))
}

/** The dangerous plant this one is mistaken for, whether or not the model thought of it. */
fun twinWarning(r: Result): String? = lookAlikes(contenders(r)).firstOrNull { !it.seenIsDangerous }?.banner

private fun plainCard(r: Result): CardInfo {
    fun alternatives(g: List<Guess>) =
        g.filter { it.prob >= 0.02f }.map { Alternative(it.label.title, it.label.sci, pct(it.prob)) }
    return when (r.level) {
        Level.NO_PLANT -> CardInfo("NO PLANT", Tone.NONE, null, "No plant detected",
            "", "Fill the frame with a leaf, flower, fruit or bark.", emptyList())
        Level.OTHER_LIFE -> CardInfo("NOT A PLANT", Tone.NONE, null, r.name,
            "", "This looks like something else that is alive.", emptyList())
        Level.SPECIES -> {
            val l = r.top[0].label
            val sure = r.prob >= 0.8f
            CardInfo(if (sure) "CONFIDENT" else "LIKELY", if (sure) Tone.GOOD else Tone.FAIR, pct(r.prob), l.title,
                l.sci, "Family ${l.family}  ·  Order ${l.order}", alternatives(r.top.drop(1)))
        }
        Level.GENUS -> CardInfo("GENUS ONLY", Tone.FAIR, pct(r.prob), r.name,
            "Species not certain", "Family ${r.top[0].label.family}", alternatives(r.top))
        Level.FAMILY -> CardInfo("FAMILY ONLY", Tone.WEAK, pct(r.prob), r.name,
            "Species not certain", "Get closer to a leaf or flower.", alternatives(r.top))
        Level.UNSURE -> CardInfo("NOT SURE", Tone.WEAK, null, "Not sure",
            "", "Compare the guesses, or retake a single leaf or flower.", alternatives(r.top))
    }
}

/**
 * The preview fills the view by centre-cropping the camera picture. Returns [x, y, side] of the
 * camera pixels lying under the on-screen square.
 */
fun squareInFrame(viewW: Int, viewH: Int, left: Float, top: Float, side: Float, frameW: Int, frameH: Int): IntArray {
    val scale = maxOf(viewW.toFloat() / frameW, viewH.toFloat() / frameH)
    val s = (side / scale).toInt().coerceIn(1, minOf(frameW, frameH))
    val x = ((left - (viewW - frameW * scale) / 2) / scale).toInt().coerceIn(0, frameW - s)
    val y = ((top - (viewH - frameH * scale) / 2) / scale).toInt().coerceIn(0, frameH - s)
    return intArrayOf(x, y, s)
}

/**
 * Keeps the live panel readable. Raw readings arrive about once a second and can disagree, so the
 * panel only changes when a new answer has held up, and never faster than [MIN_SHOW_MS].
 */
class Steady {
    private val recent = ArrayDeque<Result>()
    private var shown: Result? = null
    private var shownAt = 0L

    fun reset() { recent.clear(); shown = null }

    /** Returns the reading to display now, or null to leave the panel as it is. */
    fun offer(r: Result, now: Long): Result? {
        recent.addLast(r)
        while (recent.size > 5) recent.removeFirst()
        val current = shown
        if (current == null) {
            // First answer: show it quickly if it is clearly right or has been seen twice.
            val clear = r.level == Level.SPECIES && r.prob >= 0.85f
            return if (clear || agreeing(r, 3) >= 2) accept(r, now) else null
        }
        // A warning is not made to wait: show it as soon as two readings raise it.
        fun raised(has: (Result) -> Boolean) = has(r) && !has(current) && recent.toList().takeLast(3).count(has) >= 2
        if (raised { it.hazard != null } || raised { it.pet?.fact?.deadly == true }) {
            return accept(r, now)
        }
        if (now - shownAt < MIN_SHOW_MS) return null
        if (key(r) == key(current)) {
            // Same answer: leave the text alone unless the confidence has really moved.
            return if (kotlin.math.abs(r.prob - current.prob) >= 0.15f && agreeing(r, 3) == 3) accept(r, now) else null
        }
        // Losing the identification takes longer than replacing it with a different one.
        val vague = r.level == Level.NO_PLANT || r.level == Level.UNSURE || isBroader(r, current)
        val enough = if (vague) agreeing(r, 4) == 4 else agreeing(r, 4) >= 3
        return if (enough) accept(r, now) else null
    }

    /** Puts a reading up straight away, as the starting point for later changes. */
    fun accept(r: Result, now: Long): Result { shown = r; shownAt = now; return r }

    private fun key(r: Result) = "${r.level}:${r.name}"

    private fun agreeing(r: Result, window: Int) = recent.toList().takeLast(window).count { key(it) == key(r) }

    private fun isBroader(r: Result, than: Result): Boolean {
        val l = than.top.firstOrNull()?.label ?: return false
        return (r.level == Level.GENUS && r.name == l.genus) || (r.level == Level.FAMILY && r.name == l.family)
    }

    private companion object { const val MIN_SHOW_MS = 2500L }
}

/**
 * A new plant has to stay in view for [LOOK_MS] before it is named, so the answer rests on several
 * readings and the user can see how long to hold still.
 */
class Countdown {
    enum class Phase { IDLE, STARTED, COUNTING, FINISHED, SETTLED }

    private var until = 0L
    private var settled: String? = null     // the answer given for the plant now in view
    private var blank = 0

    fun reset() { until = 0; settled = null; blank = 0 }

    fun remaining(now: Long) = (until - now).coerceAtLeast(0)

    fun offer(r: Result, changed: Boolean, now: Long): Phase {
        if (r.level == Level.NO_PLANT) {
            // One bad frame is forgiven; two in a row mean the plant has gone.
            if (++blank >= 2) { until = 0; settled = null }
            return if (until > 0) Phase.COUNTING else Phase.IDLE
        }
        blank = 0
        val answer = "${r.level}:${r.name}"
        val moved = changed && (until > 0 || answer != settled)
        if (moved || (until == 0L && settled == null)) {
            until = now + LOOK_MS
            settled = null
            return Phase.STARTED
        }
        if (until == 0L) return Phase.SETTLED
        if (now < until) return Phase.COUNTING
        until = 0
        settled = answer
        return Phase.FINISHED
    }

    companion object { const val LOOK_MS = 3000L }
}

/** The card while the countdown runs. A warning does not wait for it. */
fun lookingCard(warning: String?, pet: String? = null) = CardInfo("LOOKING", Tone.NONE, null, "Hold it there", "",
    "Keep the plant in the square until the count ends.", emptyList(), warning, pet = pet)
