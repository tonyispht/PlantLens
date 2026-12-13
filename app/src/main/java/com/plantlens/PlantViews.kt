package com.plantlens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/* The "which plant is it" screen and the page about one plant. */

/** A full-screen scrolling page with a title bar, shared by the two screens below. */
open class Sheet(context: Context) : LinearLayout(context) {
    val close = pillButton("Close")
    private val heading = context.label(20f, Palette.INK, true)
    protected val body = LinearLayout(context).apply { orientation = VERTICAL; setPadding(context.dp(16), 0, context.dp(16), context.dp(28)) }
    private val scroll = ScrollView(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.SOLID)
        isClickable = true
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(context.dp(20), context.dp(8), context.dp(12), context.dp(8)) }
        head.addView(heading, LayoutParams(0, -2, 1f))
        head.addView(close, LayoutParams(context.dp(68), context.dp(38)))
        addView(head, LayoutParams(-1, -2))
        scroll.addView(body)
        addView(scroll, LayoutParams(-1, 0, 1f))
    }

    protected fun start(title: String) {
        heading.text = title
        body.removeAllViews()
        scroll.scrollTo(0, 0)
    }

    protected fun add(v: View, top: Int = 8, width: Int = -1, height: Int = -2) =
        body.addView(v, LayoutParams(width, height).apply { topMargin = context.dp(top) })

    fun text(words: CharSequence, size: Float = 14f, color: Int = Palette.INK, bold: Boolean = false) =
        context.label(size, color, bold).apply {
            text = words
            maxLines = Int.MAX_VALUE
            ellipsize = null
            setLineSpacing(0f, 1.25f)
        }

    protected fun section(title: String) = add(text(title, 16f, Palette.LEAF, true), 20)

    protected fun box(stroke: Int = Palette.LINE, top: Int = 8): LinearLayout {
        val v = LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
            background = rounded(Palette.SURFACE, context.dp(16).toFloat(), stroke, context.dp(1))
        }
        add(v, top)
        return v
    }

    protected fun banner(words: String, fill: Int) {
        add(text(words, 14f, Palette.SOLID, true).apply {
            setPadding(context.dp(12), context.dp(9), context.dp(12), context.dp(9))
            background = rounded(fill, context.dp(10).toFloat())
        }, 8)
    }

    fun pillButton(name: String, fill: Int = Palette.SURFACE, ink: Int = Palette.INK) = context.label(14f, ink, true).apply {
        text = name
        gravity = Gravity.CENTER
        background = rounded(fill, context.dp(22).toFloat(), Palette.LINE, context.dp(1))
        isClickable = true
    }

    fun thumb(picture: Bitmap?, side: Int) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = rounded(0xFF1B2A20.toInt(), context.dp(12).toFloat())
        clipToOutline = true
        setImageBitmap(picture)
        layoutParams = LayoutParams(context.dp(side), context.dp(side))
    }
}

/** One of the model's guesses, ready to draw. */
class Candidate(val label: Label, val percent: Int, val picture: Bitmap?)

class Warned(val twin: Twin, val picture: Bitmap?, val other: Label?)

class CompareData(
    val verdict: String, val tone: Tone, val flaw: Flaw?, val candidates: List<Candidate>,
    val warnings: List<Warned>,
)

/** The top three, how sure the app is of each, and anything dangerous they could be mistaken for. */
class CompareScreen(context: Context) : Sheet(context) {
    var onOpen: (Label) -> Unit = {}

    fun show(d: CompareData) {
        start("Which plant is it?")
        add(text(d.verdict, 15f, Palette.of(d.tone), true), 0)
        d.flaw?.let { banner("${it.why} Retake for a better answer.", Palette.SUN) }
        for (w in d.warnings) warning(w)
        section(if (d.candidates.isEmpty()) "No candidates" else "Top ${d.candidates.size} candidates")
        for (c in d.candidates) candidate(c)
        add(text("Percentages are how strongly the picture matches among the plants the app knows. They are not the chance " +
            "that eating or touching it is safe. Tap a plant to compare photos and features.", 12f, Palette.MUTED), 14)
    }

