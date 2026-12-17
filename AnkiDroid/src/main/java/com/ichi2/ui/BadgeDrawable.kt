// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import androidx.annotation.ColorInt

/**
 * Creates a new wrapper around the specified drawable.
 *
 * @param dr the drawable to wrap
 */
class BadgeDrawable(
    dr: Drawable?,
    @ColorInt textColor: Int,
) : DrawableWrapper(dr) {
    private val paint: Paint = Paint()
    private var badge: Drawable? = null
    private var text: String? = null
    private var textX = 0f
    private var textY = 0f
    private var offsetXPx = 0
    private var offsetYPx = 0

    fun setBadgeDrawable(view: Drawable) {
        badge = view
        invalidateSize()
    }

    fun setOffsetPx(
        dx: Int,
        dy: Int,
    ) {
        offsetXPx = dx
        offsetYPx = dy
        invalidateSize()
    }

    internal fun badgeBounds(): Rect = badge?.bounds?.let(::Rect) ?: Rect()

    private fun invalidateSize() {
        // This goes out of bounds - it seems to be fine
        val size = (intrinsicWidth * iconScale).toInt()
        paint.textSize = (size * 0.8).toFloat()
        val left = left.toInt() + offsetXPx
        val bottom = bottom.toInt() + offsetYPx
        val right = left + size
        val top = bottom - size
        if (badge != null) {
            badge!!.setBounds(left, top, right, bottom)
        }
        val vcenter = (top + bottom) / 2.0f
        textX = (left + right) / 2.0f
        textY = vcenter - (paint.descent() + paint.ascent()) / 2
    }

    private val bottom: Double
        get() {
            val h = intrinsicHeight
            return if (isShowingText) {
                h * 0.45
            } else {
                h * iconScale
            }
        }
    private val left: Double
        get() {
            val w = intrinsicWidth
            return if (isShowingText) {
                w * 0.55
            } else {
                w - w * iconScale
            }
        }
    private val iconScale: Double
        get() =
            if (isShowingText) {
                ICON_SCALE_TEXT
            } else {
                ICON_SCALE_BARE
            }
    private val isShowingText: Boolean
        get() = text != null && text!!.isNotEmpty()

    fun setText(c: Char) {
        text = String(charArrayOf(c))
        invalidateSize()
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        if (badge != null) {
            badge!!.draw(canvas)
            if (text != null) {
                canvas.drawText(text!!, textX, textY, paint)
            }
        }
    }

    companion object {
        const val ICON_SCALE_TEXT = 0.70
        const val ICON_SCALE_BARE = 0.40
    }

    init {
        paint.typeface = Typeface.DEFAULT_BOLD
        paint.textAlign = Paint.Align.CENTER
        paint.color = textColor
    }
}
