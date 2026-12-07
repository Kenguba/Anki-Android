// SPDX-License-Identifier: GPL-3.0-or-later

// ಠ_ಠ This is required to override a package-private method to block animations
@file:Suppress("PackageDirectoryMismatch")

package androidx.drawerlayout.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import androidx.core.view.GravityCompat
import androidx.core.view.isGone
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.common.annotations.CoverageOptIn

@CoverageOptIn
class ClosableDrawerLayout : DrawerLayout {
    private var animationEnabled = true

    // Start-edge pull zone (36dp): feathered glow lights it while dragged.
    private val pullZonePx = (36 * resources.displayMetrics.density).toInt()
    private val glowBand = pullZonePx * 1.8f
    private val glowPaint = Paint()
    private var glowShader: Shader? = null
    private var pullGlow = 0f
    private var pullDragging = false
    private var prevOffset = 0f
    private val zone = Rect()

    constructor(context: Context) : super(context)
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs)
    constructor(context: Context, attrs: AttributeSet?, defStyle: Int) : super(context, attrs, defStyle)

    init {
        addDrawerListener(
            object : SimpleDrawerListener() {
                override fun onDrawerStateChanged(newState: Int) {
                    pullDragging = newState == STATE_DRAGGING
                    if (!pullDragging) setPullGlow(0f)
                }

                override fun onDrawerSlide(
                    drawerView: View,
                    slideOffset: Float,
                ) {
                    val glow = if (slideOffset >= prevOffset) (slideOffset * 3f).coerceAtMost(1f) * (1f - slideOffset) else 0f
                    if (pullDragging) setPullGlow(glow)
                    prevOffset = slideOffset
                }
            },
        )
    }

    private fun setPullGlow(value: Float) {
        if (pullGlow == value) return
        pullGlow = value
        invalidate()
    }

    // Drag helpers are private; widen their edge size reflectively.
    private fun widenPullZone() {
        for (name in listOf("mLeftDragger", "mRightDragger")) {
            runCatching {
                val field = DrawerLayout::class.java.getDeclaredField(name).apply { isAccessible = true }
                val dragger = field.get(this) ?: return@runCatching
                val edge = dragger.javaClass.getDeclaredField("mEdgeSize").apply { isAccessible = true }
                edge.setInt(dragger, pullZonePx)
            }
        }
    }

    override fun onLayout(
        changed: Boolean,
        l: Int,
        t: Int,
        r: Int,
        b: Int,
    ) {
        super.onLayout(changed, l, t, r, b)
        widenPullZone()
        // Claim the pull zone back from the system back gesture.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
            val top = (height - 200 * resources.displayMetrics.density).toInt()
            if (rtl) zone.set(width - pullZonePx, top, width, height) else zone.set(0, top, pullZonePx, height)
            val excluded = getDrawerLockMode(GravityCompat.START) == LOCK_MODE_LOCKED_CLOSED
            systemGestureExclusionRects = if (excluded) emptyList() else listOf(zone)
        }
    }

    override fun onSizeChanged(
        w: Int,
        h: Int,
        oldw: Int,
        oldh: Int,
    ) {
        super.onSizeChanged(w, h, oldw, oldh)
        val base = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, Color.TRANSPARENT)
        glowShader =
            LinearGradient(
                0f,
                0f,
                glowBand,
                0f,
                ColorUtils.setAlphaComponent(base, 128),
                ColorUtils.setAlphaComponent(base, 0),
                Shader.TileMode.CLAMP,
            )
    }

    override fun drawChild(
        canvas: Canvas,
        child: View,
        drawingTime: Long,
    ): Boolean = super.drawChild(canvas, child, drawingTime).also { if (!isDrawerView(child)) drawGlow(canvas) }

    private fun drawGlow(canvas: Canvas) {
        if (pullGlow > 0f) {
            glowPaint.shader = glowShader ?: return
            glowPaint.alpha = (pullGlow * 255).toInt()
            canvas.withSave {
                if (layoutDirection == View.LAYOUT_DIRECTION_RTL) {
                    translate(width.toFloat(), 0f)
                    scale(-1f, 1f)
                }
                drawRect(0f, 0f, glowBand, height.toFloat(), glowPaint)
            }
        }
    }

    fun setAnimationEnabled(useAnimation: Boolean) {
        animationEnabled = useAnimation
    }

    override fun onMeasure(
        widthMeasureSpec: Int,
        heightMeasureSpec: Int,
    ) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val pw = MeasureSpec.getSize(widthMeasureSpec)
        val vp = paddingTop + paddingBottom
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val lp = c.layoutParams as? LayoutParams ?: continue
            if (c.isGone || lp.gravity == Gravity.NO_GRAVITY) continue
            val availW = (pw - lp.leftMargin - lp.rightMargin).coerceAtLeast(0)
            val w = if (lp.width == MATCH_PARENT) availW else lp.width.coerceAtMost(availW)
            if (w <= c.measuredWidth) continue
            val hs = getChildMeasureSpec(heightMeasureSpec, vp + lp.topMargin + lp.bottomMargin, lp.height)
            c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), hs)
        }
    }

    // This is called internally (onTouchEvent outside the control will close it), so we need it here
    public override fun closeDrawers(peekingOnly: Boolean) {
        // TODO: This fails due to #7344 - tapping on the left side partially opens the menu and blocks the UI
        // permanently. I didn't work too hard on resolving this, but it didn't seem like a simple fix.

        // if (!mAnimationEnabled) {
        //     closeDrawer(GravityCompat.START, false);
        // }
        super.closeDrawers(peekingOnly)
    }
}
