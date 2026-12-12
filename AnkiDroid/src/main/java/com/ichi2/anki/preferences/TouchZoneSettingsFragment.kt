// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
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
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.fragment.app.Fragment
import com.ichi2.anki.R
import com.ichi2.anki.drawer.DrawerMotionController
import com.ichi2.anki.drawer.DrawerPalette
import com.ichi2.anki.drawer.TouchZoneConfig
import com.ichi2.anki.drawer.TouchZonePage
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.themes.Themes
import java.util.Locale
import kotlin.math.roundToInt

/** CF-PAGE-02: Swipe divider & touch zone settings (#006BFF fixed accent). */
class TouchZoneSettingsFragment : Fragment() {
    private val storage get() = Prefs.touchZoneStorage
    private lateinit var overlay: DividerOverlay
    private lateinit var testBar: SpringBar
    private lateinit var pageSeek: SeekBar
    private lateinit var pageVal: TextView
    private lateinit var resetBtn: TextView
    private val tabs = linkedMapOf<TouchZonePage, TextView>()
    private var activePage = TouchZonePage.DECK_PICKER
    private val isEink: Boolean
        get() = Themes.currentTheme == DayTheme.EINK || Themes.currentTheme == NightTheme.EINK

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val ctx = requireContext()
        val host = FrameLayout(ctx).apply { setBackgroundColor(DrawerPalette.color(ctx, DrawerPalette.PAGE)) }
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

        val globalVal = tv(ctx, fmtZone(storage.globalPercent), 15, BLUE)
        body.addView(
            card(ctx).apply {
                addView(row(ctx, R.string.tz_global, globalVal))
                addView(
                    zoneSeek(ctx, host, storage.globalPercent, { globalVal.text = fmtZone(it) }) {
                        storage.globalPercent = it
                        refreshPage()
                    },
                    lp(-1, dp(48), 4),
                )
            },
            lp(-1, -2, 0, 16),
        )

        val sensVal = tv(ctx, "${storage.sensitivity}", 15, BLUE)
        body.addView(
            card(ctx).apply {
                addView(row(ctx, R.string.tz_sens, sensVal))
                addView(
                    seek(ctx, 100, storage.sensitivity) {
                        sensVal.text = "$it"
                        storage.sensitivity = it
                    },
                    lp(-1, dp(48), 4),
                )
            },
            lp(-1, -2, 0, 16),
        )

        val dampVal = tv(ctx, fmtFloat(storage.damping), 14, BLUE)
        val stiffVal = tv(ctx, fmtFloat(storage.stiffness), 14, BLUE)
        testBar = SpringBar(ctx, getString(R.string.tz_test), isEink).apply { set(storage.damping, storage.stiffness) }
        body.addView(
            card(ctx).apply {
                addView(tv(ctx, getString(R.string.tz_spring), 15, DrawerPalette.INK), lp(-1, -2, 0, 8))
                addView(row(ctx, R.string.tz_zeta, dampVal))
                addView(
                    seek(ctx, 100, ((storage.damping - 0.2f) * 100f).roundToInt()) {
                        val z = TouchZoneConfig.clampDamping(0.2f + it / 100f)
                        dampVal.text = fmtFloat(z)
                        storage.damping = z
                        testBar.set(z, storage.stiffness)
                    },
                    lp(-1, dp(48)),
                )
                addView(row(ctx, R.string.tz_omega, stiffVal))
                addView(
                    seek(ctx, 110, ((storage.stiffness - 3f) * 10f).roundToInt()) {
                        val w = TouchZoneConfig.clampStiffness(3f + it / 10f)
                        stiffVal.text = fmtFloat(w)
                        storage.stiffness = w
                        testBar.set(storage.damping, w)
                    },
                    lp(-1, dp(48)),
                )
                addView(testBar, lp(-1, dp(48), 8))
            },
            lp(-1, -2, 0, 16),
        )

