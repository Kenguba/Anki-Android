// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.RangeInfo
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.ichi2.anki.drawer.TouchZoneConfig as Tz
import androidx.core.graphics.withTranslation
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isEmpty
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.NavigationDrawerActivity
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.drawer.DrawerMotionController
import com.ichi2.anki.drawer.DrawerPalette
import com.ichi2.anki.drawer.DrawerPreviewView
import com.ichi2.anki.drawer.DrawerWaterfallPreview
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DrawerMode
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR
import com.ichi2.anki.common.android.R as CommonR

/**
 * Drawer opening-style settings, using the same motion rules as the real drawer.
 *
 * Native-View 1:1 port of jpdict's DrawerStyleSettingsActivity (this replaces
 * the previous Compose implementation, which only approximated jpdict's page).
 * Necessary adaptations: the host is a settings Fragment instead of a
 * standalone Activity (title bar built here, back handled by the host), state
 * lives in [Prefs] instead of jpdict's private SharedPreferences file, all
 * copy comes from string resources (jpdict hardcodes Chinese in its enum),
 * and dark colors resolve through [DrawerPalette] to AnkiDroid's theme.
 */
class DrawerSettingsFragment : Fragment() {
    private lateinit var preview: DrawerPreviewView
    private lateinit var waterfall: DrawerWaterfallPreview
    private lateinit var slider: RatioSlider
    private var selected: DrawerMode = DrawerMode.FULL_PAGE
    private val cards = arrayOfNulls<LinearLayout>(3)
    private val checks = arrayOfNulls<TextView>(3)
    private val tagRows = arrayOfNulls<LinearLayout>(3)
    private val thumbnails = arrayOfNulls<DrawerPreviewView>(3)