    private fun candidate(c: Candidate) {
        val row = box()
        row.orientation = HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(thumb(c.picture, 64))
        val words = LinearLayout(context).apply { orientation = VERTICAL }
        val line = LinearLayout(context).apply { orientation = HORIZONTAL }
        line.addView(context.label(16f, Palette.INK, true).apply { text = c.label.title }, LayoutParams(0, -2, 1f))
        line.addView(context.label(16f, Palette.SUN, true).apply { text = "  ${c.percent}%" })
        words.addView(line)
        words.addView(context.label(12f, Palette.MUTED).apply { text = c.label.sci }, LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
        words.addView(Bar(context, c.percent / 100f), LayoutParams(-1, context.dp(5)).apply { topMargin = context.dp(8) })
        dangerNote(c.label)?.let { words.addView(context.label(12f, Palette.DANGER, true).apply { text = it; maxLines = 2 }, LayoutParams(-1, -2).apply { topMargin = context.dp(6) }) }
        row.addView(words, LayoutParams(0, -2, 1f).apply { marginStart = context.dp(12) })
        row.setOnClickListener { onOpen(c.label) }
    }

    private fun warning(w: Warned) {
        val t = w.twin
        val card = box(Palette.DANGER, 10)
        card.addView(text("⚠  " + t.banner, 14f, Palette.DANGER, true))
        val row = LinearLayout(context).apply { orientation = HORIZONTAL }
        w.picture?.let { row.addView(thumb(it, 84), LayoutParams(context.dp(84), context.dp(84)).apply { marginEnd = context.dp(12) }) }
        val words = LinearLayout(context).apply { orientation = VERTICAL }
        words.addView(text(t.other.common, 14f, Palette.INK, true))
        words.addView(text(t.other.tell, 13f, Palette.INK))
        words.addView(text(t.seen.common, 14f, Palette.INK, true), LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        words.addView(text(t.seen.tell, 13f, Palette.MUTED))
        row.addView(words, LayoutParams(0, -2, 1f))
        card.addView(row, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        w.other?.let { l -> card.setOnClickListener { onOpen(l) } }
    }
}

fun dangerNote(l: Label): String? = listOfNotNull(
    (HAZARDS[l.sci] ?: HAZARDS[l.genus])?.let { "⚠ ${it.banner}" },
    (PET_HAZARDS[l.sci] ?: PET_HAZARDS[l.genus])?.let { "🐾 ${it.banner}" },
).joinToString("   ").ifEmpty { null }

/** A confidence bar. */
class Bar(context: Context, private val value: Float) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        paint.color = Palette.LINE
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
        paint.color = if (value >= 0.8f) Palette.LEAF else if (value >= 0.5f) Palette.SUN else Palette.CLAY
        if (value > 0) canvas.drawRoundRect(0f, 0f, maxOf(height.toFloat(), width * value), height.toFloat(), r, r, paint)
    }
}

/** Twelve columns of flowering records, January to December, with this month marked. */
class BloomChart(context: Context, private val counts: IntArray, private val month: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        val most = counts.max().coerceAtLeast(1)
        val wide = width / 12f
        val label = context.dp(16).toFloat()
        val room = height - label
        val open = bloomMonths(counts).toSet()
        paint.textSize = context.dp(11).toFloat()
        paint.textAlign = Paint.Align.CENTER
        for (i in 0 until 12) {
            val h = maxOf(context.dp(2).toFloat(), room * counts[i] / most)
            paint.color = if (i + 1 in open) Palette.LEAF else Palette.LINE
            canvas.drawRoundRect(i * wide + 3, room - h, (i + 1) * wide - 3, room, 6f, 6f, paint)
            paint.color = if (i + 1 == month) Palette.SUN else Palette.MUTED
            canvas.drawText("JFMAMJJASOND"[i].toString(), i * wide + wide / 2, height - context.dp(3).toFloat(), paint)
        }
    }
}

class PlantData(
    val label: Label, val page: Page?, val photos: List<Pair<Bitmap, String>>, val origin: Origin,
    val twins: List<Warned>, val month: Int, val photoStatus: String? = null,
)

/** Everything the app can say about one plant, all of it stored on the phone. */
class PlantScreen(context: Context) : Sheet(context) {
    var onOpen: (Label) -> Unit = {}
    var onMorePhotos: (Label) -> Unit = {}
    var shownSci = ""
        private set

