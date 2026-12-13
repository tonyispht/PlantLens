package com.plantlens

import android.os.SystemClock
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

object Palette {
    const val INK = 0xFFF3F7F2.toInt()
    const val MUTED = 0xFFA9BCAE.toInt()
    const val SURFACE = 0xE6101A14.toInt()
    const val SOLID = 0xFF101A14.toInt()
    const val LINE = 0x26FFFFFF
    const val LEAF = 0xFF7CDB8A.toInt()
    const val SUN = 0xFFF2C75C.toInt()
    const val CLAY = 0xFFF2935C.toInt()
    const val DANGER = 0xFFFF6B5E.toInt()
    fun of(tone: Tone) = when (tone) {
        Tone.GOOD -> LEAF
        Tone.FAIR -> SUN
        Tone.WEAK -> CLAY
        Tone.NONE -> MUTED
    }
}

fun Context.dp(v: Float): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dp(v: Int): Int = dp(v.toFloat())

fun rounded(color: Int, radius: Float, strokeColor: Int = 0, stroke: Int = 0) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = radius
    if (stroke > 0) setStroke(stroke, strokeColor)
}

fun Context.label(size: Float, color: Int = Palette.INK, bold: Boolean = false) = TextView(this).apply {
    textSize = size
    setTextColor(color)
    if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    includeFontPadding = false
    maxLines = 1
    ellipsize = TextUtils.TruncateAt.END
}

private fun LinearLayout.row(child: View, top: Int = 0, width: Int = -1, height: Int = -2) {
    addView(child, LinearLayout.LayoutParams(width, height).apply { topMargin = context.dp(top) })
}

/** The identification details. Used for the live panel and printed under saved photos. */
class ResultCard(context: Context) : LinearLayout(context) {
    private val chip = context.label(11f, Palette.SOLID, true).apply { letterSpacing = 0.08f }
    private val percent = context.label(22f, Palette.INK, true).apply { gravity = Gravity.END }
    private val title = context.label(25f, Palette.INK, true)
    private val subtitle = context.label(15f, Palette.MUTED).apply { setTypeface(typeface, Typeface.ITALIC) }
    private val detail = context.label(13f, Palette.MUTED).apply { maxLines = 2 }
    private val bar = Meter(context)
    private val origin = context.label(11f, Palette.INK, true).apply { letterSpacing = 0.06f }
    private val warning = context.label(13f, Palette.SOLID, true).apply { maxLines = 2 }
    private val pet = context.label(12f, Palette.SUN, true).apply { maxLines = 2 }
    private val twin = context.label(12f, Palette.DANGER, true).apply { maxLines = 2 }
    private val others = LinearLayout(context).apply { orientation = VERTICAL }
    val footer = context.label(11f, Palette.MUTED).apply { maxLines = 2; visibility = GONE }
    private val tip = context.label(12f, Palette.MUTED, true).apply { gravity = Gravity.CENTER; visibility = GONE }

    /** Whether the card can be tapped to stay put, already is staying put, or neither. */
    enum class Hold { NONE, OFFER, HELD }

    fun hold(state: Hold) {
        tip.visibility = if (state == Hold.NONE) GONE else VISIBLE
        tip.text = if (state == Hold.HELD) "\uD83D\uDCCC  Staying on screen · tap to go live" else "Tap this card to keep it on screen"
        val color = if (state == Hold.HELD) Palette.SUN else Palette.MUTED
        tip.setTextColor(color)
        tip.background = rounded(0, context.dp(12).toFloat(), if (state == Hold.HELD) color else Palette.LINE, context.dp(1))
    }

