package com.plantlens

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView

/** One plant on the Missions or Nearby list. */
class Spot(
    val title: String, val sci: String, val tags: String, val alert: String?, val done: Boolean,
    val picture: android.graphics.Bitmap? = null, val blooming: Boolean = false, val tree: Boolean = false,
    val label: Label? = null,
)

/** Everything the Explore screen shows. Empty lists come with a [note] saying why. */
class ExploreData(
    val missions: List<Spot>, val nearby: List<Spot>, val note: String,
    val streak: Int, val species: Int, val badges: List<Badge>,
)

/** What is around at this time of year, daily missions, and the collection. */
class ExploreScreen(context: Context) : LinearLayout(context) {
    enum class Tab { MISSIONS, NEARBY, BADGES }
    enum class Filter(val title: String) { ALL("All"), BLOOM("In bloom"), TREES("Trees"), WARN("Warnings"), NEW("Not found") }

    var onOpen: (Label) -> Unit = {}
    var filter = Filter.ALL
        private set

    val close = tab("Close")
    private val tabs = mapOf(Tab.NEARBY to tab("Near me"), Tab.MISSIONS to tab("Missions"), Tab.BADGES to tab("Badges"))
    private val body = LinearLayout(context).apply { orientation = VERTICAL; setPadding(context.dp(16), 0, context.dp(16), context.dp(20)) }
    private val scroll = ScrollView(context)
    private var data = ExploreData(emptyList(), emptyList(), "", 0, 0, emptyList())
    var current = Tab.NEARBY
        private set

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.SOLID)
        isClickable = true
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(context.dp(20), context.dp(8), context.dp(12), context.dp(4)) }
        head.addView(context.label(20f, Palette.INK, true).apply { text = "Explore" }, LayoutParams(0, -2, 1f))
        head.addView(close, LayoutParams(context.dp(68), context.dp(38)))
        addView(head, LayoutParams(-1, -2))
        val bar = LinearLayout(context).apply { setPadding(context.dp(12), context.dp(4), context.dp(12), context.dp(8)) }
        for ((which, b) in tabs) {
            bar.addView(b, LayoutParams(0, context.dp(40), 1f).apply { setMargins(context.dp(4), 0, context.dp(4), 0) })
            b.setOnClickListener { select(which) }
        }
        addView(bar, LayoutParams(-1, -2))
        scroll.addView(body)
        addView(scroll, LayoutParams(-1, 0, 1f))
    }

    fun show(d: ExploreData) { data = d; fill() }

    fun select(which: Tab) { current = which; fill(); scroll.scrollTo(0, 0) }

    fun pick(which: Filter) { filter = which; fill(); scroll.scrollTo(0, 0) }

    private fun matches(s: Spot) = when (filter) {
        Filter.ALL -> true
        Filter.BLOOM -> s.blooming
        Filter.TREES -> s.tree
        Filter.WARN -> s.alert != null
        Filter.NEW -> !s.done
    }

    private fun fill() {
        for ((which, b) in tabs) b.setTextColor(if (which == current) Palette.LEAF else Palette.MUTED)
        body.removeAllViews()
        when (current) {
            Tab.MISSIONS -> {
                heading("Today's missions", if (data.streak > 0) "🔥 ${data.streak} day${if (data.streak > 1) "s" else ""} in a row" else "Do one to start a streak")
                if (data.missions.isEmpty()) note(data.note)
                else {
                    for (m in data.missions) spot(m, if (m.done) "✅" else "○")
                    note("Photograph the plant with the camera today to tick it off. Picked from what is commonly recorded around you this season. Look, don't pick.")
                }
            }
            Tab.NEARBY -> {
                heading("Around you right now", "From records on your phone")
                if (data.nearby.isEmpty()) note(data.note)
                else {
                    chips()
                    val shown = data.nearby.filter(::matches)
                    if (shown.isEmpty()) note("Nothing on the list matches that just now.")
                    shown.forEach { s -> spot(s, if (s.done) "✅" else "${data.nearby.indexOf(s) + 1}") }
                    note("These are records from the wider area, not a promise that you will see them. A plant with no warning here is not known to be safe.")
                }
            }
            Tab.BADGES -> {
                heading("Your collection", "${data.species} species")
                for (b in data.badges) badge(b)
                note("Counts plants you saved with a species name.")
            }
        }
    }

    private fun chips() {
        val row = LinearLayout(context)
        for (f in Filter.entries) {
            val chip = tab(f.title).apply { textSize = 12f; setTextColor(if (f == filter) Palette.LEAF else Palette.MUTED) }
            chip.setPadding(context.dp(12), 0, context.dp(12), 0)
            chip.setOnClickListener { pick(f) }
            row.addView(chip, LayoutParams(-2, context.dp(34)).apply { marginEnd = context.dp(6) })
        }
        body.addView(android.widget.HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(row) },
            LayoutParams(-1, -2).apply { topMargin = context.dp(6) })
    }

    private fun heading(title: String, side: String) {
        val line = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        line.addView(context.label(16f, Palette.INK, true).apply { text = title }, LayoutParams(0, -2, 1f))
        line.addView(context.label(12f, Palette.SUN, true).apply { text = side })
        body.addView(line, LayoutParams(-1, -2).apply { topMargin = context.dp(8); bottomMargin = context.dp(4) })
    }

    private fun note(text: String) {
        body.addView(context.label(12f, Palette.MUTED).apply { this.text = text; maxLines = 6; setLineSpacing(0f, 1.2f) },
            LayoutParams(-1, -2).apply { topMargin = context.dp(14) })
    }

    private fun box(): LinearLayout {
        val v = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(12))
            background = rounded(Palette.SURFACE, context.dp(16).toFloat(), Palette.LINE, context.dp(1))
        }
        body.addView(v, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        return v
    }

    private fun spot(s: Spot, mark: String) {
        val box = box()
        box.addView(context.label(15f, Palette.MUTED, true).apply { text = mark }, LayoutParams(context.dp(30), -2))
        s.picture?.let { b ->
            val image = android.widget.ImageView(context).apply {
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                background = rounded(0xFF1B2A20.toInt(), context.dp(12).toFloat())
                clipToOutline = true
                setImageBitmap(b)
            }
            box.addView(image, LayoutParams(context.dp(58), context.dp(58)).apply { marginEnd = context.dp(12) })
        }
        s.label?.let { l -> box.isClickable = true; box.setOnClickListener { onOpen(l) } }
        val words = LinearLayout(context).apply { orientation = VERTICAL }
        words.addView(context.label(16f, if (s.done) Palette.LEAF else Palette.INK, true).apply { text = s.title })
        words.addView(context.label(12f, Palette.MUTED).apply { text = listOf(s.sci, s.tags).filter { it.isNotEmpty() }.joinToString("  ·  ") },
            LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
        s.alert?.let { a ->
            words.addView(context.label(12f, Palette.SUN, true).apply { text = a; maxLines = 2 },
                LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
        }
        box.addView(words, LayoutParams(0, -2, 1f))
    }

    private fun badge(b: Badge) {
        val box = box()
        box.alpha = if (b.earned) 1f else 0.65f
        box.addView(context.label(20f).apply { text = if (b.earned) "🏅" else "🔒" }, LayoutParams(context.dp(36), -2))
        val words = LinearLayout(context).apply { orientation = VERTICAL }
        words.addView(context.label(16f, if (b.earned) Palette.LEAF else Palette.INK, true).apply { text = b.title })
        words.addView(context.label(12f, Palette.MUTED).apply { text = b.detail }, LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
        box.addView(words, LayoutParams(0, -2, 1f))
        box.addView(context.label(13f, Palette.MUTED, true).apply { text = "${minOf(b.have, b.need)}/${b.need}" })
    }

    private fun tab(name: String) = context.label(14f, Palette.INK, true).apply {
        text = name
        gravity = Gravity.CENTER
        background = rounded(Palette.SURFACE, context.dp(20).toFloat(), Palette.LINE, context.dp(1))
        isClickable = true
    }
}