    fun show(d: PlantData) {
        shownSci = d.label.sci
        start(d.label.title)
        add(text("${d.label.sci}  ·  Family ${d.label.family}", 13f, Palette.MUTED), 0)
        (HAZARDS[d.label.sci] ?: HAZARDS[d.label.genus])?.let { banner("⚠  ${it.banner}", Palette.DANGER) }
        (PET_HAZARDS[d.label.sci] ?: PET_HAZARDS[d.label.genus])?.let { banner("🐾  ${it.banner}", Palette.SUN) }
        when (d.origin) {
            Origin.NATIVE -> add(text("Native where you are", 13f, Palette.LEAF, true))
            Origin.INTRODUCED -> add(text("Introduced where you are", 13f, Palette.SUN, true))
            Origin.INVASIVE -> banner("INVASIVE where you are", Palette.CLAY)
            Origin.UNKNOWN -> {}
        }
        for (w in d.twins) twin(w)
        photos(d)

        val page = d.page
        if (page == null || page.article.isEmpty()) {
            add(text("There is no article about this plant in the app yet.", 14f, Palette.MUTED), 16)
        }
        if (page != null && page.ofGenus && page.article.isNotEmpty()) {
            add(text("No article about this species. The text below is about the group it belongs to (${d.label.genus}).", 13f, Palette.SUN, true), 12)
        }
        part("Description", page?.let { listOf(it.summary, it.description).filter(String::isNotEmpty).joinToString("\n\n") })
        part("Habitat and range", page?.habitat)
        season(d)
        if (!page?.uses.isNullOrEmpty()) {
            section("Edible and medicinal notes")
            banner("CAUTION. These are records of what people have done, not advice. A wrong identification, the wrong " +
                "part or the wrong preparation can kill. Never eat or apply a plant because an app named it. " +
                "Ask a qualified expert. Poison Control (US): 1-800-222-1222.", Palette.DANGER)
            add(text(page!!.uses), 8)
        }
        part("Toxicity", page?.toxicity)
        part("Cultural uses", page?.culture)
        part("History and names", page?.history)
        if (page != null && page.article.isNotEmpty()) {
            add(text("Text from the English Wikipedia article “${page.article}”, shortened. Licensed CC BY-SA 4.0 " +
                "(creativecommons.org/licenses/by-sa/4.0). Flowering months from iNaturalist records in North America.", 11f, Palette.MUTED), 24)
        }
    }

    private fun part(title: String, words: String?) {
        if (words.isNullOrEmpty()) return
        section(title)
        add(text(words), 6)
    }

    private fun season(d: PlantData) {
        val page = d.page ?: return
        val months = bloomMonths(page.bloom)
        if (months.isEmpty() && page.bloomText.isEmpty()) return
        section("Bloom season")
        if (months.isNotEmpty()) {
            add(text("Usually flowering: ${monthRange(months)}" + if (d.month in months) "  ·  in bloom now" else "", 14f, Palette.INK, true), 6)
            add(BloomChart(context, page.bloom!!, d.month), 8, height = context.dp(72))
        }
        if (page.bloomText.isNotEmpty()) add(text(page.bloomText, 13f, Palette.MUTED), 8)
    }

    private fun photos(d: PlantData) {
        if (d.photos.isNotEmpty()) {
            section("Reference photos")
            val strip = LinearLayout(context)
            for ((picture, credit) in d.photos) {
                val one = LinearLayout(context).apply { orientation = VERTICAL }
                one.addView(thumb(picture, 210))
                one.addView(context.label(10f, Palette.MUTED).apply { text = credit; maxLines = 2 }, LayoutParams(context.dp(210), -2).apply { topMargin = context.dp(4) })
                strip.addView(one, LayoutParams(-2, -2).apply { marginEnd = context.dp(10) })
            }
            add(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(strip) }, 8)
        }
        d.photoStatus?.let { add(text(it, 13f, Palette.MUTED), 12) }
        if (d.photos.isEmpty() && d.photoStatus == null) {
            add(pillButton("Show photos (uses the internet)").apply { setOnClickListener { onMorePhotos(d.label) } }, 16, height = context.dp(46))
        }
    }

    private fun twin(w: Warned) {
        val t = w.twin
        val card = box(Palette.DANGER, 12)
        card.addView(text("⚠  " + t.banner, 14f, Palette.DANGER, true))
        val row = LinearLayout(context)
        w.picture?.let { row.addView(thumb(it, 72), LayoutParams(context.dp(72), context.dp(72)).apply { marginEnd = context.dp(12) }) }
        val words = LinearLayout(context).apply { orientation = VERTICAL }
        words.addView(text("${t.other.common}: ${t.other.tell}", 13f))
        words.addView(text("This one: ${t.seen.tell}", 13f, Palette.MUTED), LayoutParams(-1, -2).apply { topMargin = context.dp(6) })
        row.addView(words, LayoutParams(0, -2, 1f))
        card.addView(row, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        w.other?.let { l -> card.setOnClickListener { onOpen(l) } }
    }
}