    init {
        orientation = VERTICAL
        setPadding(context.dp(20), context.dp(16), context.dp(20), context.dp(14))
        val head = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        chip.setPadding(context.dp(10), context.dp(5), context.dp(10), context.dp(5))
        head.addView(chip)
        origin.setPadding(context.dp(10), context.dp(4), context.dp(10), context.dp(4))
        head.addView(origin, LayoutParams(-2, -2).apply { marginStart = context.dp(6) })
        head.addView(percent, LayoutParams(0, -2, 1f))
        row(head, height = context.dp(26))
        warning.setPadding(context.dp(10), context.dp(7), context.dp(10), context.dp(7))
        warning.background = rounded(Palette.DANGER, context.dp(10).toFloat())
        row(warning, 8)
        pet.setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
        pet.background = rounded(0, context.dp(10).toFloat(), Palette.SUN, context.dp(1))
        row(pet, 6)
        twin.setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
        twin.background = rounded(0, context.dp(10).toFloat(), Palette.DANGER, context.dp(1))
        row(twin, 6)
        row(title, 8)
        row(subtitle, 3)
        row(detail, 6)
        row(bar, 10, height = context.dp(5))
        // The list takes whatever room is left, so the tip below it is never pushed off the card.
        addView(others, LayoutParams(-1, 0, 1f).apply { topMargin = context.dp(8) })
        addView(tip, LayoutParams(-1, context.dp(28)).apply { topMargin = context.dp(4) })
        row(footer, 12)
    }

    fun show(info: CardInfo) {
        val accent = Palette.of(info.tone)
        chip.text = info.chip
        chip.background = rounded(accent, context.dp(20).toFloat())
        percent.text = info.percent?.let { "$it%" } ?: ""
        percent.setTextColor(accent)
        title.text = info.title
        warning.visibility = if (info.hazard == null) GONE else VISIBLE
        warning.text = info.hazard?.let { "\u26A0  $it" } ?: ""
        pet.visibility = if (info.pet == null) GONE else VISIBLE
        pet.text = info.pet?.let { "\uD83D\uDC3E  $it" } ?: ""
        twin.visibility = if (info.twin == null) GONE else VISIBLE
        twin.text = info.twin?.let { "\u26A0  $it" } ?: ""
        // With two warnings the card is tight, so the less urgent lines give way.
        val warned = listOfNotNull(info.hazard, info.pet, info.twin).size
        detail.visibility = if (warned >= 2) GONE else VISIBLE
        origin.visibility = if (info.origin == Origin.UNKNOWN) GONE else VISIBLE
        origin.text = when (info.origin) {
            Origin.NATIVE -> "NATIVE HERE"
            Origin.INTRODUCED -> "INTRODUCED"
            Origin.INVASIVE -> "INVASIVE"
            Origin.UNKNOWN -> ""
        }
        val originColor = if (info.origin == Origin.INVASIVE) Palette.DANGER else Palette.MUTED
        origin.setTextColor(originColor)
        origin.background = rounded(0, context.dp(20).toFloat(), originColor, context.dp(1))
        subtitle.text = info.subtitle
        subtitle.visibility = if (info.subtitle.isEmpty() || warned >= 3) GONE else VISIBLE
        detail.text = info.detail
        bar.set((info.percent ?: 0) / 100f, accent)
        others.removeAllViews()
        if (info.others.isNotEmpty()) {
            val heading = if (info.tone == Tone.WEAK) "BEST GUESSES" else "ALSO POSSIBLE"
            val room = (if (info.tone == Tone.GOOD || info.tone == Tone.FAIR) 2 else 3) - warned
            if (room > 0) others.row(context.label(10f, Palette.MUTED, true).apply { text = heading; letterSpacing = 0.1f }, 2)
            for (a in info.others.take(room)) {
                val line = LinearLayout(context).apply { orientation = HORIZONTAL }
                val name = if (a.name.equals(a.sci, true)) a.sci else "${a.name}  ·  ${a.sci}"
                line.addView(context.label(13f).apply { text = name }, LayoutParams(0, -2, 1f))
                line.addView(context.label(13f, Palette.MUTED).apply { text = "  ${a.percent}%" })
                others.row(line, 6)
            }
        }
    }
}