        pageVal = tv(ctx, "", 13, BLUE)
        val tabRow = LinearLayout(ctx)
        TouchZonePage.entries.forEach { page ->
            val tab =
                tv(ctx, getString(page.labelResId), 13, DrawerPalette.INK).apply {
                    gravity = Gravity.CENTER
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        activePage = page
                        refreshPage()
                    }
                }
            tabs[page] = tab
            tabRow.addView(
                tab,
                LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    if (page.ordinal > 0) leftMargin = dp(8)
                },
            )
        }
        pageSeek =
            zoneSeek(ctx, host, storage.effectivePercent(activePage), { pageVal.text = fmtZone(it) }) {
                storage.setPageOverride(activePage, it)
                refreshPage()
            }
        resetBtn =
            tv(ctx, getString(R.string.tz_reset), 13, BLUE).apply {
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    storage.clearPageOverride(activePage)
                    refreshPage()
                }
            }
        body.addView(
            card(ctx).apply {
                addView(row(ctx, R.string.tz_pages, pageVal))
                addView(tabRow, lp(-1, -2, 8, 8))
                addView(pageSeek, lp(-1, dp(48)))
                addView(resetBtn, lp(-1, dp(48), 8))
            },
        )

        val scroll =
            ScrollView(ctx).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                addView(body, FrameLayout.LayoutParams(-1, -2))
            }
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        host.addView(root, FrameLayout.LayoutParams(-1, -1))
        overlay = DividerOverlay(ctx, isEink)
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
        val ov = storage.pageOverride(activePage)
        val line = DrawerPalette.color(ctx, DrawerPalette.LINE)
        pageSeek.progress = ov ?: storage.globalPercent
        pageVal.text = if (ov == null) getString(R.string.tz_follow, storage.globalPercent) else fmtZone(ov)
        resetBtn.isEnabled = ov != null
        resetBtn.alpha = if (ov != null) 1f else 0.45f
        resetBtn.background = box(ctx, Color.TRANSPARENT, 12f, if (ov != null) BLUE else line)
        tabs.forEach { (page, tab) ->
            val selected = page == activePage
            tab.setTextColor(if (selected) Color.WHITE else DrawerPalette.ink(ctx, DrawerPalette.INK))
            tab.background =
                box(
                    ctx,
                    if (selected) BLUE else DrawerPalette.color(ctx, DrawerPalette.STAGE),
                    12f,
                    if (selected) BLUE else line,
                )
        }
    }

    private fun zoneSeek(
        ctx: Context,
        host: View,
        init: Int,
        onPreview: (Int) -> Unit,
        onCommit: (Int) -> Unit,
    ): SeekBar =
        seek(
            ctx,
            100,
            init,
            onStart = { p ->
                overlay.show(p, true)
                setEdgeExclusion(host, true)
            },
            onStop = { p ->
                overlay.show(p, false)
                setEdgeExclusion(host, false)
                onCommit(p)
            },
            onChange = onPreview,
        )

    private fun setEdgeExclusion(
        host: View,
        active: Boolean,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            host.systemGestureExclusionRects =
                if (active && host.width > 0) listOf(Rect(0, 0, host.width, host.height)) else emptyList()
        }
    }

    private fun fmtZone(percent: Int) = if (percent <= 0) getString(R.string.tz_off) else "$percent%"

    private fun fmtFloat(value: Float) = String.format(Locale.US, "%.2f", value)

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun lp(
        w: Int,
        h: Int,
        top: Int = 0,
        bottom: Int = 0,
    ) = LinearLayout.LayoutParams(w, h).apply {
        topMargin = dp(top)
        bottomMargin = dp(bottom)
    }

    private fun card(ctx: Context) =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background =
                box(
                    ctx,
                    DrawerPalette.color(ctx, DrawerPalette.PAPER),
                    16f,
                    DrawerPalette.color(ctx, if (isEink) DrawerPalette.INK else DrawerPalette.LINE),
                )
        }

    private fun row(
        ctx: Context,
        titleRes: Int,
        tail: TextView,
    ) = LinearLayout(ctx).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(tv(ctx, getString(titleRes), 15, DrawerPalette.INK), LinearLayout.LayoutParams(0, -2, 1f))
        addView(tail)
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
        setTextColor(if (color == BLUE) BLUE else DrawerPalette.ink(ctx, color))
    }

    private fun box(
        ctx: Context,
        fill: Int,
        radiusDp: Float,
        stroke: Int,
    ) = GradientDrawable().apply {
        val d = ctx.resources.displayMetrics.density
        setColor(fill)
        cornerRadius = radiusDp * d
        setStroke(((if (isEink) 2f else 1f) * d).roundToInt().coerceAtLeast(1), stroke)
    }

    private fun seek(
        ctx: Context,
        max: Int,
        init: Int,
        onStart: ((Int) -> Unit)? = null,
        onStop: ((Int) -> Unit)? = null,
        onChange: (Int) -> Unit,
    ) = SeekBar(ctx).apply {
        this.max = max
        progress = init.coerceIn(0, max)
        progressTintList = ColorStateList.valueOf(BLUE)
        thumbTintList = ColorStateList.valueOf(BLUE)
        setOnSeekBarChangeListener(
            object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(
                    s: SeekBar?,
                    p: Int,
                    fromUser: Boolean,
                ) {
                    if (fromUser) {
                        onChange(p)
                        if (onStart != null) this@TouchZoneSettingsFragment.overlay.show(p, true)
                    }
                }

                override fun onStartTrackingTouch(s: SeekBar?) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onStart?.invoke(s?.progress ?: 0)
                }

                override fun onStopTrackingTouch(s: SeekBar?) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    onStop?.invoke(s?.progress ?: 0)
                }
            },
        )
    }

    private class DividerOverlay(
        ctx: Context,
        private val isEink: Boolean,
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var percent = 0
        private var active = false

        init {
            isClickable = false
            isFocusable = false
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
            if (!isEink && x > 0f) {
                paint.style = Paint.Style.FILL
                paint.color = 0x24006BFF
                canvas.drawRect(0f, 0f, x, height.toFloat(), paint)
            }
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = (if (isEink) 3f else 2.5f) * resources.displayMetrics.density
            paint.color = BLUE
            canvas.drawLine(x, 0f, x, height.toFloat(), paint)
        }
    }

    private class SpringBar(
        ctx: Context,
        private val label: String,
        private val isEink: Boolean,
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val spring = DrawerMotionController.Spring()
        private val rect = RectF()
        private var downX = 0f
        private var running = false
        private var lastNs = 0L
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

        fun stop() {
            running = false
            removeCallbacks(tick)
            spring.position = 0f
            spring.velocity = 0f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val d = resources.displayMetrics.density
            val rad = 12f * d
            val travel = (width - 64f * d).coerceAtLeast(1f)
            rect.set(0f, 0f, width.toFloat(), height.toFloat())
            paint.color = DrawerPalette.color(context, DrawerPalette.STAGE)
            canvas.drawRoundRect(rect, rad, rad, paint)
            val kx = (spring.position * travel).coerceIn(0f, travel)
            rect.set(kx, 0f, kx + 64f * d, height.toFloat())
            paint.color = BLUE
            canvas.drawRoundRect(rect, rad, rad, paint)
            paint.color = DrawerPalette.ink(context, DrawerPalette.MUTED)
            paint.textSize = 13f * d
            paint.textAlign = Paint.Align.CENTER
            canvas.drawText(label, width / 2f, height / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            val travel = (width - 64f * resources.displayMetrics.density).coerceAtLeast(1f)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    running = false
                    removeCallbacks(tick)
                    downX = event.x
                }
                MotionEvent.ACTION_MOVE -> {
                    spring.position = ((event.x - downX) / travel).coerceIn(0f, 1f)
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    spring.target = 0f
                    if (isEink || !DrawerMotionController.animationsEnabled(context)) {
                        spring.position = 0f
                        spring.velocity = 0f
                        invalidate()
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
    }
}
