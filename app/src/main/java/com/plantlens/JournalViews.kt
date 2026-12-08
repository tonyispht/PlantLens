package com.plantlens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.util.LruCache
import android.util.Size
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import kotlin.math.cos
import kotlin.math.hypot

/** Country, state and county outlines (Natural Earth / US Census via world-atlas and us-atlas). */
class Outline(val layer: Int, val points: FloatArray) {
    val minX: Float; val maxX: Float; val minY: Float; val maxY: Float

    init {
        var a = 999f; var b = -999f; var c = 999f; var d = -999f
        for (i in points.indices step 2) {
            a = minOf(a, points[i]); b = maxOf(b, points[i]); c = minOf(c, points[i + 1]); d = maxOf(d, points[i + 1])
        }
        minX = a; maxX = b; minY = c; maxY = d
    }

    companion object {
        fun read(data: ByteArray): List<Outline> {
            val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
            val out = ArrayList<Outline>()
            while (b.hasRemaining()) {
                val layer = b.get().toInt()
                val n = b.short.toInt() and 0xFFFF
                out.add(Outline(layer, FloatArray(n * 2) { b.float }))
            }
            return out
        }
    }
}

/** A small offline map: outlines only, with a dot for every find. Drag to pan, pinch to zoom. */
class MapPane(context: Context, private val outlines: () -> List<Outline>) : View(context) {
    var onPick: (Entry) -> Unit = {}
    private var finds: List<Entry> = emptyList()
    private var here: Pair<Double, Double>? = null
    private var centreX = -80.0
    private var centreY = 39.0
    private var spanY = 20.0    // degrees of latitude from top to bottom
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.MUTED; textSize = context.dp(12).toFloat() }
    private var segment = FloatArray(0)

    fun show(entries: List<Entry>, location: Pair<Double, Double>?) {
        finds = entries.filter { it.lat != null && it.lng != null }
        here = location
        val lats = finds.map { it.lat!! } + listOfNotNull(location?.first)
        val lngs = finds.map { it.lng!! } + listOfNotNull(location?.second)
        if (lats.isNotEmpty()) {
            centreY = (lats.min() + lats.max()) / 2
            centreX = (lngs.min() + lngs.max()) / 2
            // The screen is taller than wide, so east-west spread needs more room.
            val shape = if (width > 0) height.toDouble() / width else 1.8
            spanY = maxOf((lats.max() - lats.min()) * 1.5, (lngs.max() - lngs.min()) * squeeze * shape * 1.35, 1.5)
        }
        invalidate()
    }

    private val pixelsPerDegree get() = height / spanY
    private val squeeze get() = cos(Math.toRadians(centreY)).coerceAtLeast(0.2)
    private fun x(lng: Double) = (width / 2 + (lng - centreX) * squeeze * pixelsPerDegree).toFloat()
    private fun y(lat: Double) = (height / 2 - (lat - centreY) * pixelsPerDegree).toFloat()

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(0xFF0C140F.toInt())
        if (height == 0) return
        val halfX = width / 2 / pixelsPerDegree / squeeze
        val halfY = spanY / 2
        for (o in outlines()) {
            if (o.layer == 2 && spanY > 8) continue
            if (o.maxX < centreX - halfX || o.minX > centreX + halfX || o.maxY < centreY - halfY || o.minY > centreY + halfY) continue
            line.color = when (o.layer) { 0 -> 0xFF8FA895.toInt(); 1 -> 0xFF5F7A66.toInt(); else -> 0xFF2E4034.toInt() }
            line.strokeWidth = context.dp(if (o.layer == 2) 1f else 1.4f).toFloat()
            val p = o.points
            val needed = (p.size / 2 - 1) * 4
            if (needed <= 0) continue
            if (segment.size < needed) segment = FloatArray(needed)
            var k = 0
            for (i in 0 until p.size - 2 step 2) {
                segment[k++] = x(p[i].toDouble()); segment[k++] = y(p[i + 1].toDouble())
                segment[k++] = x(p[i + 2].toDouble()); segment[k++] = y(p[i + 3].toDouble())
            }
            canvas.drawLines(segment, 0, k, line)
        }
        here?.let {
            dot.color = 0xFF5AB4FF.toInt()
            canvas.drawCircle(x(it.second), y(it.first), context.dp(6).toFloat(), dot)
        }
        for (e in finds) {
            dot.color = Palette.SOLID
            canvas.drawCircle(x(e.lng!!), y(e.lat!!), context.dp(9).toFloat(), dot)
            dot.color = if (e.hazard != null) Palette.DANGER else Palette.LEAF
            canvas.drawCircle(x(e.lng), y(e.lat), context.dp(7).toFloat(), dot)
        }
        // Names, skipping any that would land on top of one already written.
        val used = ArrayList<Pair<Float, Float>>()
        for (e in finds) {
            val px = x(e.lng!!)
            val py = y(e.lat!!)
            if (used.any { kotlin.math.abs(it.first - px) < context.dp(110) && kotlin.math.abs(it.second - py) < context.dp(18) }) continue
            used.add(px to py)
            val wide = text.measureText(e.title)
            val left = if (px + context.dp(13) + wide > width) px - context.dp(13) - wide else px + context.dp(13)
            canvas.drawText(e.title, left, py + context.dp(4), text)
        }
        val miles = spanY * 69.0 * width / height
        canvas.drawText("About ${if (miles < 10) String.format(Locale.US, "%.1f", miles) else miles.toInt().toString()} miles across  ·  blue = you",
            context.dp(14).toFloat(), height - context.dp(14).toFloat(), text)
    }

    private val drag = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean {
            centreX = (centreX + dx / pixelsPerDegree / squeeze).coerceIn(-180.0, 180.0)
            centreY = (centreY - dy / pixelsPerDegree).coerceIn(-85.0, 85.0)
            invalidate()
            return true
        }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            finds.minByOrNull { hypot(x(it.lng!!) - e.x, y(it.lat!!) - e.y) }
                ?.takeIf { hypot(x(it.lng!!) - e.x, y(it.lat!!) - e.y) < context.dp(28) }
                ?.let(onPick)
            return true
        }
    })

    private val pinch = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            spanY = (spanY / d.scaleFactor).coerceIn(0.05, 150.0)
            invalidate()
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        pinch.onTouchEvent(event)
        if (!pinch.isInProgress) drag.onTouchEvent(event)
        return true
    }
}

