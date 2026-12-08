package com.plantlens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils

/* A picture made for sending to other people: the plant fills it, the facts sit along the bottom. */

class ShareFacts(
    val title: String, val sci: String, val family: String, val chip: String, val origin: Origin,
    val hazard: String?, val pet: String?, val date: String,
)

private const val W = 1080
private const val H = 1350
private const val PAD = 64f

/** [photo] is the plain camera picture. No location is ever put on the card. */
fun composeShareCard(context: Context, photo: Bitmap, f: ShareFacts): Bitmap {
    val out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    // Centre crop to fill the whole card.
    val scale = maxOf(W.toFloat() / photo.width, H.toFloat() / photo.height)
    val cw = (W / scale).toInt()
    val ch = (H / scale).toInt()
    val left = (photo.width - cw) / 2
    val top = (photo.height - ch) / 2
    canvas.drawBitmap(photo, Rect(left, top, left + cw, top + ch), Rect(0, 0, W, H), paint)

    fun text(size: Float, color: Int, bold: Boolean = false, italic: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(if (bold) "sans-serif-medium" else "sans-serif", if (italic) Typeface.ITALIC else Typeface.NORMAL)
    }
    fun block(s: String, p: TextPaint, width: Float, lines: Int) = StaticLayout.Builder
        .obtain(s, 0, s.length, p, width.toInt())
        .setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
        .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false).build()

    // Everything is measured first, then laid out upwards from the bottom edge.
    val qrSide = 168f
    val title = block(f.title, text(82f, Palette.INK, true), W - 2 * PAD, 2)
    val latin = listOf(f.sci, if (f.family.isEmpty()) "" else f.family).filter { it.isNotEmpty() }.joinToString("  ·  ")
    val sub = if (latin.isEmpty()) null else block(latin, text(38f, Palette.MUTED, italic = true), W - 2 * PAD, 1)
    val warnings = listOfNotNull(
        f.hazard?.let { Palette.DANGER to "⚠  $it" },
        f.pet?.let { Palette.SUN to "🐾  $it" },
    ).map { (color, s) -> color to block(s, text(34f, Palette.SOLID, true), W - 2 * PAD - 48, 2) }
    val chips = buildList {
        add((if (f.chip == "CONFIDENT") Palette.LEAF else Palette.SUN) to f.chip)
        when (f.origin) {
            Origin.NATIVE -> add(Palette.INK to "NATIVE HERE")
            Origin.INTRODUCED -> add(Palette.INK to "INTRODUCED")
            Origin.INVASIVE -> add(Palette.DANGER to "INVASIVE")
            Origin.UNKNOWN -> {}
        }
    }

    val footerTop = H - PAD - qrSide
    var height = title.height + 18f
    sub?.let { height += it.height + 14f }
    for ((_, w) in warnings) height += w.height + 36f + 16f
    val chipHeight = 58f
    var y = footerTop - 36f - height - chipHeight - 22f

    // Darken the lower part so the words read on any photo.
    paint.shader = LinearGradient(0f, y - 260f, 0f, y + 80f,
        intArrayOf(0x00101A14, 0xEE101A14.toInt()), null, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, y - 260f, W.toFloat(), H.toFloat(), paint)
    paint.shader = null

    var x = PAD
    val chipText = text(28f, Palette.SOLID, true).apply { letterSpacing = 0.08f }
    for ((color, s) in chips) {
        val width = chipText.measureText(s) + 48
        paint.color = color
        canvas.drawRoundRect(RectF(x, y, x + width, y + chipHeight), 29f, 29f, paint)
        canvas.drawText(s, x + 24, y + 39, chipText)
        x += width + 14
    }
    y += chipHeight + 22

    fun put(l: StaticLayout, atX: Float, atY: Float) {
        canvas.save(); canvas.translate(atX, atY); l.draw(canvas); canvas.restore()
    }
    put(title, PAD, y); y += title.height + 18
    sub?.let { put(it, PAD, y); y += it.height + 14 }
    for ((color, w) in warnings) {
        paint.color = color
        canvas.drawRoundRect(RectF(PAD, y, W - PAD, y + w.height + 36), 22f, 22f, paint)
        put(w, PAD + 24, y + 18)
        y += w.height + 36 + 16
    }

    paint.color = Palette.LINE
    canvas.drawRect(PAD, footerTop - 20, W - PAD, footerTop - 18, paint)
    val textWidth = W - 2 * PAD - qrSide - 32
    put(block("PlantLens", text(44f, Palette.LEAF, true), textWidth, 1), PAD, footerTop + 8)
    put(block("Found ${f.date}", text(30f, Palette.INK), textWidth, 1), PAD, footerTop + 68)
    put(block("Automated ID. Never eat or touch a plant based on it.", text(24f, Palette.MUTED), textWidth, 2), PAD, footerTop + 112)
    val qr = BitmapFactory.decodeResource(context.resources, R.drawable.qr_download)
    paint.color = -1
    canvas.drawRoundRect(RectF(W - PAD - qrSide, footerTop, W - PAD, footerTop + qrSide), 16f, 16f, paint)
    // No smoothing: the squares of the code must stay sharp.
    canvas.drawBitmap(qr, null, RectF(W - PAD - qrSide + 8, footerTop + 8, W - PAD - 8, footerTop + qrSide - 8), Paint())
    return out
}