private class Meter(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var value = 0f
    private var color = Palette.LEAF
    fun set(v: Float, c: Int) { value = v; color = c; invalidate() }
    override fun onDraw(canvas: Canvas) {
        val r = height / 2f
        paint.color = Palette.LINE
        canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, paint)
        paint.color = color
        if (value > 0) canvas.drawRoundRect(0f, 0f, width * value, height.toFloat(), r, r, paint)
    }
}

/** Dims everything outside the analysed square and marks its corners. */
class Reticle(context: Context) : View(context) {
    val square = RectF()
    private var accent = Color.WHITE
    private val shade = Paint().apply { color = 0x55000000 }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(4).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    fun tint(color: Int) { accent = color; invalidate() }

    private var countEnd = 0L
    private var countTotal = 1L
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x99000000.toInt() }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = context.dp(5).toFloat()
        strokeCap = Paint.Cap.ROUND
    }
    private val digits = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Palette.INK
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    val counting: Boolean get() = countEnd > 0

    /** Shows a ring that fills as the seconds run down. */
    fun count(remaining: Long, total: Long) {
        countEnd = SystemClock.uptimeMillis() + remaining
        countTotal = total
        invalidate()
    }

    fun stopCount() {
        if (countEnd == 0L) return
        countEnd = 0
        invalidate()
    }

    private fun drawCount(canvas: Canvas) {
        val left = (countEnd - SystemClock.uptimeMillis()).coerceAtLeast(0)
        val r = minOf(context.dp(38).toFloat(), square.width() / 4)
        val x = square.centerX()
        val y = square.centerY()
        canvas.drawCircle(x, y, r, disc)
        ring.color = 0x44FFFFFF
        canvas.drawCircle(x, y, r, ring)
        ring.color = Palette.of(Tone.GOOD)
        canvas.drawArc(x - r, y - r, x + r, y + r, -90f, 360f * (1f - left.toFloat() / countTotal), false, ring)
        digits.textSize = r
        val text = if (left > 0) ((left + 999) / 1000).toString() else "…"
        canvas.drawText(text, x, y - (digits.ascent() + digits.descent()) / 2, digits)
        if (left > 0) postInvalidateOnAnimation()
    }

    fun place(left: Float, top: Float, side: Float) { square.set(left, top, left + side, top + side); invalidate() }

    override fun onDraw(canvas: Canvas) {
        if (square.isEmpty) return
        val radius = context.dp(22).toFloat()
        path.reset()
        path.addRoundRect(square, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipOutPath(path)
        canvas.drawPaint(shade)
        canvas.restore()
        line.color = accent
        val arm = context.dp(34).toFloat()
        for ((x, dx) in listOf(square.left to 1f, square.right to -1f)) {
            for ((y, dy) in listOf(square.top to 1f, square.bottom to -1f)) {
                path.reset()
                path.moveTo(x, y + dy * arm)
                path.lineTo(x, y + dy * radius)
                path.quadTo(x, y, x + dx * radius, y)
                path.lineTo(x + dx * arm, y)
                canvas.drawPath(path, line)
            }
        }
        if (counting) drawCount(canvas)
    }
}

