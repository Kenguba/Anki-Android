// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader.TileMode.CLAMP
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.util.LruCache
import androidx.core.graphics.createBitmap
import com.ichi2.anki.libanki.DeckId
import kotlin.math.abs

/** Programmatic Book 003 ("柔圆精装") cover renderer with 6 MB offscreen [LruCache]. */
class BookCoverDrawable(
    ctx: Context,
    private val deckId: DeckId,
    private val title: String,
    private val badge: String,
    private val isNight: Boolean,
) : Drawable() {
    private val d = ctx.resources.displayMetrics.density
    private val sd = ctx.resources.displayMetrics.density * ctx.resources.configuration.fontScale
    private val pal = paletteFor(deckId, title)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clipPath = Path()
    private val rect = RectF()
    private val radii = floatArrayOf(5f * d, 5f * d, 12f * d, 12f * d, 12f * d, 12f * d, 5f * d, 5f * d)
    private val tp =
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = -1
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

    override fun draw(canvas: Canvas) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return
        val key = "$deckId|$title|$badge|$w|$h|$isNight"
        val bmp =
            bitmapCache.get(key)?.takeIf { !it.isRecycled }
                ?: createBitmap(w, h).also {
                    render(Canvas(it), w.toFloat(), h.toFloat())
                    bitmapCache.put(key, it)
                }
        canvas.drawBitmap(bmp, bounds.left.toFloat(), bounds.top.toFloat(), null)
    }

    private fun render(
        c: Canvas,
        w: Float,
        h: Float,
    ) {
        val bw = BASE_W_DP * d
        val bh = BASE_H_DP * d
        rect.set(0f, 0f, bw, bh)
        clipPath.reset()
        clipPath.addRoundRect(rect, radii, Path.Direction.CW)
        c.save()
        c.scale(w / bw, h / bh)
        c.clipPath(clipPath)
        paint.alpha = 255
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, 0f, bw * 0.85f, bh, pal.first, pal.second, CLAMP)
        c.drawRect(rect, paint)
        val spineW = 11f * d
        paint.shader = LinearGradient(0f, 0f, spineW, 0f, intArrayOf(0x21000000, 0x14FFFFFF, 0), floatArrayOf(0f, 0.55f, 1f), CLAMP)
        c.drawRect(0f, 0f, spineW, bh, paint)
        paint.shader =
            LinearGradient(0f, 0f, bw * 0.65f, bh * 0.45f, intArrayOf(0x0AFFFFFF, 0x03FFFFFF, 0), floatArrayOf(0f, 0.48f, 1f), CLAMP)
        c.drawRect(rect, paint)
        paint.shader = null
        paint.color = 0x26FFFFFF
        paint.strokeWidth = 1f
        c.drawLine(bw - 1.5f, 0f, bw - 1.5f, bh, paint)
        val l = 14f * d
        val r = bw - 10f * d
        tp.clearShadowLayer()
        tp.color = 0xB3FFFFFF.toInt()
        tp.textSize = 7.5f * sd
        c.drawText("DECK", l, 17f * d, tp)
        paint.color = 0xADFFFFFF.toInt()
        paint.strokeWidth = 1f
        c.drawLine(l, 23f * d, r, 23f * d, paint)
        paint.color = 0x1FFFFFFF
        c.drawLine(l, 23f * d + 2f, r, 23f * d + 2f, paint)
        val clean = stripEmoji(title).ifBlank { title }
        val top = 31f * d
        val botY = bh - 22f * d
        val maxH = (botY - top - 4f * d).coerceAtLeast(16f * d)
        val availW = (r - l).toInt().coerceAtLeast(1)
        tp.color = -1
        tp.setShadowLayer(1.5f * d, 0f, d, 0x38000000)
        val sl = buildTitleLayout(clean, availW, maxH)
        c.save()
        c.translate(l, top)
        sl.draw(c)
        c.restore()
        paint.color = 0x38FFFFFF
        paint.strokeWidth = 0.75f * d
        c.drawLine(l, botY, r, botY, paint)
        if (badge.isNotEmpty()) {
            tp.clearShadowLayer()
            tp.color = 0xB8FFFFFF.toInt()
            tp.textSize = 8.5f * sd
            c.drawText(badge, l, bh - 9f * d, tp)
        }
        if (isNight) {
            paint.style = Paint.Style.STROKE
            paint.color = 0x1FFFFFFF
            paint.strokeWidth = 1f
            c.drawPath(clipPath, paint)
        }
        c.restore()
    }

    private fun buildTitleLayout(
        text: String,
        widthPx: Int,
        maxH: Float,
    ): StaticLayout {
        var last: StaticLayout? = null
        for (sp in floatArrayOf(14f, 13f, 12f, 11f, 10f)) {
            tp.textSize = sp * sd
            val sl =
                StaticLayout.Builder
                    .obtain(text, 0, text.length, tp, widthPx)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(0f, 1.18f)
                    .setIncludePad(false)
                    .build()
            last = sl
            if (sl.height <= maxH) return sl
        }
        return last!!
    }

    override fun setAlpha(a: Int) {
        paint.alpha = a
        invalidateSelf()
    }

    override fun setColorFilter(cf: ColorFilter?) {
        paint.colorFilter = cf
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        const val BASE_W_DP = 104f
        const val BASE_H_DP = 148f

        private val PALETTE =
            arrayOf(
                0xFF2B5CE6.toInt() to 0xFF173A8F.toInt(),
                0xFFD7263D.toInt() to 0xFF8F1020.toInt(),
                0xFF7D4BD1.toInt() to 0xFF43206F.toInt(),
                0xFF2FA84F.toInt() to 0xFF14632E.toInt(),
                0xFFE95A78.toInt() to 0xFFB32445.toInt(),
                0xFFE87A1E.toInt() to 0xFFA84D0C.toInt(),
                0xFF1D8A99.toInt() to 0xFF0F5560.toInt(),
                0xFF4752C4.toInt() to 0xFF283085.toInt(),
            )
        private val bitmapCache =
            object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
                override fun sizeOf(
                    key: String,
                    value: Bitmap,
                ): Int = value.allocationByteCount
            }

        fun paletteFor(
            deckId: DeckId,
            name: String,
        ): Pair<Int, Int> {
            val h = if (deckId != 0L) deckId.hashCode() else name.hashCode()
            return PALETTE[abs(h) % PALETTE.size]
        }

        fun accentColorFor(
            deckId: DeckId,
            name: String,
        ): Int = paletteFor(deckId, name).first

        fun clearCache() = bitmapCache.evictAll()

        fun cacheEntryCount(): Int = bitmapCache.size()

        fun stripEmoji(input: String): String =
            buildString(input.length) {
                var i = 0
                while (i < input.length) {
                    val cp = input.codePointAt(i)
                    if (cp !in 0x1F1E6..0x1F1FF && cp !in 0x1F300..0x1FAFF && cp !in 0x2600..0x27BF) {
                        appendCodePoint(cp)
                    }
                    i += Character.charCount(cp)
                }
            }.trim()
    }
}
