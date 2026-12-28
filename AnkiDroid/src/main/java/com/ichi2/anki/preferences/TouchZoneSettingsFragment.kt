// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import androidx.fragment.app.Fragment
import com.ichi2.anki.R
import com.ichi2.anki.drawer.TouchZonePage
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt
import android.view.MotionEvent as Me
import android.widget.FrameLayout.LayoutParams as Flp
import android.widget.LinearLayout.LayoutParams as Llp
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.drawer.DrawerMotionController as Dmc
import com.ichi2.anki.drawer.TouchZoneConfig as Cfg

/** CF-PAGE-02: Swipe divider & touch zone settings, 1:1 with Jmail SwipeLineSettingsScreen. */
class TouchZoneSettingsFragment : Fragment() {
    private val st get() = Prefs.touchZoneStorage
    private var selKey: String? = null
    private var drag = false
    private var dragKey: String? = null
    private var dragPct = Cfg.DEFAULT_ZONE_PERCENT.toFloat()
    private var startPct = dragPct
    private var holdP = 0f
    private var busy = false
    private var lastTick = -1
    private var lastHapMs = 0L

    private lateinit var hostView: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var gCard: LinearLayout
    private lateinit var gStrip: HotZoneStrip
    private lateinit var testBar: SpringBar
    private lateinit var overlay: SwipeLineOverlay
    private val pCards = linkedMapOf<TouchZonePage, PageRefs>()