class ShutterButton(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    init { isClickable = true; contentDescription = "Take photo" }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onDraw(canvas: Canvas) {
        val c = width / 2f
        paint.color = Palette.INK
        paint.alpha = if (isEnabled) 255 else 80
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = context.dp(4).toFloat()
        canvas.drawCircle(c, height / 2f, c - paint.strokeWidth, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(c, height / 2f, c - context.dp(if (isPressed) 14 else 10), paint)
    }
}

/** The whole screen. [camera] is whatever fills the background (the live preview in the app). */
class Screen(context: Context, camera: View) : FrameLayout(context) {
    val reticle = Reticle(context)
    val status = context.label(12f, Palette.INK)
    val card = ResultCard(context)
    val shutter = ShutterButton(context)
    val torch = pill("Light")
    val thumbnail = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = rounded(Palette.SURFACE, context.dp(14).toFloat(), Palette.LINE, context.dp(1))
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, context.dp(14).toFloat())
        }
        clipToOutline = true
        contentDescription = "Last photo"
    }
    val flash = View(context).apply { setBackgroundColor(Color.WHITE); alpha = 0f }
    val addPart = pill("+ Add part")
    val gallery = pill("Gallery")
    val journal = pill("Journal")
    val explore = pill("Explore")
    val share = pill("Share")
    val compare = pill("Compare & details  \u203A").apply { visibility = View.GONE }
    val tip = context.label(13f, Palette.SOLID, true).apply {
        gravity = Gravity.CENTER; visibility = View.GONE
        background = rounded(Palette.SUN, context.dp(18).toFloat())
        setPadding(context.dp(14), context.dp(9), context.dp(14), context.dp(9))
    }
    val update = context.label(13f, Palette.SOLID, true).apply {
        gravity = Gravity.CENTER; visibility = View.GONE; isClickable = true
        background = rounded(Palette.LEAF, context.dp(18).toFloat())
        setPadding(context.dp(14), context.dp(9), context.dp(14), context.dp(9))
    }

    private val top = LinearLayout(context)
    private val bottom = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var insetTop = 0
    private var insetBottom = 0

    init {
        setBackgroundColor(Color.BLACK)
        addView(camera, LayoutParams(-1, -1))
        addView(reticle, LayoutParams(-1, -1))

        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        top.addView(context.label(20f, Palette.INK, true).apply {
            text = "PlantLens"
            setShadowLayer(8f, 0f, 2f, Color.BLACK)
        }, LinearLayout.LayoutParams(-2, -2))     // the name is placed first, so it is never cut off
        top.addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
        status.maxLines = 1
        status.ellipsize = android.text.TextUtils.TruncateAt.END
        status.background = rounded(Palette.SURFACE, context.dp(20).toFloat())
        status.setPadding(context.dp(12), context.dp(7), context.dp(12), context.dp(7))
        share.textSize = 12f
        top.addView(share, LinearLayout.LayoutParams(context.dp(64), context.dp(30)).apply { marginEnd = context.dp(6) })
        top.addView(status)
        addView(top, LayoutParams(-1, context.dp(56), Gravity.TOP))

        val tools = LinearLayout(context)
        explore.text = "Near me"
        for (b in listOf(addPart, gallery, journal, explore)) {
            b.textSize = 13f
            tools.addView(b, LinearLayout.LayoutParams(0, context.dp(40), 1f).apply { setMargins(context.dp(4), 0, context.dp(4), context.dp(8)) })
        }
        bottom.addView(tools, LinearLayout.LayoutParams(-1, context.dp(TOOLS)))
        card.background = rounded(Palette.SURFACE, context.dp(24).toFloat(), Palette.LINE, context.dp(1))
        bottom.addView(card, LinearLayout.LayoutParams(-1, context.dp(CARD)))
        val controls = FrameLayout(context)
        controls.addView(thumbnail, LayoutParams(context.dp(56), context.dp(56), Gravity.CENTER_VERTICAL or Gravity.START).apply { marginStart = context.dp(24) })
        controls.addView(shutter, LayoutParams(context.dp(76), context.dp(76), Gravity.CENTER))
        controls.addView(torch, LayoutParams(context.dp(72), context.dp(44), Gravity.CENTER_VERTICAL or Gravity.END).apply { marginEnd = context.dp(16) })
        bottom.addView(controls, LinearLayout.LayoutParams(-1, context.dp(CONTROLS)))
        addView(bottom, LayoutParams(-1, -2, Gravity.BOTTOM))
        addView(tip, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        addView(update, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        addView(compare, LayoutParams(context.dp(210), context.dp(40), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        addView(flash, LayoutParams(-1, -1))
        insets(0, 0)
    }

    fun insets(topPx: Int, bottomPx: Int) {
        insetTop = topPx
        insetBottom = bottomPx
        top.setPadding(context.dp(20), 0, context.dp(14), 0)
        (top.layoutParams as LayoutParams).topMargin = topPx
        (update.layoutParams as LayoutParams).topMargin = topPx + context.dp(56)
        bottom.setPadding(context.dp(10), 0, context.dp(10), bottomPx)
        requestLayout()
    }

    fun pill(text: String) = context.label(14f, Palette.INK, true).apply {
        this.text = text
        gravity = Gravity.CENTER
        background = rounded(Palette.SURFACE, context.dp(22).toFloat(), Palette.LINE, context.dp(1))
        isClickable = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        placeReticle()
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        placeReticle()
    }

    /** Centred in the gap between the title bar and the result card. */
    private fun placeReticle() {
        if (width == 0 || height == 0) return
        val from = insetTop + context.dp(56 + 8)
        val to = height - insetBottom - context.dp(TOOLS + CARD + CONTROLS + 12)
        val side = minOf(width - context.dp(40), to - from).coerceAtLeast(context.dp(140))
        val x = (width - side) / 2f
        val y = from + (to - from - side) / 2f
        if (reticle.square.left != x || reticle.square.top != y || reticle.square.width() != side.toFloat()) {
            reticle.place(x, y, side.toFloat())
        }
        // Both float inside the square: the photo tip near its top, the details button near its bottom.
        // ...and below the update banner when that reaches down into the square.
        tip.translationY = if (update.visibility == VISIBLE) maxOf(y + context.dp(14), (update.bottom + context.dp(6)).toFloat()) else y + context.dp(14)
        compare.translationY = y + side - context.dp(52)
    }

    private companion object {
        const val TOOLS = 48
        const val CARD = 262
        const val CONTROLS = 92
    }
}

/** Full-screen look at a saved photo. */
class Review(context: Context) : LinearLayout(context) {
    val image = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    val saved = context.label(13f, Palette.MUTED).apply { gravity = Gravity.CENTER }
    val delete = button("Delete", Palette.SURFACE, Palette.CLAY)
    val share = button("Share", Palette.SURFACE, Palette.INK)
    val done = button("Done", Palette.LEAF, Palette.SOLID)
    val details = button("Compare & plant details  \u203A", Palette.SURFACE, Palette.LEAF)
    val advice = context.label(13f, Palette.SOLID, true).apply {
        gravity = Gravity.CENTER; maxLines = 3; visibility = GONE
        background = rounded(Palette.SUN, context.dp(14).toFloat())
        setPadding(context.dp(14), context.dp(10), context.dp(14), context.dp(10))
    }
    val retake = button("Retake", Palette.SUN, Palette.SOLID).apply { visibility = GONE }

    init {
        orientation = VERTICAL
        setBackgroundColor(Palette.SOLID)
        isClickable = true   // keep taps away from the camera underneath
        row(saved, 12)
        addView(image, LayoutParams(-1, 0, 1f).apply { setMargins(context.dp(12), context.dp(12), context.dp(12), context.dp(12)) })
        val tipRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(context.dp(12), 0, context.dp(12), context.dp(8)) }
        tipRow.addView(advice, LayoutParams(0, -2, 1f))
        tipRow.addView(retake, LayoutParams(context.dp(96), context.dp(44)).apply { marginStart = context.dp(8) })
        row(tipRow)
        addView(details, LayoutParams(-1, context.dp(46)).apply { setMargins(context.dp(18), 0, context.dp(18), context.dp(10)) })
        val buttons = LinearLayout(context).apply { orientation = HORIZONTAL }
        for (b in listOf(delete, share, done)) {
            buttons.addView(b, LayoutParams(0, context.dp(52), 1f).apply { setMargins(context.dp(6), 0, context.dp(6), context.dp(12)) })
        }
        row(buttons)
    }

    /** [stored] pictures can be shared or deleted; others can be saved or thrown away. */
    fun show(picture: Bitmap, stored: Boolean) {
        image.setImageBitmap(picture)
        saved.text = if (stored) "Saved to Pictures/PlantLens" else "Not saved yet"
        delete.text = if (stored) "Delete" else "Discard"
        share.text = if (stored) "Share" else "Save"
        share.isEnabled = true
        done.text = if (stored) "Done" else "Close"
        advise(null)
    }

    /** Says why this picture may have been hard to read, with a way to try again. */
    fun advise(flaw: Flaw?) {
        advice.visibility = if (flaw == null) GONE else VISIBLE
        retake.visibility = advice.visibility
        advice.text = flaw?.let { "${it.why} ${it.tip.substringAfter('·').trim().replaceFirstChar(Char::uppercase)}." } ?: ""
    }

    private fun button(text: String, fill: Int, ink: Int) = context.label(15f, ink, true).apply {
        this.text = text
        gravity = Gravity.CENTER
        background = rounded(fill, context.dp(26).toFloat(), Palette.LINE, context.dp(1))
        isClickable = true
    }
}

/** A code another phone can scan to download the app. Drawn from a picture, so it works offline. */
class ShareScreen(context: Context) : LinearLayout(context) {
    val send = wide("Share the link", Palette.LEAF, Palette.SOLID)
    val close = wide("Close", Palette.SURFACE, Palette.INK)

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setBackgroundColor(Palette.SOLID)
        setPadding(context.dp(24), 0, context.dp(24), 0)
        isClickable = true
        row(context.label(24f, Palette.INK, true).apply { text = "Share PlantLens"; gravity = Gravity.CENTER }, 28)
        row(context.label(14f, Palette.MUTED).apply {
            text = "Point another Android phone's camera at this code"
            gravity = Gravity.CENTER
            maxLines = 2
        }, 8)
        val code = ImageView(context).apply {
            setImageResource(R.drawable.qr_download)
            adjustViewBounds = true
            contentDescription = "QR code that downloads PlantLens"
        }
        addView(code, LayoutParams(-1, 0, 1f).apply { topMargin = context.dp(20); bottomMargin = context.dp(20) })
        row(context.label(13f, Palette.MUTED).apply {
            text = "About 420 MB, so use Wi-Fi. Android asks to allow installing from the browser. After that it works offline."
            gravity = Gravity.CENTER
            maxLines = 4
        })
        row(send, 20, height = context.dp(52))
        row(close, 10, height = context.dp(52))
        row(View(context), 0, height = context.dp(16))
    }

    private fun wide(name: String, fill: Int, ink: Int) = context.label(15f, ink, true).apply {
        text = name
        gravity = Gravity.CENTER
        background = rounded(fill, context.dp(26).toFloat(), Palette.LINE, context.dp(1))
        isClickable = true
    }
}

/** The photo with the identification card printed underneath, so nothing is covered. */
fun composePhoto(context: Context, photo: Bitmap, info: CardInfo, footer: String): Bitmap {
    val card = ResultCard(context)
    card.show(info)
    card.footer.text = footer
    card.footer.visibility = View.VISIBLE
    val designWidth = context.dp(400)
    card.measure(
        View.MeasureSpec.makeMeasureSpec(designWidth, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    card.layout(0, 0, designWidth, card.measuredHeight)
    // Sideways photos are wider, so keep the text at the size it would be on an upright one.
    val scale = minOf(photo.width, photo.height).toFloat() / designWidth
    val cardWidth = (photo.width / scale).toInt()
    card.measure(
        View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
    )
    card.layout(0, 0, cardWidth, card.measuredHeight)
    val height = photo.height + (card.measuredHeight * scale).toInt()
    val out = Bitmap.createBitmap(photo.width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    canvas.drawColor(Palette.SOLID)
    canvas.drawBitmap(photo, 0f, 0f, null)
    canvas.translate(0f, photo.height.toFloat())
    canvas.scale(scale, scale)
    card.draw(canvas)
    return out
}