    override fun onDestroyView() {
        if (::slider.isInitialized) slider.cancel()
        if (::preview.isInitialized) {
            preview.pause()
            preview.setProgressListener(null)
            preview.setWaterfallPreview(null)
        }
        if (::waterfall.isInitialized) waterfall.release()
        cards.fill(null)
        checks.fill(null)
        tagRows.fill(null)
        thumbnails.fill(null)
        super.onDestroyView()
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        val context = requireContext()
        selected = Prefs.drawerMode
        val config = resources.configuration
        val sw = config.screenWidthDp
        val sh = config.screenHeightDp
        val narrow = sw <= 365
        val root = column()
        root.setBackgroundColor(S.clBg(context))
        val topBar =
            MyTopAppBarView(context).apply {
                id = R.id.my_top_app_bar
                title = getString(CommonR.string.drawer_settings_title)
                setNavigationMode(MyTopAppBarTokens.NavMode.BACK)
                setOnNavigationClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
            }
        root.addView(topBar, LinearLayout.LayoutParams(-1, -2))
        val scroll = ScrollView(context)
        scroll.isVerticalScrollBarEnabled = false
        scroll.isFillViewport = true
        val content = column()
        content.setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(S.PD_16))
        val eink = isEink(context)
        val stage = FrameLayout(context)
        stage.background = DrawerPalette.shape(context, DrawerPalette.STAGE, S.RD_24.toFloat(), DrawerPalette.LINE).apply {
            if (eink) setStroke(S.widgetStrokeWidthPx(context), S.widgetStrokeColor(context))
        }
        stage.clipToOutline = true
        preview = DrawerPreviewView(context, true)
        waterfall = DrawerWaterfallPreview(context, preview)
        preview.setWaterfallPreview(waterfall)
        stage.addView(preview, FrameLayout.LayoutParams(-1, -1))
        slider = RatioSlider(context)
        stage.addView(slider, FrameLayout.LayoutParams(-1, dp(48), Gravity.BOTTOM))
        preview.setProgressListener { slider.invalidate() }
        content.addView(
            stage,
            LinearLayout.LayoutParams(
                -1,
                dp(
                    if (sh <= 740) {
                        242
                    } else if (narrow) {
                        250
                    } else {
                        258
                    },
                ),
            ),
        )
        val hint = text("↔ " + getString(CommonR.string.drawer_live_preview_hint), 12, DrawerPalette.MUTED, false)
        val hintText = SpannableString(hint.text)
        hintText.setSpan(RelativeSizeSpan(19f / 12), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        hintText.setSpan(ForegroundColorSpan(0xfff9b748.toInt()), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        hint.text = hintText
        hint.gravity = Gravity.CENTER
        content.addView(hint, margins(-1, -2, 0, 10, 0, 18))
        val choicesHeading = LinearLayout(context)
        choicesHeading.gravity = Gravity.CENTER_VERTICAL
        choicesHeading.addView(
            text(getString(CommonR.string.drawer_choose_style_title), 14, DrawerPalette.INK, true),
            LinearLayout.LayoutParams(0, -2, 1f),
        )
        choicesHeading.addView(text(getString(CommonR.string.drawer_tap_card_hint), 12, DrawerPalette.MUTED, false))
        content.addView(choicesHeading, margins(-1, -2, 0, 0, 0, 12))
        val choices = LinearLayout(context)
        val stacked = sw / config.fontScale < 330
        choices.orientation = if (stacked) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        for (mode in DrawerMode.entries) {
            val card = makeCard(context, mode)
            val params =
                if (stacked) {
                    margins(-1, -2, 0, 0, 0, 10)
                } else {
                    LinearLayout.LayoutParams(0, -1, 1f)
                }
            if (!stacked && mode.ordinal > 0) params.leftMargin = dp(8)
            choices.addView(card, params)
        }
        content.addView(choices, LinearLayout.LayoutParams(-1, -2))
        content.addView(text("参数设置", 13, accent(context), true).apply { gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)); setOnClickListener { showCfg(selected) } })
        scroll.addView(content, FrameLayout.LayoutParams(-1, -2))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val experience = text(getString(CommonR.string.drawer_experience_title), 15, DrawerPalette.ACCENT_INK, true)
        experience.setTextColor(onAccent(context))
        experience.gravity = Gravity.CENTER
        experience.background =
            RippleDrawable(ColorStateList.valueOf(0x26000000), GradientPanel(context, true, true), DrawerPalette.shape(context, -1, CTA_RADIUS_DP.toFloat(), -1))
        experience.clipToOutline = true
        experience.setCompoundDrawablesWithIntrinsicBounds(ActionGlyph(context), null, null, null)
        experience.compoundDrawablePadding = dp(12)
        experience.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val padding =
                max(
                    dp(16),
                    ((v.width - experience.paint.measureText(experience.text.toString()) - dp(48)) / 2).roundToInt(),
                )
            if (experience.paddingLeft != padding) experience.setPadding(padding, 0, padding, 0)
        }
        experience.elevation = if (eink) 0f else dp(6).toFloat()
        if (!eink && Build.VERSION.SDK_INT >= 28) {
            experience.outlineAmbientShadowColor = ACCENT_BLUE
            experience.outlineSpotShadowColor = ACCENT_BLUE
        }
        experience.setOnClickListener {
            slider.cancel()
            val intent =
                Intent(requireContext(), DeckPicker::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(NavigationDrawerActivity.EXTRA_EXPERIENCE_DRAWER, true)
            startActivity(intent)
        }
        root.addView(experience, margins(-1, dp(CTA_HEIGHT_DP), 12, 10, 12, 10))
        val saved = text(AUTOSAVE_PREFIX + getString(CommonR.string.drawer_autosave_note), 11, DrawerPalette.MUTED, false)
        val note = SpannableString(saved.text)
        note.setSpan(ForegroundColorSpan(0xff22c3a1.toInt()), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        saved.text = note
        saved.gravity = Gravity.CENTER
        root.addView(saved, margins(-1, -2, 12, 0, 12, 12))
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            v.setPadding(0, 0, 0, insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
            insets
        }
        select(selected, false)
        return root
    }

    private fun makeCard(
        context: Context,
        mode: DrawerMode,
    ): LinearLayout {
        val i = mode.ordinal
        val card = column()
        cards[i] = card
        card.setPadding(dp(9), dp(10), dp(9), dp(10))
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener { select(mode, true) }
        card.setOnLongClickListener { showCfg(mode); true }
        card.accessibilityDelegate =
            object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfo,
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.RadioButton"
                    info.isCheckable = true
                    val checkedState =
                        if (selected == mode) {
                            AccessibilityNodeInfoCompat.CHECKED_STATE_TRUE
                        } else {
                            AccessibilityNodeInfoCompat.CHECKED_STATE_FALSE
                        }
                    AccessibilityNodeInfoCompat.wrap(info).setChecked(checkedState)
                }
            }
        val miniature = DrawerPreviewView(context, false)
        thumbnails[i] = miniature
        card.addView(miniature, LinearLayout.LayoutParams(-1, dp(if (resources.configuration.screenWidthDp <= 365) 59 else 64)))
        val titleLine = LinearLayout(context)
        titleLine.gravity = Gravity.CENTER_VERTICAL
        titleLine.addView(text(getString(titleRes(mode)), 13, DrawerPalette.INK, true), LinearLayout.LayoutParams(0, -2, 1f))
        val accent = accent(context)
        val check = text("✓", 12, DrawerPalette.BLUE, true).apply { setTextColor(accent) }
        checks[i] = check
        check.gravity = Gravity.CENTER
        check.background = DrawerPalette.shape(context, DrawerPalette.ACCENT_PALE, 100f, 0).apply {
            setStroke(if (isEink(context)) S.widgetStrokeWidthPx(context) else dp(1).coerceAtLeast(1), accent)
        }
        check.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        titleLine.addView(check, LinearLayout.LayoutParams(dp(19), dp(19)))
        card.addView(titleLine, margins(-1, -2, 0, 10, 0, 4))
        val caption = LinearLayout(context)
        caption.addView(text(englishName(mode), 11, DrawerPalette.MUTED, false), LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(caption)
        val description = text(getString(summaryRes(mode)), 12, DrawerPalette.MUTED, false)
        description.minLines = 3
        description.setLineSpacing(dp(2).toFloat(), 1f)
        val descriptionParams = margins(-1, -2, 0, 12, 0, 12)
        descriptionParams.weight = 1f
        card.addView(description, descriptionParams)
        val tags = HorizontalScrollView(context)
        tags.isHorizontalScrollBarEnabled = false
        val row = LinearLayout(context)
        tagRows[i] = row
        for (label in listOf(getString(tagFirstRes(mode)), getString(tagSecondRes(mode)))) {
            val tag = text(label, 9, DrawerPalette.MUTED, false)
            tag.isSingleLine = true
            tag.setPadding(dp(5), dp(3), dp(5), dp(3))
            row.addView(tag, margins(-2, -2, if (row.isEmpty()) 0 else 3, 0, 0, 0))
        }
        tags.addView(row)
        card.addView(tags)
        return card
    }

    private fun select(
        mode: DrawerMode,
        animate: Boolean,
    ) {
        val context = requireContext()
        slider.cancel()
        selected = mode
        if (animate) Prefs.drawerMode = mode
        for (option in DrawerMode.entries) {
            val i = option.ordinal
            val checked = option == selected
            cards[i]?.background =
                RippleDrawable(ColorStateList.valueOf(0x18006bff), GradientPanel(context, checked, false), DrawerPalette.shape(context, -1, CARD_RADIUS_DP.toFloat(), -1))
            cards[i]?.clipToOutline = true
            cards[i]?.isSelected = checked
            checks[i]?.visibility = if (checked) View.VISIBLE else View.INVISIBLE
            val row = tagRows[i]
            if (row != null) {
                for (j in 0 until row.childCount) {
                    val tag = row.getChildAt(j) as TextView
                    val a = accent(context)
                    tag.setTextColor(if (checked) a else DrawerPalette.ink(context, DrawerPalette.MUTED))
                    tag.background =
                        DrawerPalette.shape(
                            context,
                            if (checked) DrawerPalette.ACCENT_PALE else DrawerPalette.STAGE,
                            7f,
                            if (checked) (a and 0xffffff) or 0x80000000.toInt() else DrawerPalette.LINE,
                        )
                }
            }
            cards[i]?.contentDescription =
                getString(titleRes(option)) + "，" + englishName(option) + "，" + getString(summaryRes(option))
            thumbnails[i]?.show(option, Prefs.drawerRatio(option), false)
        }
        preview.show(mode, Prefs.drawerRatio(mode), animate && !isEink(context))
        slider.refresh()
    }

    private fun showCfg(m: DrawerMode) {
        val c = requireContext(); val P = DrawerPalette; val ac = accent(c); var cfg = Prefs.drawerConfig(m); var rt = cfg.ratio
        val col = column().apply { setPadding(dp(20), dp(12), dp(20), dp(16)) }
        val pk = S.pack
        @android.annotation.SuppressLint("ViewConstructor") class Cap(val mn: Int, val mx: Int, v0: Int, val fn: (Int) -> Unit) : View(c) {
            var v = v0.coerceIn(mn, mx); val pt = Paint(1); val tx = Paint(1).apply { textAlign = Paint.Align.CENTER; textSize = dp(10).toFloat(); typeface = Typeface.DEFAULT_BOLD }
            fun set(n: Int) { v = n.coerceIn(mn, mx); invalidate() }
            override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(getDefaultSize(dp(200), w), dp(pk.tp48))
            override fun onDraw(cv: Canvas) {
                val r = dp(pk.slThumb / 2).toFloat(); val cy = height / 2f; val h2 = dp(pk.slTrack / 2).toFloat(); val ri = (width - r).coerceAtLeast(r)
                val cx = r + (ri - r) * (v - mn) / (mx - mn).coerceAtLeast(1)
                pt.color = P.color(c, P.LINE); cv.drawRoundRect(r, cy - h2, ri, cy + h2, h2, h2, pt)
                pt.color = ac; cv.drawRoundRect(r, cy - h2, cx, cy + h2, h2, h2, pt); pt.color = -1; cv.drawCircle(cx, cy, r, pt); pt.color = ac; cv.drawCircle(cx, cy, r - dp(pk.bd2), pt)
                tx.color = P.ink(c, P.ACCENT_INK); val fm = tx.fontMetrics; cv.drawText("$v%", cx, cy - (fm.ascent + fm.descent) / 2, tx)
            }
            override fun onTouchEvent(e: MotionEvent): Boolean {
                if (e.action == 0) parent?.requestDisallowInterceptTouchEvent(true)
                if (e.action in 0..2) {
                    val r = dp(pk.slThumb / 2).toFloat(); val n = (mn + ((e.x - r) / (width - 2 * r).coerceAtLeast(1f)).coerceIn(0f, 1f) * (mx - mn)).roundToInt()
                    if (n != v) { v = n; invalidate(); fn(n) }; return true
                }; return super.onTouchEvent(e)
            }
        }
        fun bar(lb: String, mn: Int, mx: Int, v: Int, fn: (Int) -> Unit) = Cap(mn, mx, v, fn).also { col.addView(text(lb, 13, P.INK, false).apply { setPadding(0, dp(8), 0, dp(2)) }); col.addView(it, LinearLayout.LayoutParams(-1, dp(pk.tp48))) }
        val segs = mutableListOf<Pair<Tz.OverlayCfg, TextView>>()
        fun sync() = segs.forEach { (pr, tv) -> val on = cfg.overlayPreset == pr.overlayPreset; tv.background = P.shape(c, if (on) P.PALE else P.STAGE, 10f, -1); tv.setTextColor(if (on) ac else P.color(c, P.INK)); tv.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT }
        lateinit var sb: Cap; lateinit var mb: Cap; lateinit var rb: Cap
        fun ap(p: Tz.OverlayCfg, r: Int = p.ratio) { cfg = p; rt = r; Prefs.saveDrawerConfig(m, p.overlayScale, p.overlayMask, p.overlayPreset); Prefs.setDrawerRatio(m, r); sb.set((p.overlayScale * 100).roundToInt()); mb.set((p.overlayMask * 100).roundToInt()); rb.set(r); sync(); select(m, false) }
        if (m == DrawerMode.OVERLAY) col.addView(LinearLayout(c).apply { listOf(Tz.SHALLOW to "浅层下沉", Tz.DEEP to "深层下沉").forEachIndexed { i, (pr, lb) -> val tv = text(lb, 13, P.INK, false).apply { gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(9)); setOnClickListener { ap(pr) } }; segs.add(pr to tv); addView(tv, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = dp(8) }) } })
        sb = bar("下沉幅度", 0, 25, (cfg.overlayScale * 100).roundToInt()) { Prefs.saveDrawerConfig(m, it / 100f, cfg.overlayMask); cfg = Prefs.drawerConfig(m); sync() }
        mb = bar("遮罩浓度", 0, 70, (cfg.overlayMask * 100).roundToInt()) { Prefs.saveDrawerConfig(m, cfg.overlayScale, it / 100f); cfg = Prefs.drawerConfig(m); sync() }
        rb = bar("宽度比例", 1, 100, rt) { rt = it; Prefs.setDrawerRatio(m, rt); select(m, false) }; sync()
        col.addView(text("恢复默认", 14, ac, true).apply { gravity = Gravity.CENTER; setPadding(0, dp(11), 0, dp(11)); background = P.shape(c, P.PALE, 999f, -1); setOnClickListener { val d = if (m == DrawerMode.OVERLAY) Tz.preset(cfg.overlayPreset) else Tz.PLAIN; ap(d, if (m == DrawerMode.OVERLAY) d.ratio else DrawerMode.defaultRatio(m)) } }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        AlertDialog.Builder(c).setTitle(getString(titleRes(m)) + "参数设置").setView(col).setCancelable(true).show()
    }

    override fun onPause() {
        if (::slider.isInitialized) slider.cancel()
        if (::preview.isInitialized) preview.pause()
        if (::waterfall.isInitialized) waterfall.pause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::preview.isInitialized) {
            select(Prefs.drawerMode, false)
            waterfall.resume()
        }
    }

    private inner class RatioSlider(
        context: Context,
    ) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var value = 0
        private var original = 0
        private var pointer = -1
        private var startX = 0f
        private var startY = 0f
        private var thumb = false
        private var adjusting = false
        private var dragged = false
        private val wakeAdjust =
            Runnable {
                if (pointer >= 0 && thumb && !adjusting) {
                    adjusting = true
                    dragged = false
                    parent?.requestDisallowInterceptTouchEvent(true)
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    preview.show(selected, value, false)
                    preview.seek(value)
                    waterfall.pause()
                    invalidate()
                }
            }

        init {
            isFocusable = true
            isClickable = true
        }

        fun refresh() {
            value = Prefs.drawerRatio(selected)
            contentDescription = getString(CommonR.string.drawer_slider_description, value)
            invalidate()
        }

        private fun left(): Float = dp(28).toFloat()

        private fun right(): Float = max(left() + 1, width - dp(76).toFloat())

        private fun thumbX(): Float = left() + (right() - left()) * value / 100f

        private fun percent(x: Float): Int = (DrawerMotionController.clamp((x - left()) / (right() - left()), 0f, 1f) * 100).roundToInt()

        override fun onDraw(canvas: Canvas) {
            val y = height / 2f
            val x = thumbX()
            val progress = (preview.progress() * 100).roundToInt()
            paint.color = DrawerPalette.color(context, DrawerPalette.LINE)
            paint.strokeWidth = dp(5).toFloat()
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(left(), y, right(), y, paint)
            val eink = isEink(context)
            val a = accent(context)
            paint.color = a
            canvas.drawLine(left(), y, left() + (right() - left()) * progress / 100f, y, paint)
            paint.color = (a and 0xffffff) or 0x18000000
            canvas.drawCircle(x, y, dp(20).toFloat(), paint)
            if (!eink) paint.setShadowLayer(dp(3).toFloat(), 0f, dp(2).toFloat(), 0x48000000)
            paint.color = if (eink) S.clBg(context) else 0xfff9fcff.toInt()
            canvas.drawCircle(x, y, dp(16).toFloat(), paint)
            paint.clearShadowLayer()
            paint.color = a
            canvas.drawCircle(x, y, dp(14.5f).toFloat(), paint)
            paint.textSize = dp(10).toFloat()
            paint.textAlign = Paint.Align.CENTER
            paint.color = onAccent(context)
            canvas.drawText(value.toString(), x, y - (paint.ascent() + paint.descent()) / 2, paint)
            paint.color = a
            paint.textSize = dp(16).toFloat()
            paint.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText(progress.toString() + "%", width - dp(35).toFloat(), y - (paint.ascent() + paint.descent()) / 2, paint)
        }

        private fun update(
            x: Float,
            width: Boolean,
        ) {
            val next = percent(x)
            if (width) value = next
            preview.show(selected, value, false)
            preview.seek(min(value, next))
            waterfall.pause()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val action = e.actionMasked
            if (action == MotionEvent.ACTION_DOWN) {
                cancel()
                pointer = e.getPointerId(0)
                startX = e.x
                startY = e.y
                dragged = false
                thumb = kotlin.math.abs(startX - thumbX()) <= dp(20)
                preview.pause()
                waterfall.pause()
                original = (preview.progress() * 100).roundToInt()
                if (thumb) postDelayed(wakeAdjust, LONG_PRESS_MS) else update(startX, false)
                return true
            }
            if (pointer < 0) return false
            val index = e.findPointerIndex(pointer)
            if (action == MotionEvent.ACTION_CANCEL || action >= MotionEvent.ACTION_POINTER_DOWN || index < 0) {
                cancel()
                return true
            }
            if (action == MotionEvent.ACTION_MOVE) {
                val x = e.getX(index)
                val y = e.getY(index)
                if (kotlin.math.abs(x - startX) > dp(9) && kotlin.math.abs(x - startX) > kotlin.math.abs(y - startY) * 1.3f) {
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (thumb && !adjusting) {
                    if (e.eventTime - e.downTime >= LONG_PRESS_MS) {
                        removeCallbacks(wakeAdjust)
                        wakeAdjust.run()
                    } else if (hypot(x - startX, y - startY) <= dp(9)) {
                        return true
                    } else {
                        removeCallbacks(wakeAdjust)
                        thumb = false
                    }
                }
                if (!adjusting) {
                    update(x, false)
                } else if (dragged || kotlin.math.abs(x - startX) > dp(4)) {
                    dragged = true
                    update(x, true)
                }
            } else if (action == MotionEvent.ACTION_UP) {
                removeCallbacks(wakeAdjust)
                if (thumb && !adjusting && e.eventTime - e.downTime >= LONG_PRESS_MS) wakeAdjust.run()
                if (adjusting) {
                    if (dragged) update(e.getX(index), true)
                    Prefs.setDrawerRatio(selected, value)
                    thumbnails[selected.ordinal]?.show(selected, value, false)
                    refresh()
                } else if (thumb) {
                    cancel()
                    waterfall.resume()
                    return true
                } else {
                    update(e.getX(index), false)
                }
                pointer = -1
                adjusting = false
                waterfall.resume()
                performClick()
            }
            return true
        }

        fun cancel() {
            removeCallbacks(wakeAdjust)
            adjusting = false
            dragged = false
            if (pointer >= 0) {
                value = Prefs.drawerRatio(selected)
                preview.show(selected, value, false)
                preview.seek(original)
            }
            pointer = -1
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(wakeAdjust)
            super.onDetachedFromWindow()
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }

        private fun saveAccessible(percent: Int) {
            cancel()
            value = percent.coerceIn(0, 100)
            Prefs.setDrawerRatio(selected, value)
            val progress = (preview.progress() * 100).roundToInt()
            preview.show(selected, value, false)
            preview.seek(progress)
            thumbnails[selected.ordinal]?.show(selected, value, false)
            refresh()
        }

        override fun onKeyDown(
            key: Int,
            event: KeyEvent,
        ): Boolean {
            val step =
                if (key == KeyEvent.KEYCODE_DPAD_LEFT || key == KeyEvent.KEYCODE_DPAD_DOWN) {
                    -1
                } else if (key == KeyEvent.KEYCODE_DPAD_RIGHT || key == KeyEvent.KEYCODE_DPAD_UP) {
                    1
                } else if (key == KeyEvent.KEYCODE_PAGE_DOWN) {
                    -10
                } else if (key == KeyEvent.KEYCODE_PAGE_UP) {
                    10
                } else {
                    0
                }
            if (step != 0 || key == KeyEvent.KEYCODE_MOVE_HOME || key == KeyEvent.KEYCODE_MOVE_END) {
                saveAccessible(
                    if (key == KeyEvent.KEYCODE_MOVE_HOME) {
                        0
                    } else if (key == KeyEvent.KEYCODE_MOVE_END) {
                        100
                    } else {
                        value + step
                    },
                )
                return true
            }
            return super.onKeyDown(key, event)
        }

        @Suppress("DEPRECATION")
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.SeekBar"
            info.rangeInfo = RangeInfo.obtain(RangeInfo.RANGE_TYPE_INT, 0f, 100f, value.toFloat())
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS)
        }

        override fun performAccessibilityAction(
            action: Int,
            arguments: Bundle?,
        ): Boolean {
            if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                saveAccessible(value + (if (action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) 1 else -1))
                return true
            }
            if (action == android.R.id.accessibilityActionSetProgress && arguments != null) {
                saveAccessible(arguments.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE).roundToInt())
                return true
            }
            return super.performAccessibilityAction(action, arguments)
        }
    }

    private class GradientPanel(
        private val panelContext: Context,
        private val selected: Boolean,
        private val button: Boolean,
    ) : Drawable() {
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
        private var gradient: Shader? = null
        private var dark = false

        private fun colors() {
            dark = DrawerPalette.isDark(panelContext)
            val from: Int
            val to: Int
            if (button) {
                from = if (isEink(panelContext)) accent(panelContext) else CTA_GRADIENT_START
                to = if (isEink(panelContext)) from else ACCENT_BLUE
            } else if (dark) {
                if (selected) {
                    from = MaterialColors.getColor(panelContext, MaterialR.attr.colorSurfaceContainerHigh, 0xff35455b.toInt())
                    to = MaterialColors.getColor(panelContext, MaterialR.attr.colorSurfaceContainer, 0xff273449.toInt())
                } else {
                    from = MaterialColors.getColor(panelContext, MaterialR.attr.colorSurfaceContainer, 0xff2c3b52.toInt())
                    to = MaterialColors.getColor(panelContext, MaterialR.attr.colorSurfaceContainerLow, 0xff253148.toInt())
                }
            } else {
                from = if (selected) 0xffeaf3ff.toInt() else 0xffffffff.toInt()
                to = if (selected) 0xfff5f9ff.toInt() else 0xfff3f7fc.toInt()
            }
            gradient =
                android.graphics.LinearGradient(
                    0f,
                    0f,
                    if (button) max(1, bounds.width()).toFloat() else 0f,
                    if (button) 0f else max(1, bounds.height()).toFloat(),
                    from,
                    to,
                    Shader.TileMode.CLAMP,
                )
        }

        override fun onBoundsChange(bounds: android.graphics.Rect) {
            colors()
        }

        override fun getOutline(outline: Outline) {
            outline.setRoundRect(bounds, dp(if (button) CTA_RADIUS_DP else CARD_RADIUS_DP).toFloat())
        }

        override fun draw(canvas: Canvas) {
            if (gradient == null || dark != DrawerPalette.isDark(panelContext)) colors()
            val b = bounds
            val eink = isEink(panelContext)
            val stroke = if (eink) S.widgetStrokeWidthPx(panelContext).toFloat() else dp(1).toFloat()
            val inset = stroke / 2f
            val radius = dp(if (button) CTA_RADIUS_DP else CARD_RADIUS_DP).toFloat()
            brush.style = Paint.Style.FILL
            brush.shader = gradient
            canvas.drawRoundRect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, radius, radius, brush)
            brush.shader = null
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = stroke
            brush.color = if (eink) S.widgetStrokeColor(panelContext) else if (selected) ACCENT_BLUE else DrawerPalette.color(panelContext, DrawerPalette.LINE)
            if (selected && !button && !eink) {
                brush.setShadowLayer(dp(3).toFloat(), 0f, 0f, (ACCENT_BLUE and 0xffffff) or 0x65000000)
            }
            canvas.drawRoundRect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, radius, radius, brush)
            brush.clearShadowLayer()
        }

        override fun setAlpha(alpha: Int) {
            brush.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(filter: ColorFilter?) {
            brush.colorFilter = filter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        private fun dp(value: Int): Int = (value * panelContext.resources.displayMetrics.density).roundToInt()
    }

    private class ActionGlyph(
        private val glyphContext: Context,
    ) : Drawable() {
        private val brush = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun draw(canvas: Canvas) {
            brush.color = onAccent(glyphContext)
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = dp(1.5f).toFloat()
            brush.strokeJoin = Paint.Join.ROUND
            brush.strokeCap = Paint.Cap.ROUND
            canvas.withTranslation(bounds.left.toFloat(), bounds.top.toFloat()) {
                canvas.drawLine(dp(5).toFloat(), dp(3).toFloat(), dp(17).toFloat(), dp(10).toFloat(), brush)
                canvas.drawLine(dp(17).toFloat(), dp(10).toFloat(), dp(5).toFloat(), dp(17).toFloat(), brush)
                canvas.drawLine(dp(5).toFloat(), dp(17).toFloat(), dp(5).toFloat(), dp(3).toFloat(), brush)
            }
        }

        override fun getIntrinsicWidth(): Int = dp(20)

        override fun getIntrinsicHeight(): Int = dp(20)

        override fun setAlpha(alpha: Int) {
            brush.alpha = alpha
        }

        override fun setColorFilter(filter: ColorFilter?) {
            brush.colorFilter = filter
        }

        @Deprecated("Deprecated in Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        private fun dp(value: Float): Int = (value * glyphContext.resources.displayMetrics.density).roundToInt()

        private fun dp(value: Int): Int = (value * glyphContext.resources.displayMetrics.density).roundToInt()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun dp(value: Float): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun column(): LinearLayout {
        val result = LinearLayout(requireContext())
        result.orientation = LinearLayout.VERTICAL
        return result
    }

    private fun text(
        value: String,
        size: Int,
        colorLight: Int,
        bold: Boolean,
    ): TextView {
        val result = TextView(requireContext())
        result.text = value
        result.setTextSize(size.toFloat())
        result.setTextColor(DrawerPalette.ink(requireContext(), colorLight))
        result.includeFontPadding = false
        if (bold) result.typeface = Typeface.DEFAULT_BOLD
        return result
    }

    private fun margins(
        width: Int,
        height: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
    ): LinearLayout.LayoutParams {
        val result = LinearLayout.LayoutParams(width, height)
        result.setMargins(dp(left), dp(top), dp(right), dp(bottom))
        return result
    }

    companion object {
        internal const val ACCENT_BLUE = 0xFF006BFF.toInt()
        internal const val CTA_GRADIENT_START = 0xFF408FFF.toInt()
        internal const val CTA_HEIGHT_DP = 52
        internal const val CTA_RADIUS_DP = 20
        internal const val CARD_RADIUS_DP = 22
        internal const val LONG_PRESS_MS = 700L
        internal const val AUTOSAVE_PREFIX = "● "

        private fun isEink(context: Context): Boolean = S.widgetStrokeWidthPx(context) > 0

        private fun accent(context: Context): Int = if (isEink(context)) S.clPri(context) else ACCENT_BLUE

        private fun onAccent(context: Context): Int = if (isEink(context)) S.clBg(context) else DrawerPalette.ACCENT_INK

        internal fun englishName(mode: DrawerMode): String =
            when (mode) {
                DrawerMode.FULL_PAGE -> "Full Page"
                DrawerMode.OVERLAY -> "Overlay"
                DrawerMode.PUSH -> "Push"
            }

        private fun titleRes(mode: DrawerMode): Int =
            when (mode) {
                DrawerMode.FULL_PAGE -> CommonR.string.drawer_mode_full_page_title
                DrawerMode.OVERLAY -> CommonR.string.drawer_mode_overlay_title
                DrawerMode.PUSH -> CommonR.string.drawer_mode_push_title
            }

        private fun summaryRes(mode: DrawerMode): Int =
            when (mode) {
                DrawerMode.FULL_PAGE -> CommonR.string.drawer_mode_full_page_summary
                DrawerMode.OVERLAY -> CommonR.string.drawer_mode_overlay_summary
                DrawerMode.PUSH -> CommonR.string.drawer_mode_push_summary
            }

        private fun tagFirstRes(mode: DrawerMode): Int =
            when (mode) {
                DrawerMode.FULL_PAGE -> CommonR.string.drawer_mode_full_page_tag_first
                DrawerMode.OVERLAY -> CommonR.string.drawer_mode_overlay_tag_first
                DrawerMode.PUSH -> CommonR.string.drawer_mode_push_tag_first
            }

        private fun tagSecondRes(mode: DrawerMode): Int =
            when (mode) {
                DrawerMode.FULL_PAGE -> CommonR.string.drawer_mode_full_page_tag_second
                DrawerMode.OVERLAY -> CommonR.string.drawer_mode_overlay_tag_second
                DrawerMode.PUSH -> CommonR.string.drawer_mode_push_tag_second
            }
    }
}