    private class PageRefs(val card: LinearLayout, val badge: TextView, val wrap: FrameLayout, val strip: HotZoneStrip, val reset: TextView)

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val c = requireContext()
        val eink = S.widgetStrokeWidthPx(c) > 0
        hostView = FrameLayout(c).apply { setBackgroundColor(S.clBg(c)) }
        val root = col(c)
        root.addView(
            MyTopAppBarView(c).apply {
                id = R.id.my_top_app_bar
                applyStatusBarInsets = false
                title = getString(R.string.tz_title)
                setNavigationMode(MyTopAppBarTokens.NavMode.BACK)
                setOnNavigationClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
            },
            lp(MP, WC),
        )
        val body =
            col(c).apply {
                setPadding(dp(16), dp(8), dp(16), dp(12))
                setOnClickListener { select(NO_SELECTION) }
            }
        gCard = globalCard(c, eink)
        body.addView(gCard, lp(MP, WC))
        pCards.clear()
        TouchZonePage.entries.forEach { p ->
            val r = pageCard(c, p, eink)
            pCards[p] = r
            body.addView(r.card, lp(MP, WC, CARD_GAP_DP))
        }
        scroll =
            ScrollView(c).apply {
                isVerticalScrollBarEnabled = false
                isFillViewport = true
                setOnClickListener { select(NO_SELECTION) }
                addView(body, Flp(MP, WC))
            }
        root.addView(scroll, Llp(MP, 0, 1f))
        hostView.addView(root, Flp(MP, MP))
        overlay = SwipeLineOverlay(c, eink)
        hostView.addView(overlay, Flp(MP, MP))
        scroll.viewTreeObserver.addOnScrollChangedListener { syncOverlay() }
        body.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> syncOverlay() }
        refresh()
        return hostView
    }

    override fun onPause() {
        busy = false
        if (::testBar.isInitialized) testBar.stop()
        if (::overlay.isInitialized) {
            drag = false
            holdP = 0f
            excl(false)
            overlay.reset()
        }
        super.onPause()
    }

    override fun onDestroyView() {
        busy = false
        if (::testBar.isInitialized) testBar.stop()
        if (::overlay.isInitialized) {
            drag = false
            holdP = 0f
            excl(false)
            overlay.reset()
        }
        pCards.clear()
        super.onDestroyView()
    }

    private fun globalCard(c: Context, eink: Boolean) =
        col(c).apply {
            setOnClickListener { select(null) }
            addView(introRow(c), lp(MP, WC))
            addView(View(c).apply { setBackgroundColor(S.clLn(c)) }, Llp(MP, dp(1)).apply {
                    marginStart = dp(12)
                    marginEnd = dp(12)
                })
            val inner = col(c).apply { setPadding(dp(12), dp(8), dp(12), dp(12)) }
            inner.addView(tv(c, getString(R.string.tz_spring), 14f, S.clTx(c), true))
            testBar = SpringBar(c, getString(R.string.tz_test), eink) { busy = it }.apply { set(st.edgeDamping, st.edgeStiffness) }
            inner.addView(testBar, lp(MP, dp(STRIP_HEIGHT_DP), 6))
            addSlider(inner, c, eink, R.string.tz_sens, st.edgeSensitivity.toFloat(), 0f, 100f, { "${it.roundToInt()}" }, 6) { st.edgeSensitivity = it.roundToInt() }
            inner.addView(tv(c, getString(R.string.tz_sens_desc), 12f, S.clTx2(c), false), descLp())
            inner.addView(tv(c, getString(R.string.tz_entry), 15f, S.clTx(c), true), lp(MP, WC, 12))
            gStrip = HotZoneStrip(c, { if (drag && dragKey == null) dragPct else st.edgePercent.toFloat() }, { !busy }, { beginDrag(null, it) }, ::moveDrag, ::endDrag, ::onHold)
            inner.addView(gStrip, lp(MP, dp(STRIP_HEIGHT_DP), 4))
            inner.addView(tv(c, getString(R.string.tz_zone_desc), 12f, S.clTx2(c), false), lp(MP, WC, DESC_GAP_DP))
            addSlider(inner, c, eink, R.string.tz_zeta, st.edgeDamping, 0.2f, 1.2f, ::formatZeta, 12) { v ->
                val z = Cfg.clampDamping(v)
                st.edgeDamping = z
                testBar.set(z, st.edgeStiffness)
            }
            addSlider(inner, c, eink, R.string.tz_omega, st.edgeStiffness, 3f, 14f, ::formatOmega, 0) { v ->
                val w = Cfg.clampStiffness(v)
                st.edgeStiffness = w
                testBar.set(st.edgeDamping, w)
            }
            inner.addView(tv(c, getString(R.string.tz_spring_desc), 12f, S.clTx2(c), false), descLp())
            addView(inner, lp(MP, WC))
        }

    private fun introRow(c: Context) =
        LinearLayout(c).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            addView(
                FrameLayout(c).apply {
                    background = oval(S.clCard2(c))
                    addView(
                        ImageView(c).apply {
                            setImageResource(R.drawable.ic_settings_black)
                            setColorFilter(S.clTx2(c))
                            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        },
                        Flp(dp(22), dp(22), Gravity.CENTER),
                    )
                },
                Llp(dp(40), dp(40)),
            )
            addView(
                col(c).apply {
                    addView(tv(c, getString(R.string.tz_global), 14f, S.clTx(c), true))
                    addView(tv(c, getString(R.string.tz_global_desc), 12f, S.clTx2(c), false).apply {
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, lp(MP, WC, 2))
                },
                Llp(0, WC, 1f).apply { marginStart = dp(12) },
            )
        }

    private fun pageCard(c: Context, page: TouchZonePage, eink: Boolean): PageRefs {
        val card = col(c).apply { setOnClickListener { select(page.key) } }
        val box = FrameLayout(c)
        val title = getString(page.labelResId)
        val row =
            LinearLayout(c).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                addView(tv(c, title.take(1), 15f, S.clTx2(c), true).apply {
                        gravity = Gravity.CENTER
                        background = oval(S.clCard2(c))
                    }, Llp(dp(40), dp(40)))
                addView(
                    col(c).apply {
                        addView(tv(c, title, 14f, S.clTx(c), true))
                        addView(tv(c, getString(descRes(page)), 12f, S.clTx2(c), false).apply {
                            maxLines = 2
                            ellipsize = TextUtils.TruncateAt.END
                        }, lp(MP, WC, 2))
                    },
                    Llp(0, WC, 1f).apply { marginStart = dp(12) },
                )
            }
        box.addView(row, Flp(MP, WC))
        val badge = tv(c, "", 12f, ACCENT_BLUE, true).apply { setPadding(dp(4), dp(12), dp(12), dp(4)) }
        box.addView(badge, Flp(WC, WC, Gravity.TOP or Gravity.END))
        val strip = HotZoneStrip(c, { if (drag && dragKey == page.key) dragPct else effPct(page.key).toFloat() }, { !busy }, { beginDrag(page.key, it) }, ::moveDrag, ::endDrag, ::onHold)
        val wrap =
            FrameLayout(c).apply {
                background = cardBg(c, false, eink)
                clip10(this, c)
                addView(strip, Flp(MP, dp(STRIP_HEIGHT_DP)))
            }
        box.addView(wrap, Flp(MP, WC, Gravity.CENTER).apply {
                marginStart = dp(12)
                marginEnd = dp(12)
            })
        card.addView(box, lp(MP, WC))
        val reset =
            tv(c, getString(R.string.tz_reset), 13f, ACCENT_BLUE, true).apply {
                setPadding(dp(12), dp(4), dp(12), dp(8))
                isFocusable = true
                setOnClickListener {
                    st.clearPageRatio(page)
                    refresh()
                }
            }
        card.addView(reset, Llp(WC, WC).apply { gravity = Gravity.END })
        return PageRefs(card, badge, wrap, strip, reset)
    }

    private fun addSlider(parent: LinearLayout, c: Context, eink: Boolean, titleRes: Int, init: Float, min: Float, max: Float, fmt: (Float) -> String, top: Int, onSave: (Float) -> Unit) {
        parent.addView(tv(c, getString(titleRes), 14f, S.clTx(c), true), lp(MP, WC, top))
        parent.addView(GlobalSlider(c, min, max, init, eink, fmt, { busy = it }, onSave), lp(MP, dp(STRIP_HEIGHT_DP)))
    }

    private fun select(k: String?) {
        if (selKey != k) {
            selKey = k
            refresh()
        }
    }

    private fun refresh() {
        val c = requireContext()
        val eink = S.widgetStrokeWidthPx(c) > 0
        styleCard(c, gCard, selKey == null, eink)
        gStrip.invalidate()
        pCards.forEach { (p, r) ->
            val sel = selKey == p.key
            val own = st.pageRatio(p)
            styleCard(c, r.card, sel, eink)
            r.badge.text = if (own != null) "$own%" else ""
            r.badge.visibility = if (own != null && !sel) View.VISIBLE else View.GONE
            r.wrap.visibility = if (sel) View.VISIBLE else View.GONE
            r.reset.visibility = if (own != null) View.VISIBLE else View.GONE
            r.strip.invalidate()
        }
        hostView.post { syncOverlay() }
    }

    private fun styleCard(c: Context, v: View, sel: Boolean, eink: Boolean) {
        v.background = cardBg(c, !sel, eink)
        v.elevation = if (sel && !eink) CARD_SELECTED_ELEVATION_DP * c.resources.displayMetrics.density else 0f
    }

    private fun effPct(k: String?) = TouchZonePage.entries.firstOrNull { it.key == k }?.let(st::effectivePercent) ?: st.edgePercent

    private fun stripFor(k: String?) = if (k == null) gStrip else TouchZonePage.entries.firstOrNull { it.key == k }?.let { pCards[it]?.strip }

    private fun beginDrag(k: String?, winX: Float) {
        if (k == null && selKey != null) {
            selKey = null
            refresh()
        }
        dragKey = k
        hostView.hap(H_LONG)
        lastTick = -1
        startPct = effPct(k).toFloat()
        val s = stripFor(k) ?: return
        if (s.width <= 0) return
        val loc = IntArray(2)
        s.getLocationInWindow(loc)
        dragPct = ((winX - loc[0]) / s.width * 100f).coerceIn(0f, 100f)
        drag = true
        excl(true)
        s.invalidate()
        syncOverlay()
    }

    private fun moveDrag(winX: Float) {
        val s = stripFor(dragKey) ?: return
        if (s.width <= 0) return
        val loc = IntArray(2)
        s.getLocationInWindow(loc)
        dragPct = ((winX - loc[0]) / s.width * 100f).coerceIn(0f, 100f)
        val iv = dragPct.roundToInt()
        if (iv != lastTick) {
            lastTick = iv
            val now = nowMs()
            if (now - lastHapMs >= STEP_HAPTIC_MS) {
                lastHapMs = now
                hostView.hap(H_TICK)
            }
        }
        s.invalidate()
        syncOverlay()
    }

    private fun onHold(p: Float) {
        holdP = p
        syncOverlay()
    }

    private fun endDrag() {
        holdP = 0f
        hostView.hap(H_TICK)
        if (drag) {
            val v = dragPct.roundToInt()
            val page = TouchZonePage.entries.firstOrNull { it.key == dragKey }
            if (page == null) st.edgePercent = v else if (st.pageRatio(page) != null || v != startPct.roundToInt()) st.setPageRatio(page, v)
            drag = false
            excl(false)
            refresh()
        } else {
            syncOverlay()
        }
    }

    private fun syncOverlay() {
        if (!::overlay.isInitialized || !::scroll.isInitialized) return
        val active = selKey?.takeIf { it != NO_SELECTION }
        val s = if (drag) stripFor(dragKey) else if (selKey == NO_SELECTION) null else stripFor(active)
        overlay.update(s, scroll, if (drag) dragPct else effPct(active).toFloat(), startPct, drag, holdP)
    }

    private fun excl(on: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && ::hostView.isInitialized) {
            hostView.systemGestureExclusionRects = if (on && hostView.width > 0) listOf(Rect(0, 0, hostView.width, hostView.height)) else emptyList()
        }
    }

    private fun descRes(p: TouchZonePage) =
        when (p) {
            TouchZonePage.DECK_PICKER -> R.string.tz_sample_decks
            TouchZonePage.REVIEWER -> R.string.tz_sample_rev
            TouchZonePage.CARD_BROWSER -> R.string.tz_sample_brow
        }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    private fun col(c: Context) = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

    private fun lp(w: Int, h: Int, top: Int = 0) = Llp(w, h).apply { topMargin = dp(top) }

    private fun descLp() = lp(MP, WC).apply { topMargin = -dp(16 - DESC_GAP_DP) }

    private fun tv(c: Context, t: String, sp: Float, col: Int, semi: Boolean) =
        TextView(c).apply {
            text = t
            textSize = sp
            includeFontPadding = false
            if (semi) typeface = S.semiboldTypeface()
            setTextColor(col)
        }

    private fun oval(fill: Int) =
        GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(fill)
        }

    private fun cardBg(c: Context, bordered: Boolean, eink: Boolean) =
        GradientDrawable().apply {
            setColor(S.clCard(c))
            cornerRadius = CARD_RADIUS_DP * c.resources.displayMetrics.density
            val sw = if (eink) S.widgetStrokeWidthPx(c) else if (bordered) c.resources.displayMetrics.density.roundToInt().coerceAtLeast(1) else 0
            if (sw > 0) setStroke(sw, if (eink) S.widgetStrokeColor(c) else S.clLn(c))
        }

    private class Jelly(private val host: View, private val eink: Boolean) {
        private val sp =
            Dmc.Spring().apply {
                zeta = 0.42f
                omega = sqrt(380f)
                position = 1f
                target = 1f
            }
        private var run = false
        private var tNs = 0L
        private val tick =
            object : Runnable {
                override fun run() {
                    if (!run) return
                    val now = System.nanoTime()
                    run = sp.step((now - tNs) / 1e9f)
                    tNs = now
                    host.invalidate()
                    if (run) host.postOnAnimation(this)
                }
            }
        val value get() = sp.position

        fun to(v: Float) {
            sp.target = v
            if (eink || !Dmc.animationsEnabled(host.context)) {
                reset(v)
            } else if (!run) {
                run = true
                tNs = System.nanoTime()
                host.postOnAnimation(tick)
            }
        }

        fun reset(v: Float =
            1f) {
                run = false
                host.removeCallbacks(tick)
                sp.position = v
                sp.target = v
                sp.velocity = 0f
                host.invalidate()
            }
    }

    private class OriginHold(
        private val view: View,
        private val canStart: () -> Boolean,
        private val onHold: (Float) -> Unit,
        private val onArm: (Float) -> Unit,
        private val onMove: (Float) -> Unit,
        private val onEnd: (Boolean) -> Unit,
    ) {
        private val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        private val lpMs = ViewConfiguration.getLongPressTimeout().toLong()
        private var ptr = -1
        private var x0 = 0f
        private var y0 = 0f
        private var armed = false
        private var downMs = 0L
        private val tick =
            object : Runnable {
                override fun run() {
                    if (ptr < 0 || armed) return
                    val e = nowMs() - downMs
                    onHold((e.toFloat() / lpMs).coerceIn(0f, 1f))
                    if (e >= lpMs) {
                        armed = true
                        view.lock(true)
                        onArm(x0)
                    } else {
                        view.postOnAnimation(this)
                    }
                }
            }

        fun onTouch(e: Me): Boolean {
            if (!canStart() && !armed) return false
            when (e.actionMasked) {
                Me.ACTION_DOWN -> {
                    view.removeCallbacks(tick)
                    ptr = e.getPointerId(0)
                    x0 = e.x
                    y0 = e.y
                    armed = false
                    downMs = nowMs()
                    view.postOnAnimation(tick)
                }
                Me.ACTION_MOVE -> {
                    val i = e.findPointerIndex(ptr)
                    if (i < 0) return false
                    if (!armed) {
                        if (hypot(e.getX(i) - x0, e.getY(i) - y0) > slop) {
                            cancel()
                            return false
                        }
                        return true
                    }
                    onMove(e.getX(i))
                }
                Me.ACTION_UP, Me.ACTION_CANCEL -> {
                    view.removeCallbacks(tick)
                    val was = armed
                    armed = false
                    if (was) view.lock(false)
                    onEnd(was)
                    ptr = -1
                }
            }
            return true
        }

        fun cancel() {
            view.removeCallbacks(tick)
            ptr = -1
            armed = false
            onHold(0f)
        }
    }

    private class HotZoneStrip(
        c: Context,
        private val pct: () -> Float,
        enabled: () -> Boolean,
        onPress: (Float) -> Unit,
        onDrag: (Float) -> Unit,
        onRelease: () -> Unit,
        onHold: (Float) -> Unit,
    ) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val loc = IntArray(2)
        private val hold =
            OriginHold(
                this,
                enabled,
                onHold,
                {
                    getLocationInWindow(loc)
                    onPress(loc[0] + it)
                },
                {
                    getLocationInWindow(loc)
                    onDrag(loc[0] + it)
                },
                { if (it) onRelease() else onHold(0f) },
            )

        init {
            clip10(this, c)
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            p.style = Paint.Style.FILL
            p.color = ColorUtils.setAlphaComponent(S.clCard2(context), 140)
            canvas.drawRect(0f, 0f, w, h, p)
            val x = w * pct().coerceIn(0f, 100f) / 100f
            p.color = ACCENT_BLUE
            canvas.drawRect(0f, 0f, x, h, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d
            canvas.drawLine(x, 0f, x, h, p)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: Me) = hold.onTouch(e)

        override fun onDetachedFromWindow() {
            hold.cancel()
            super.onDetachedFromWindow()
        }
    }

    private class GlobalSlider(
        c: Context,
        private val min: Float,
        private val max: Float,
        init: Float,
        eink: Boolean,
        private val fmt: (Float) -> String,
        private val onBusy: (Boolean) -> Unit,
        onSave: (Float) -> Unit,
    ) : View(c) {
        private val p =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                strokeCap = Paint.Cap.ROUND
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
        private val jelly = Jelly(this, eink)
        private var draft = init.coerceIn(min, max)
        private var lastTxt = ""
        private var lastHapMs = 0L
        private val hold =
            OriginHold(
                this,
                { true },
                { jelly.to(1f + 0.15f * it) },
                {
                    hap(H_LONG)
                    onBusy(true)
                    setDraft(valAt(it))
                    jelly.to(1.25f)
                },
                { setDraft(valAt(it)) },
                { armed ->
                    if (armed) {
                        hap(H_TICK)
                        onSave(draft)
                        onBusy(false)
                    }
                    jelly.to(1f)
                },
            )

        private fun valAt(x: Float) = min + ((x - 15f * d) / (width - 30f * d).coerceAtLeast(1f)).coerceIn(0f, 1f) * (max - min)

        private fun setDraft(v: Float) {
            draft = v.coerceIn(min, max)
            val t = fmt(draft)
            if (t != lastTxt) {
                lastTxt = t
                val now = nowMs()
                if (now - lastHapMs >= STEP_HAPTIC_MS) {
                    lastHapMs = now
                    hap(H_TICK)
                }
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val cy = height / 2f
            val pk = S.pack
            val trH = pk.slTrack * d
            val frac = ((draft - min) / (max - min)).coerceIn(0f, 1f)
            val cx = 15f * d + (w - 30f * d).coerceAtLeast(1f) * frac
            p.style = Paint.Style.STROKE
            p.strokeWidth = trH
            p.color = S.clCard2(context)
            canvas.drawLine(trH / 2f, cy, w - trH / 2f, cy, p)
            if (frac > 0f) {
                p.color = ACCENT_BLUE
                canvas.drawLine(trH / 2f, cy, cx, cy, p)
            }
            p.style = Paint.Style.FILL
            val r = (pk.slThumb / 2f) * d * jelly.value
            p.color = Color.WHITE
            canvas.drawCircle(cx, cy, r, p)
            p.color = ACCENT_BLUE
            canvas.drawCircle(cx, cy, r - pk.bd2 * d, p)
            val t = fmt(draft)
            p.color = Color.WHITE
            p.textSize = (if (t.length <= 2) 11f else if (t.length == 3) 10f else 8.5f) * d
            canvas.drawText(t, cx, cy - (p.ascent() + p.descent()) / 2f, p)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: Me) = hold.onTouch(e)

        override fun onDetachedFromWindow() {
            hold.cancel(); jelly.reset(); onBusy(false); super.onDetachedFromWindow()
        }
    }

    private class SwipeLineOverlay(c: Context, private val eink: Boolean) : View(c) {
        private val p =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.DEFAULT_BOLD
                textAlign = Paint.Align.CENTER
            }
        private val gp = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val gc = IntArray(3)
        private val gs = floatArrayOf(0f, 0f, 1f)
        private val loc = IntArray(2)
        private val oLoc = IntArray(2)
        private val jelly = Jelly(this, eink)
        private var gEdge = -1f
        private var gC16 = 0
        private var hasS = false
        private var sL = 0f
        private var sR = 0f
        private var sW = 0f
        private var bCy = 0f
        private var topY = 0f
        private var shown = Cfg.DEFAULT_ZONE_PERCENT.toFloat()
        private var start = shown
        private var drag = false
        private var hold = 0f
        private var fade = 0f
        private var fadeMs = 0L
        private var lx = 0f
        private var bulge = 0f
        private var edge = 0f
        private val fadeTick =
            object : Runnable {
                override fun run() {
                    if (drag) return
                    fade = (1f - (nowMs() - fadeMs) / GLOW_FADE_MS.toFloat()).coerceIn(0f, 1f)
                    syncGlow()
                    invalidate()
                    if (fade > 0f) postOnAnimation(this)
                }
            }

        init {
            isClickable = false
            isFocusable = false
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun reset() {
            removeCallbacks(fadeTick)
            drag = false
            fade = 0f
            hold = 0f
            jelly.reset()
        }

        fun update(strip: View?, sc: View, sh: Float, st: Float, dr: Boolean, hd: Float) {
            shown = sh
            start = st
            hold = hd
            getLocationInWindow(oLoc)
            sc.getLocationInWindow(loc)
            topY = (loc[1] - oLoc[1]).toFloat().coerceAtLeast(0f)
            hasS = strip != null && strip.isShown && strip.width > 0 && strip.height > 0
            if (hasS && strip != null) {
                strip.getLocationInWindow(loc)
                sL = (loc[0] - oLoc[0]).toFloat()
                sW = strip.width.toFloat()
                sR = sL + sW
                bCy = (loc[1] - oLoc[1]) + strip.height / 2f
            }
            if (dr) {
                removeCallbacks(fadeTick)
                drag = true
                fade = 1f
                jelly.to(1.2f)
            } else if (drag) {
                drag = false
                jelly.to(1f)
                if (eink || !Dmc.animationsEnabled(context)) {
                    fade = 0f
                } else {
                    fadeMs = nowMs()
                    postOnAnimation(fadeTick)
                }
            }
            syncGlow()
            invalidate()
        }

        private fun syncGlow() {
            val ga = if (drag) 1f else fade
            lx = if (hasS) sL + sW * shown / 100f else width * shown / 100f
            if (ga <= 0f || width <= 0) {
                edge = 0f
                return
            }
            val pull = 24f * d + abs(shown - start) / 100f * width
            val cap = 56f * d
            bulge = cap * (1f - 1f / (0.55f * pull / cap + 1f)) * ga
            edge = lx + bulge
            if (edge <= 0f) return
            val c16 = ((0.16f * ga * 255f + 0.5f).toInt().coerceIn(0, 255) shl 24) or GLOW_RGB
            if (gp.shader == null || gEdge != edge || gC16 != c16) {
                gc[0] = c16
                gc[1] = c16
                gc[2] = GLOW_RGB
                gs[1] = 0.85f * lx / edge
                gp.shader = LinearGradient(0f, 0f, edge, 0f, gc, gs, Shader.TileMode.CLAMP)
                gEdge = edge
                gC16 = c16
            }
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            syncGlow()
        }

        override fun onDraw(canvas: Canvas) {
            val h = height.toFloat()
            if (width <= 0 || h <= 0f) return
            val ga = if (drag) 1f else fade
            if (ga > 0f) {
                if (!eink && edge > 0f && gp.shader != null) {
                    path.reset()
                    path.moveTo(0f, 0f)
                    path.lineTo(lx, 0f)
                    if (bulge > 0f) path.cubicTo(edge, h * 0.3f, edge, h * 0.7f, lx, h) else path.lineTo(lx, h)
                    path.lineTo(0f, h)
                    path.close()
                    canvas.drawPath(path, gp)
                }
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2f * d
                p.color = ColorUtils.setAlphaComponent(ACCENT_BLUE, (ga * 255f).roundToInt().coerceIn(0, 255))
                canvas.drawLine(lx, 0f, lx, h, p)
            }
            if (hasS) {
                canvas.withClip(sL, topY, sR, h) {
                val r = 13f * d * jelly.value * (if (drag) 1f else 1f + 0.3f * hold)
                p.style = Paint.Style.FILL
                p.color = Color.WHITE
                canvas.drawCircle(lx, bCy, r, p)
                p.color = ACCENT_BLUE
                canvas.drawCircle(lx, bCy, r - 2f * d, p)
                p.color = Color.WHITE
                p.textSize = 11f * d
                canvas.drawText("${shown.roundToInt()}", lx, bCy - (p.ascent() + p.descent()) / 2f, p)
                }
            }
        }
    }

    private class SpringBar(c: Context, private val label: String, private val eink: Boolean, private val onBusy: (Boolean) -> Unit) : View(c) {
        private val p =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = S.semiboldTypeface()
                textAlign = Paint.Align.CENTER
            }
        private val sp = Dmc.Spring()
        private val rect = RectF()
        private var grab = 0f
        private var run = false
        private var tNs = 0L
        private var vt: VelocityTracker? = null
        private val tick =
            object : Runnable {
                override fun run() {
                    if (!run) return
                    val now = System.nanoTime()
                    run = sp.step((now - tNs) / 1e9f)
                    tNs = now
                    invalidate()
                    if (run) postOnAnimation(this)
                }
            }

        fun set(z: Float, w: Float) {
            sp.zeta = z
            sp.omega = w
        }

        private fun dropVt() {
            vt?.recycle()
            vt = null
        }

        fun stop() {
            run = false; removeCallbacks(tick); dropVt(); sp.position = 0f; sp.velocity = 0f; invalidate()
        }
        override fun onDetachedFromWindow() { stop(); onBusy(false); super.onDetachedFromWindow() }

        private fun hw() = (width * 0.38f).coerceAtLeast(64f * d)

        private fun tr() = (width * 0.6f).coerceAtMost(width - hw()).coerceAtLeast(1f)

        override fun onDraw(canvas: Canvas) {
            val py = 4f * d
            val rad = CARD_RADIUS_DP * d
            val w = hw()
            val kx = (sp.position * tr()).coerceIn(0f, tr())
            rect.set(0f, py, width.toFloat(), height - py)
            p.color = S.clCard2(context)
            canvas.drawRoundRect(rect, rad, rad, p)
            rect.set(kx, py, kx + w, height - py)
            p.color = ACCENT_BLUE
            canvas.drawRoundRect(rect, rad, rad, p)
            p.color = Color.WHITE
            p.textSize = 11f * d
            canvas.drawText(label, kx + w / 2f, height / 2f - (p.ascent() + p.descent()) / 2f, p)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: Me): Boolean {
            val t = tr()
            when (e.actionMasked) {
                Me.ACTION_DOWN -> {
                    lock(true)
                    onBusy(true)
                    run = false
                    removeCallbacks(tick)
                    dropVt()
                    vt = VelocityTracker.obtain().apply { addMovement(e) }
                    grab = e.x - sp.position * t
                }
                Me.ACTION_MOVE -> {
                    vt?.addMovement(e)
                    sp.position = ((e.x - grab) / t).coerceIn(0f, 1f)
                    invalidate()
                }
                Me.ACTION_UP, Me.ACTION_CANCEL -> {
                    lock(false)
                    onBusy(false)
                    vt?.addMovement(e)
                    vt?.computeCurrentVelocity(1000, Cfg.MAX_RELEASE_VELOCITY_PX * 3f)
                    sp.velocity = (vt?.xVelocity ?: 0f) / t
                    dropVt()
                    sp.target = 0f
                    if (eink || !Dmc.animationsEnabled(context)) {
                        stop()
                    } else {
                        run = true
                        tNs = System.nanoTime()
                        postOnAnimation(tick)
                    }
                }
            }
            return true
        }
    }

    companion object {
        const val ACCENT_BLUE = Cfg.ACCENT_BLUE
        const val CARD_RADIUS_DP = 10f
        const val CARD_GAP_DP = 10
        const val CARD_SELECTED_ELEVATION_DP = 6f
        const val STRIP_HEIGHT_DP = 48
        const val DESC_GAP_DP = 4
        const val GLOW_FADE_MS = 300L
        const val STEP_HAPTIC_MS = 45L
        const val NO_SELECTION = "__none__"
        private const val GLOW_RGB = 0x0000BEFF
        private const val MP = ViewGroup.LayoutParams.MATCH_PARENT
        private const val WC = ViewGroup.LayoutParams.WRAP_CONTENT
        private const val H_LONG = HapticFeedbackConstants.LONG_PRESS
        private const val H_TICK = HapticFeedbackConstants.CLOCK_TICK

        private fun nowMs() = SystemClock.uptimeMillis()

        private fun View.hap(k: Int) = performHapticFeedback(k)

        private fun View.lock(on: Boolean) = parent?.requestDisallowInterceptTouchEvent(on)

        private val View.d get() = resources.displayMetrics.density

        fun formatZeta(v: Float): String = "${(v * 100f).roundToInt() / 100.0}"

        fun formatOmega(v: Float): String = "${(v * 10f).roundToInt() / 10.0}"

        private fun clip10(v: View, c: Context) {
            val r = CARD_RADIUS_DP * c.resources.displayMetrics.density
            v.clipToOutline = true
            v.outlineProvider =
                object : ViewOutlineProvider() {
                    override fun getOutline(view: View, out: Outline) = out.setRoundRect(0, 0, view.width, view.height, r)
                }
        }
    }
}
