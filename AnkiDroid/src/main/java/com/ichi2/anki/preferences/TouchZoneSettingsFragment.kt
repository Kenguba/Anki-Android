// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.ichi2.anki.R
import com.ichi2.anki.drawer.DrawerMotionController
import com.ichi2.anki.drawer.TouchZoneConfig
import com.ichi2.anki.drawer.TouchZonePage
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt
import com.ichi2.anki.common.style.ShareStyleTokens as S

/** CF-PAGE-02: Swipe divider & touch zone settings (#006BFF fixed accent). */
class TouchZoneSettingsFragment : Fragment() {
    private val st get() = Prefs.touchZoneStorage
    private lateinit var overlay: DividerOverlay
    private lateinit var testBar: SpringBar
    private lateinit var pageSeek: LongPressSlider
    private lateinit var pageVal: TextView
    private lateinit var resetBtn: TextView
    private val tabs = linkedMapOf<TouchZonePage, TextView>()
    private var activePage = TouchZonePage.DECK_PICKER

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val eink = S.widgetStrokeWidthPx(ctx) > 0
        val host = FrameLayout(ctx).apply { setBackgroundColor(S.clBg(ctx)) }
        val root = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        root.addView(
            MyTopAppBarView(ctx).apply {
                id = R.id.my_top_app_bar
                applyStatusBarInsets = false
                title = getString(R.string.tz_title)
                setNavigationMode(MyTopAppBarTokens.NavMode.BACK)
                setOnNavigationClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
            },
            lp(-1, -2),
        )
        val body =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), dp(8), dp(16), dp(48))
            }

        fun addCard(
            bottom: Int = 16,
            block: LinearLayout.() -> Unit,
        ) = body.addView(
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                val p = dp(S.PD_16)
                setPadding(p, p, p, p)
                background = box(ctx, S.clCard(ctx), S.RD_24.toFloat())
                block()
            },
            lp(-1, -2, 0, bottom),
        )

        val globalVal = tv(ctx, fmtZone(st.globalPercent), 15, BLUE)
        addCard {
            addView(row(ctx, R.string.tz_global, globalVal))
            addView(
                zoneSlider(ctx, host, st.globalPercent, { globalVal.text = fmtZone(it) }) {
                    st.globalPercent = it
                    refreshPage()
                },
                h48(4),
            )
        }

        val sensVal = tv(ctx, "${st.sensitivity}", 15, BLUE)
        addCard {
            addView(row(ctx, R.string.tz_sens, sensVal))
            addView(
                LongPressSlider(ctx, 100, st.sensitivity, { "$it" }) { v, done ->
                    sensVal.text = "$v"
                    if (done) st.sensitivity = v
                },
                h48(4),
            )
        }

        val dampVal = tv(ctx, fmtF(st.damping), 14, BLUE)
        val stiffVal = tv(ctx, fmtF(st.stiffness), 14, BLUE)
        testBar = SpringBar(ctx, getString(R.string.tz_test), eink).apply { set(st.damping, st.stiffness) }
        addCard {
            addView(tv(ctx, getString(R.string.tz_spring), 15, S.clTx(ctx)), lp(-1, -2, 0, 8))
            addView(row(ctx, R.string.tz_zeta, dampVal))
            addView(
                LongPressSlider(ctx, 100, ((st.damping - 0.2f) * 100f).roundToInt(), { fmtF(0.2f + it / 100f) }) { v, done ->
                    val z = TouchZoneConfig.clampDamping(0.2f + v / 100f)
                    dampVal.text = fmtF(z)
                    if (done) st.damping = z
                    testBar.set(z, st.stiffness)
                },
                h48(),
            )
            addView(row(ctx, R.string.tz_omega, stiffVal))
            addView(
                LongPressSlider(ctx, 110, ((st.stiffness - 3f) * 10f).roundToInt(), { fmtF(3f + it / 10f) }) { v, done ->
                    val w = TouchZoneConfig.clampStiffness(3f + v / 10f)
                    stiffVal.text = fmtF(w)
                    if (done) st.stiffness = w
                    testBar.set(st.damping, w)
                },
                h48(),
            )
            addView(testBar, h48(8))
        }

        pageVal = tv(ctx, "", 13, BLUE)
        val tabRow = LinearLayout(ctx)
        TouchZonePage.entries.forEach { page ->
            val tab =
                btn(ctx, getString(page.labelResId), S.clTx(ctx)) {
                    activePage = page
                    refreshPage()
                }
            tabs[page] = tab
            tabRow.addView(tab, LinearLayout.LayoutParams(0, dp(48), 1f).apply { if (page.ordinal > 0) leftMargin = dp(8) })
        }
        pageSeek =
            zoneSlider(ctx, host, st.effectivePercent(activePage), { pageVal.text = fmtZone(it) }) {
                st.setPageOverride(activePage, it)
                refreshPage()
            }
        resetBtn =
            btn(ctx, getString(R.string.tz_reset), BLUE) {
                st.clearPageOverride(activePage)
                refreshPage()
            }
        addCard(0) {
            addView(row(ctx, R.string.tz_pages, pageVal))
            addView(tabRow, lp(-1, -2, 8, 8))
            addView(pageSeek, h48())
            addView(resetBtn, h48(8))
        }

        root.addView(
            ScrollView(ctx).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                addView(body, FrameLayout.LayoutParams(-1, -2))
            },
            LinearLayout.LayoutParams(-1, 0, 1f),
        )
        host.addView(root, FrameLayout.LayoutParams(-1, -1))
        overlay = DividerOverlay(ctx, eink)
        host.addView(overlay, FrameLayout.LayoutParams(-1, -1))
        refreshPage()
        return host
    }

    override fun onPause() {
        if (::testBar.isInitialized) testBar.stop()
        if (::overlay.isInitialized) overlay.show(0, false)
        super.onPause()
    }

    private fun refreshPage() {
        val ctx = requireContext()
        val ov = st.pageOverride(activePage)
        pageSeek.setValue(ov ?: st.globalPercent)
        pageVal.text = if (ov == null) getString(R.string.tz_follow, st.globalPercent) else fmtZone(ov)
        resetBtn.isEnabled = ov != null
        resetBtn.alpha = if (ov != null) 1f else OP_DIS
        resetBtn.background = box(ctx, S.clCard2(ctx), RD_10)
        tabs.forEach { (page, tab) ->
            val sel = page == activePage
            tab.setTextColor(if (sel) Color.WHITE else S.clTx(ctx))
            tab.background = box(ctx, if (sel) BLUE else S.clCard2(ctx), RD_10)
        }
    }

    private fun zoneSlider(
        ctx: Context,
        host: View,
        init: Int,
        onPreview: (Int) -> Unit,
        onCommit: (Int) -> Unit,
    ) = LongPressSlider(
        ctx,
        100,
        init,
        { "$it" },
        { p ->
            overlay.show(p, true)
            excl(host, true)
        },
    ) { p, done ->
        overlay.show(p, !done)
        if (done) {
            excl(host, false)
            onCommit(p)
        } else {
            onPreview(p)
        }
    }

    private fun excl(
        host: View,
        on: Boolean,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            host.systemGestureExclusionRects =
                if (on && host.width > 0) listOf(Rect(0, 0, host.width, host.height)) else emptyList()
        }
    }

    private fun fmtZone(p: Int) = if (p <= 0) getString(R.string.tz_off) else "$p%"

    private fun fmtF(v: Float) = String.format(Locale.US, "%.2f", v)

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun h48(top: Int = 0) = lp(-1, dp(48), top)

    private fun lp(
        w: Int,
        h: Int,
        top: Int = 0,
        bottom: Int = 0,
    ) = LinearLayout.LayoutParams(w, h).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun row(
        ctx: Context,
        titleRes: Int,
        tail: TextView,
    ) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(tv(ctx, getString(titleRes), 15, S.clTx(ctx)), LinearLayout.LayoutParams(0, -2, 1f))
        addView(tail)
    }

    private fun btn(
        ctx: Context,
        text: String,
        color: Int,
        onClick: () -> Unit,
    ) = tv(ctx, text, 13, color).apply {
        gravity = Gravity.CENTER
        isFocusable = true
        setOnClickListener { onClick() }
    }

    private fun tv(
        ctx: Context,
        text: String,
        sp: Int,
        color: Int,
    ) = TextView(ctx).apply {
        this.text = text
        textSize = sp.toFloat()
        includeFontPadding = false
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(color)
    }

    private fun box(
        ctx: Context,
        fill: Int,
        radiusDp: Float,
    ) = GradientDrawable().apply {
        setColor(fill)
        cornerRadius = radiusDp * ctx.resources.displayMetrics.density
        val sw = S.widgetStrokeWidthPx(ctx)
        if (sw > 0) setStroke(sw, S.widgetStrokeColor(ctx))
    }

    private class LongPressSlider(
        ctx: Context,
        private val max: Int,
        init: Int,
        private val fmt: (Int) -> String,
        private val onStart: ((Int) -> Unit)? = null,
        private val onUpdate: (Int, Boolean) -> Unit,
    ) : View(ctx) {
        private val d get() = resources.displayMetrics.density
        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeCap = Paint.Cap.ROUND
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
        private var value = init.coerceIn(0, max)
        private var ptr = -1
        private var x0 = 0f
        private var y0 = 0f
        private var on = false
        private val wake =
            Runnable {
                if (ptr >= 0 && !on) {
                    on = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    value = valAt(x0)
                    onStart?.invoke(value)
                    onUpdate(value, false)
                    invalidate()
                }
            }

        fun setValue(v: Int) {
            if (!on) {
                value = v.coerceIn(0, max)
                invalidate()
            }
        }

        private fun valAt(x: Float): Int {
            val r = 15f * d
            return (((x - r) / (width - 2f * r).coerceAtLeast(1f)).coerceIn(0f, 1f) * max).roundToInt()
        }

        override fun onDraw(canvas: Canvas) {
            val cy = height / 2f
            val trH = 16f * d
            val frac = if (max > 0) value.toFloat() / max else 0f
            val cx = 15f * d + (width - 30f * d).coerceAtLeast(1f) * frac
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = trH
            paint.color = S.clCard2(context)
            canvas.drawLine(trH / 2f, cy, width - trH / 2f, cy, paint)
            if (frac > 0f) {
                paint.color = BLUE
                canvas.drawLine(trH / 2f, cy, cx, cy, paint)
            }
            paint.style = Paint.Style.FILL
            val r = (if (on) 15f else 12f) * d
            paint.color = Color.WHITE
            canvas.drawCircle(cx, cy, r, paint)
            paint.color = BLUE
            canvas.drawCircle(cx, cy, r - 2f * d, paint)
            val txt = fmt(value)
            paint.color = Color.WHITE
            paint.textSize = (if (txt.length <= 2) 11f else if (txt.length == 3) 10f else 8.5f) * d
            canvas.drawText(txt, cx, cy - (paint.ascent() + paint.descent()) / 2f, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    removeCallbacks(wake)
                    ptr = e.getPointerId(0)
                    x0 = e.x
                    y0 = e.y
                    on = false
                    postDelayed(wake, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    val i = e.findPointerIndex(ptr)
                    if (i < 0) return false
                    if (!on) {
                        if (hypot(e.getX(i) - x0, e.getY(i) - y0) > slop) {
                            removeCallbacks(wake)
                            ptr = -1
                            return false
                        }
                        return true
                    }
                    val next = valAt(e.getX(i))
                    if (next != value) {
                        value = next
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onUpdate(value, false)
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(wake)
                    if (on) {
                        on = false
                        parent?.requestDisallowInterceptTouchEvent(false)
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        onUpdate(value, true)
                        invalidate()
                    }
                    ptr = -1
                }
            }
            return true
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(wake)
            super.onDetachedFromWindow()
        }
    }

    private class DividerOverlay(
        ctx: Context,
        private val eink: Boolean,
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var percent = 0
        private var active = false

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun show(
            value: Int,
            visible: Boolean,
        ) {
            percent = TouchZoneConfig.clampPercent(value)
            active = visible
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (!active || width <= 0) return
            val x = width * percent / 100f
            if (!eink && x > 0f) {
                paint.style = Paint.Style.FILL
                paint.color = 0x24006BFF
                canvas.drawRect(0f, 0f, x, height.toFloat(), paint)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (if (eink) 3f else 2.5f) * resources.displayMetrics.density
            paint.color = BLUE
            canvas.drawLine(x, 0f, x, height.toFloat(), paint)
        }
    }

    private class SpringBar(
        ctx: Context,
        private val label: String,
        private val eink: Boolean,
    ) : View(ctx) {
        private val d get() = resources.displayMetrics.density
        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
        private val spring = DrawerMotionController.Spring()
        private val rect = RectF()
        private var grab = 0f
        private var running = false
        private var lastNs = 0L
        private var vt: VelocityTracker? = null
        private val tick =
            object : Runnable {
                override fun run() {
                    if (!running) return
                    val now = System.nanoTime()
                    running = spring.step((now - lastNs) / 1e9f)
                    lastNs = now
                    invalidate()
                    if (running) postOnAnimation(this)
                }
            }

        fun set(
            zeta: Float,
            omega: Float,
        ) {
            spring.zeta = zeta
            spring.omega = omega
        }

        private fun dropVt() {
            vt?.recycle()
            vt = null
        }

        fun stop() {
            running = false
            removeCallbacks(tick)
            dropVt()
            spring.position = 0f
            spring.velocity = 0f
            invalidate()
        }

        private fun hw() = (width * 0.38f).coerceAtLeast(64f * d)

        private fun tr() = (width - hw()).coerceAtLeast(1f)

        override fun onDraw(canvas: Canvas) {
            val rad = RD_10 * d
            val w = hw()
            val kx = (spring.position * tr()).coerceIn(0f, tr())
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            paint.color = S.clCard2(context)
            canvas.drawRoundRect(rect, rad, rad, paint)
            rect.set(kx, 0f, kx + w, height.toFloat())
            paint.color = BLUE
            canvas.drawRoundRect(rect, rad, rad, paint)
            paint.color = Color.WHITE
            paint.textSize = 12f * d
            canvas.drawText(label, kx + w / 2f, height / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val t = tr()
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    running = false
                    removeCallbacks(tick)
                    dropVt()
                    vt = VelocityTracker.obtain().apply { addMovement(event) }
                    grab = event.x - spring.position * t
                }
                MotionEvent.ACTION_MOVE -> {
                    vt?.addMovement(event)
                    spring.position = ((event.x - grab) / t).coerceIn(0f, 1f)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    vt?.addMovement(event)
                    vt?.computeCurrentVelocity(1000, TouchZoneConfig.MAX_RELEASE_VELOCITY_PX * 3f)
                    spring.velocity = (vt?.xVelocity ?: 0f) / t
                    dropVt()
                    spring.target = 0f
                    if (eink || !DrawerMotionController.animationsEnabled(context)) {
                        stop()
                    } else {
                        running = true
                        lastNs = System.nanoTime()
                        postOnAnimation(tick)
                    }
                }
            }
            return true
        }
    }

    companion object {
        private const val BLUE = TouchZoneConfig.ACCENT_BLUE
        private const val RD_10 = 10f
        private const val OP_DIS = 0.38f
    }
}