/** The journal screen, as a list or a map. */
class JournalScreen(context: Context, outlines: () -> List<Outline>) : LinearLayout(context) {
    var onOpen: (Entry) -> Unit = {}
    val close = tab("Close")
    val coffee = context.label(14f, Palette.SOLID, true).apply {
        text = "\u2615  Enjoying PlantLens? Buy me a coffee"
        gravity = Gravity.CENTER
        background = rounded(0xFFFFDD00.toInt(), context.dp(24).toFloat())
        isClickable = true
    }
    private val listTab = tab("List")
    private val mapTab = tab("Map")
    private val list = ListView(context).apply { divider = null }
    private val map = MapPane(context, outlines)
    private val empty = context.label(15f, Palette.MUTED).apply {
        gravity = Gravity.CENTER; maxLines = 3; text = "Nothing here yet.\nPhotos you save show up in your journal."
    }
    private var entries: List<Entry> = emptyList()
    private var mapShown = false
    private val loader = Executors.newSingleThreadExecutor()
    private val thumbs = LruCache<String, Bitmap>(60)

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.SOLID)
        isClickable = true
        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(context.dp(20), context.dp(8), context.dp(12), context.dp(8)) }
        head.addView(context.label(20f, Palette.INK, true).apply { text = "Journal" }, LayoutParams(0, -2, 1f))
        for (b in listOf(listTab, mapTab, close)) head.addView(b, LayoutParams(context.dp(68), context.dp(38)).apply { marginStart = context.dp(6) })
        addView(head, LayoutParams(-1, -2))
        val body = FrameLayout(context)
        body.addView(list, FrameLayout.LayoutParams(-1, -1))
        body.addView(map, FrameLayout.LayoutParams(-1, -1))
        body.addView(empty, FrameLayout.LayoutParams(-1, -1))
        addView(body, LayoutParams(-1, 0, 1f))
        addView(coffee, LayoutParams(-1, context.dp(46)).apply { setMargins(context.dp(16), context.dp(8), context.dp(16), context.dp(12)) })
        listTab.setOnClickListener { mapShown = false; refresh() }
        mapTab.setOnClickListener { mapShown = true; refresh() }
        list.adapter = adapter()
        list.setOnItemClickListener { _, _, i, _ -> onOpen(entries[i]) }
        map.onPick = { onOpen(it) }
    }

    fun show(all: List<Entry>, location: Pair<Double, Double>?) {
        entries = all.toList()
        map.show(entries, location)
        refresh()
    }

    private fun refresh() {
        list.visibility = if (mapShown) GONE else VISIBLE
        map.visibility = if (mapShown) VISIBLE else GONE
        empty.visibility = if (entries.isEmpty() && !mapShown) VISIBLE else GONE
        listTab.setTextColor(if (mapShown) Palette.MUTED else Palette.LEAF)
        mapTab.setTextColor(if (mapShown) Palette.LEAF else Palette.MUTED)
        (list.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun tab(name: String) = context.label(14f, Palette.INK, true).apply {
        text = name
        gravity = Gravity.CENTER
        background = rounded(Palette.SURFACE, context.dp(20).toFloat(), Palette.LINE, context.dp(1))
        isClickable = true
    }

    private fun adapter() = object : BaseAdapter() {
        override fun getCount() = entries.size
        override fun getItem(i: Int) = entries[i]
        override fun getItemId(i: Int) = i.toLong()
        override fun getView(i: Int, reuse: View?, parent: ViewGroup): View {
            val row = reuse as? EntryRow ?: EntryRow(context)
            val e = entries[i]
            row.title.text = e.title
            val date = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.US).format(Date(e.time))
            row.detail.text = listOf(e.sci, e.chip.lowercase()).filter { it.isNotEmpty() }.joinToString("  ·  ")
            row.date.text = e.hazard ?: if (e.lat != null) "$date  ·  mapped" else date
            row.date.setTextColor(if (e.hazard != null) Palette.DANGER else Palette.MUTED)
            row.picture.tag = e.uri
            row.picture.setImageBitmap(thumbs.get(e.uri))
            if (thumbs.get(e.uri) == null) loader.execute {
                val b = try {
                    context.contentResolver.loadThumbnail(Uri.parse(e.uri), Size(240, 240), null)
                } catch (x: Exception) { null }   // deleted from the gallery
                if (b != null) row.picture.post {
                    thumbs.put(e.uri, b)
                    if (row.picture.tag == e.uri) row.picture.setImageBitmap(b)
                }
            }
            return row
        }
    }

    private class EntryRow(context: Context) : LinearLayout(context) {
        val picture = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(0xFF1B2A20.toInt()) }
        val title = context.label(17f, Palette.INK, true)
        val detail = context.label(13f, Palette.MUTED)
        val date = context.label(12f, Palette.MUTED)

        init {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(16), context.dp(8), context.dp(16), context.dp(8))
            addView(picture, LayoutParams(context.dp(64), context.dp(64)))
            val words = LinearLayout(context).apply { orientation = VERTICAL }
            for (v in listOf(title, detail, date)) words.addView(v, LayoutParams(-1, -2).apply { topMargin = context.dp(4) })
            addView(words, LayoutParams(0, -2, 1f).apply { marginStart = context.dp(14) })
        }
    }
}
