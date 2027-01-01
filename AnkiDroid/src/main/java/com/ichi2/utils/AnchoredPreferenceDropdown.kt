// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.PowerManager
import android.text.TextPaint
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.animation.doOnCancel
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import java.lang.ref.WeakReference
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.roundToInt
import com.ichi2.anki.common.style.ShareStyleTokens as S

/** Anchored dropdown for short-option [ListPreference] rows: tap to select, long-press drag to confirm. */
object AnchoredPreferenceDropdown {
    internal const val TAG_INLINE_VALUE = "anchored_pref_dropdown_inline"
    internal const val TAG_VALUE_TEXT = "anchored_pref_dropdown_text"
    private const val MAX_SHORT_OPTIONS = 4
    private const val MAX_CJK_LABEL_LEN = 10
    private const val MAX_LATIN_LABEL_LEN = 30
    internal const val TAG_INLINE_SEGMENTED = "anchored_pref_inline_segmented"
    internal const val TAG_SLIDING_INDICATOR = "segmented_sliding_indicator"
    private const val KEY_HIDE_SYSTEM_BARS = "hideSystemBars"
    private const val KEY_FULLSCREEN_MODE = "fullscreenMode"
    private const val MAX_INLINE_SEG_OPTIONS = 3
    internal const val SLIDE_ANIM_MS = S.DU_300
    private const val FADE_ANIM_MS = S.DU_150
    private const val TAG_LIST_INSTALLED = "anchored_pref_installed"
    private const val MAX_INLINE_CJK_LEN = 3
    private const val MAX_INLINE_LATIN_LEN = 6
    private val SILENT_SUMMARY_PROVIDER = Preference.SummaryProvider<ListPreference> { null }
    private var sessionRef: WeakReference<DropdownSession>? = null
    internal var activeSession: DropdownSession?
        get() = sessionRef?.get()
        set(value) { sessionRef = value?.let(::WeakReference) }
    private var anchorRef: WeakReference<View>? = null
    private var activeAnchor: View?
        get() = anchorRef?.get()
        set(value) { anchorRef = value?.let(::WeakReference) }

    /** Returns `true` when [pref] has 2..4 concise options suited for the anchored dropdown menu. */
    fun isShortDropdownCandidate(pref: ListPreference): Boolean {
        val entries = pref.entries ?: return false
        val values = pref.entryValues ?: return false
        if (entries.size !in 2..MAX_SHORT_OPTIONS || entries.size != values.size) return false
        return entries.all(::isConciseLabel)
    }

    /** Multi-select 2-bit inline segmented control (`状态栏 | 导航栏`) for `hideSystemBars`. */
    fun isHideSystemBarsMultiSelect(pref: ListPreference): Boolean =
        pref.key == KEY_HIDE_SYSTEM_BARS &&
            (pref.entries?.size ?: 0) >= 4 &&
            (pref.entryValues?.size ?: 0) >= 4

    /** 3-option inline single-select segmented control (`关 | 系统 | 完全` / `Off | System | Full`) for `fullscreenMode`. */
    fun isFullscreenModeInline(pref: ListPreference): Boolean =
        pref.key == KEY_FULLSCREEN_MODE &&
            (pref.entries?.size ?: 0) == 3 &&
            (pref.entryValues?.size ?: 0) == 3

    /**
     * Returns `true` when [pref] fits an inline right-side Style #3 connected segmented control
     * without opening a dropdown popup (either `hideSystemBars` multi-select, `fullscreenMode`, or 2..3 ultra-short labels).
     */
    fun isInlineSegmentedCandidate(pref: ListPreference): Boolean {
        if (isHideSystemBarsMultiSelect(pref) || isFullscreenModeInline(pref)) return true
        val entries = pref.entries ?: return false
        val values = pref.entryValues ?: return false
        if (entries.size !in 2..MAX_INLINE_SEG_OPTIONS || entries.size != values.size) return false
        return entries.all(::isUltraShortLabel)
    }

    private fun isUltraShortLabel(label: CharSequence): Boolean {
        val s = label.toString().trim()
        if (s.isEmpty()) return false
        val hasCjk = s.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
        return if (hasCjk) s.length <= MAX_INLINE_CJK_LEN else s.length <= MAX_INLINE_LATIN_LEN
    }

    /**
     * Walks [group] before first layout and replaces duplicate `SimpleSummaryProvider`s on
     * short-dropdown [ListPreference]s with [SILENT_SUMMARY_PROVIDER] so async value updates
     * (e.g. `withCol { value = ... }`) never re-show duplicate left subtitles.
     */
    fun suppressDuplicateSummaries(group: PreferenceGroup) {
        for (i in 0 until group.preferenceCount) {
            when (val pref = group.getPreference(i)) {
                is PreferenceGroup -> suppressDuplicateSummaries(pref)
                is ListPreference -> {
                    if ((isInlineSegmentedCandidate(pref) || isShortDropdownCandidate(pref)) && shouldHideLeftSummary(pref)) {
                        pref.summaryProvider = SILENT_SUMMARY_PROVIDER
                    }
                }
            }
        }
    }

    fun shouldHideLeftSummary(pref: ListPreference): Boolean {
        val sp = pref.summaryProvider
        if (sp === SILENT_SUMMARY_PROVIDER || sp is ListPreference.SimpleSummaryProvider) return true
        val raw = (pref.summary ?: "").toString().trim()
        if (raw.isEmpty() || raw.contains("%s")) return true
        val currentEntry = pref.entry?.toString()?.trim()
        if (!currentEntry.isNullOrEmpty() && raw.equals(currentEntry, ignoreCase = true)) return true
        val entries = pref.entries
        if (entries != null && entries.any { raw.equals(it.toString().trim(), ignoreCase = true) }) return true
        return false
    }

    private fun isConciseLabel(label: CharSequence): Boolean {
        val s = label.toString().trim()
        if (s.isEmpty()) return false
        val hasCjk = s.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }
        return if (hasCjk) s.length <= MAX_CJK_LABEL_LEN else s.length <= MAX_LATIN_LABEL_LEN
    }

    /** Installs right-side `value + ⌄⌃` rendering and long-press drag-slide gesture on [listView]. */
    fun install(listView: RecyclerView) {
        if (listView.getTag(TAG_LIST_INSTALLED.hashCode()) == true) return
        listView.setTag(TAG_LIST_INSTALLED.hashCode(), true)
        (listView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        fun rebindVisible() {
            for (i in 0 until listView.childCount) {
                bindRow(listView, listView.getChildAt(i))
            }
        }
        listView.addOnChildAttachStateChangeListener(
            object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    bindRow(listView, view)
                }

                override fun onChildViewDetachedFromWindow(view: View) {
                    if (view === activeAnchor) {
                        activeSession?.dismiss()
                    }
                }
            },
        )
        val observer =
            object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() {
                    listView.post { rebindVisible() }
                }

                override fun onItemRangeChanged(
                    positionStart: Int,
                    itemCount: Int,
                ) {
                    listView.post { rebindVisible() }
                }

                override fun onItemRangeChanged(
                    positionStart: Int,
                    itemCount: Int,
                    payload: Any?,
                ) {
                    listView.post { rebindVisible() }
                }

                override fun onItemRangeInserted(
                    positionStart: Int,
                    itemCount: Int,
                ) {
                    listView.post { rebindVisible() }
                }
            }
        listView.post {
            listView.adapter?.registerAdapterDataObserver(observer)
            rebindVisible()
        }
    }

    /** Finds the currently attached itemView in [listView] corresponding to [pref]. */
    fun findAnchorView(
        listView: RecyclerView,
        pref: ListPreference,
    ): View? {
        val adapter = listView.adapter as? PreferenceGroupAdapter ?: return null
        for (i in 0 until listView.childCount) {
            val child = listView.getChildAt(i)
            val pos = listView.getChildAdapterPosition(child)
            if (pos != RecyclerView.NO_POSITION && adapter.getItem(pos) === pref) {
                return child
            }
        }
        return null
    }

    @SuppressLint("ClickableViewAccessibility")
    internal fun bindRow(
        listView: RecyclerView,
        itemView: View,
    ) {
        val adapter = listView.adapter as? PreferenceGroupAdapter ?: return
        val pos = listView.getChildAdapterPosition(itemView)
        if (pos == RecyclerView.NO_POSITION) return
        val pref = adapter.getItem(pos)
        val widgetFrame = itemView.findViewById<ViewGroup>(android.R.id.widget_frame)
        val summary = itemView.findViewById<TextView>(android.R.id.summary)

        if (pref is ListPreference && isInlineSegmentedCandidate(pref)) {
            if (shouldHideLeftSummary(pref)) {
                summary?.visibility = View.GONE
                if (pref.summaryProvider !== SILENT_SUMMARY_PROVIDER) {
                    listView.post {
                        if (pref.summaryProvider !== SILENT_SUMMARY_PROVIDER && shouldHideLeftSummary(pref)) {
                            pref.summaryProvider = SILENT_SUMMARY_PROVIDER
                        }
                    }
                }
            }
            widgetFrame?.findViewWithTag<View>(TAG_INLINE_VALUE)?.let { widgetFrame.removeView(it) }
            if (itemView.getTag(TAG_INLINE_VALUE.hashCode()) != null) {
                itemView.setOnTouchListener(null)
                itemView.setTag(TAG_INLINE_VALUE.hashCode(), null)
            }
            if (widgetFrame != null) {
                widgetFrame.visibility = View.VISIBLE
                bindInlineSegmented(widgetFrame, pref)
            }
        } else if (pref is ListPreference && isShortDropdownCandidate(pref)) {
            widgetFrame?.findViewWithTag<View>(TAG_INLINE_SEGMENTED)?.let { widgetFrame.removeView(it) }
            if (shouldHideLeftSummary(pref)) {
                summary?.visibility = View.GONE
                if (pref.summaryProvider !== SILENT_SUMMARY_PROVIDER) {
                    listView.post {
                        if (pref.summaryProvider !== SILENT_SUMMARY_PROVIDER && shouldHideLeftSummary(pref)) {
                            pref.summaryProvider = SILENT_SUMMARY_PROVIDER
                        }
                    }
                }
            }
            if (widgetFrame != null) {
                widgetFrame.visibility = View.VISIBLE
                val inline =
                    widgetFrame.findViewWithTag<LinearLayout>(TAG_INLINE_VALUE)
                        ?: createInlineValueView(itemView.context).also { widgetFrame.addView(it) }
                inline.findViewWithTag<TextView>(TAG_VALUE_TEXT)?.text = pref.entry ?: ""
            }
            val prevBound = itemView.getTag(TAG_INLINE_VALUE.hashCode()) is ListPreference
            itemView.setTag(TAG_INLINE_VALUE.hashCode(), pref)
            if (prevBound) return
            val touchSlop = ViewConfiguration.get(itemView.context).scaledTouchSlop.toFloat()
            val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
            var downX = 0f
            var downY = 0f
            var dragModeActive = false
            var session: DropdownSession? = null
            val longPressRunnable =
                Runnable {
                    val curPref = itemView.getTag(TAG_INLINE_VALUE.hashCode()) as? ListPreference ?: return@Runnable
                    if (!curPref.isEnabled) return@Runnable
                    dragModeActive = true
                    itemView.parent?.requestDisallowInterceptTouchEvent(true)
                    itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    session = show(itemView, curPref, dragMode = true)
                }
            itemView.setOnTouchListener { v, event ->
                val curPref = v.getTag(TAG_INLINE_VALUE.hashCode()) as? ListPreference ?: return@setOnTouchListener false
                if (!curPref.isEnabled) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        dragModeActive = false
                        session = null
                        v.removeCallbacks(longPressRunnable)
                        v.postDelayed(longPressRunnable, longPressTimeout)
                        false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (dragModeActive) {
                            (session ?: activeSession)?.updateDragPointer(event.rawX, event.rawY)
                            true
                        } else {
                            if (hypot((event.rawX - downX).toDouble(), (event.rawY - downY).toDouble()) > touchSlop) {
                                v.removeCallbacks(longPressRunnable)
                            }
                            false
                        }
                    }
                    MotionEvent.ACTION_UP -> {
                        v.removeCallbacks(longPressRunnable)
                        if (dragModeActive) {
                            dragModeActive = false
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            v.isPressed = false
                            (session ?: activeSession)?.commitDragSelectionAndDismiss()
                            session = null
                            true
                        } else {
                            false
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        v.removeCallbacks(longPressRunnable)
                        if (dragModeActive) {
                            dragModeActive = false
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                            (session ?: activeSession)?.dismiss()
                            session = null
                        }
                        false
                    }
                    else -> false
                }
            }
        } else {
            widgetFrame?.findViewWithTag<View>(TAG_INLINE_VALUE)?.let { widgetFrame.removeView(it) }
            widgetFrame?.findViewWithTag<View>(TAG_INLINE_SEGMENTED)?.let { widgetFrame.removeView(it) }
            if (itemView.getTag(TAG_INLINE_VALUE.hashCode()) != null) {
                itemView.setOnTouchListener(null)
                itemView.setTag(TAG_INLINE_VALUE.hashCode(), null)
            }
        }
    }

    private fun createInlineValueView(ctx: Context): LinearLayout {
        val d = ctx.resources.displayMetrics.density

        fun dp(v: Int) = (v * d).roundToInt()
        return LinearLayout(ctx).apply {
            tag = TAG_INLINE_VALUE
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                TextView(ctx).apply {
                    tag = TAG_VALUE_TEXT
                    textSize = 14f
                    setTextColor(S.clTx2(ctx))
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = dp(148)
                },
                LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT),
            )
            addView(
                ImageView(ctx).apply {
                    setImageDrawable(DoubleChevronDrawable(ColorUtils.setAlphaComponent(S.clTx2(ctx), 0xA6), d))
                    contentDescription = null
                },
                LinearLayout.LayoutParams(dp(S.IC_16), dp(S.IC_16)).apply {
                    marginStart = dp(S.SP_4)
                },
            )
        }
    }

    /**
     * Displays the anchored dropdown popup next to [anchor] for [pref].
     * When [dragMode] is `true`, callers forward move/release events via the returned [DropdownSession].
     */
    fun show(
        anchor: View,
        pref: ListPreference,
        dragMode: Boolean = false,
    ): DropdownSession {
        val ctx = anchor.context
        val d = ctx.resources.displayMetrics.density

        fun dp(v: Int) = (v * d).roundToInt()

        val entries = pref.entries?.toList().orEmpty()
        val entryValues = pref.entryValues
        val selectedIndex = pref.findIndexOfValue(pref.value)

        val container =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(S.SP_8), dp(S.SP_8), dp(S.SP_8), dp(S.SP_8))
                background =
                    GradientDrawable().apply {
                        cornerRadius = S.RD_24 * d
                        setColor(S.clDialog(ctx))
                        val sw = S.widgetStrokeWidthPx(ctx).takeIf { it > 0 } ?: S.bd05Px(ctx)
                        val sc = if (S.widgetStrokeWidthPx(ctx) > 0) S.widgetStrokeColor(ctx) else S.clLn(ctx)
                        setStroke(sw, sc)
                    }
            }

        lateinit var popup: PopupWindow
        val rowViews = mutableListOf<RowViews>()

        fun styleRow(
            index: Int,
            highlighted: Boolean,
        ) {
            val rv = rowViews[index]
            val isSelected = index == selectedIndex
            rv.row.background =
                if (highlighted) {
                    GradientDrawable().apply {
                        cornerRadius = S.RD_16 * d
                        setColor(S.clPriSoft(ctx))
                    }
                } else {
                    null
                }
            rv.label.setTextColor(if (highlighted || isSelected) S.clPri(ctx) else S.clTx(ctx))
            rv.label.typeface = if (highlighted || isSelected) S.semiboldTypeface() else Typeface.DEFAULT
            rv.check.visibility = if (isSelected) View.VISIBLE else View.INVISIBLE
        }

        fun selectIndex(index: Int) {
            if (entryValues != null && index in entryValues.indices) {
                val value = entryValues[index].toString()
                if (pref.callChangeListener(value)) {
                    pref.value = value
                    anchor.findViewWithTag<TextView>(TAG_VALUE_TEXT)?.text = entries[index]
                }
            }
        }

        entries.forEachIndexed { index, label ->
            val labelTv =
                TextView(ctx).apply {
                    text = label
                    textSize = S.FS_16
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
            val checkIv =
                ImageView(ctx).apply {
                    setImageDrawable(CheckmarkDrawable(S.clPri(ctx)))
                    contentDescription = null
                }
            val row =
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(S.TP_48)
                    setPadding(dp(S.PD_16), dp(S.SP_12), dp(S.PD_16), dp(S.SP_12))
                    addView(labelTv, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                    addView(
                        checkIv,
                        LinearLayout.LayoutParams(dp(S.IC_16), dp(S.IC_16)).apply {
                            marginStart = dp(S.SP_12)
                        },
                    )
                    setOnClickListener {
                        selectIndex(index)
                        popup.dismiss()
                    }
                }
            rowViews += RowViews(row, labelTv, checkIv)
            container.addView(
                row,
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    if (index > 0) topMargin = dp(S.SP_4)
                },
            )
        }
        rowViews.indices.forEach { styleRow(it, highlighted = false) }

        val dm = ctx.resources.displayMetrics
        val loc = IntArray(2).also(anchor::getLocationInWindow)
        val fr = Rect().also(anchor::getWindowVisibleDisplayFrame)
        if (fr.width() <= 0 || fr.height() <= 0) fr.set(0, 0, dm.widthPixels, dm.heightPixels)
        val m = dp(S.PD_16)
        val gap = dp(S.SP_4)
        val maxPopupW = (fr.width() - m * 2).coerceAtMost(dp(280)).coerceAtLeast(dp(168))
        container.measure(
            View.MeasureSpec.makeMeasureSpec(maxPopupW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(fr.height().coerceAtLeast(1), View.MeasureSpec.AT_MOST),
        )
        val popupW = container.measuredWidth.coerceIn(dp(168), maxPopupW)
        val popupH = container.measuredHeight

        popup =
            PopupWindow(container, popupW, WRAP_CONTENT, !dragMode).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                elevation = dp(S.SP_8).toFloat()
            }

        val rtl = anchor.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val rawX = if (rtl) loc[0] else loc[0] + anchor.width - popupW
        val x = rawX.coerceIn(fr.left + m, (fr.right - popupW - m).coerceAtLeast(fr.left + m))
        val below = fr.bottom - (loc[1] + anchor.height) - m
        val above = loc[1] - fr.top - m
        val y =
            if (below >= popupH || below >= above) {
                (loc[1] + anchor.height + gap).coerceAtMost((fr.bottom - popupH - m).coerceAtLeast(fr.top + m))
            } else {
                (loc[1] - popupH - gap).coerceAtLeast(fr.top + m)
            }
        activeSession?.dismiss()
        val clearMask = S.attachPopupMask(anchor)
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        S.syncPopupBars(popup, anchor)

        val created = DropdownSession(
            popup = popup,
            rowViews = rowViews,
            selectedIndex = selectedIndex,
            onHighlight = { idx ->
                rowViews.indices.forEach { i -> styleRow(i, highlighted = i == idx) }
            },
            onCommit = { idx ->
                selectIndex(idx)
                popup.dismiss()
            },
        )
        activeSession = created
        activeAnchor = anchor
        popup.setOnDismissListener {
            clearMask()
            if (activeSession === created) {
                activeSession = null
                activeAnchor = null
            }
        }
        return created
    }

    internal data class RowViews(
        val row: LinearLayout,
        val label: TextView,
        val check: ImageView,
    )

    class DropdownSession internal constructor(
        val popup: PopupWindow,
        private val rowViews: List<RowViews>,
        private val selectedIndex: Int,
        private val onHighlight: (Int) -> Unit,
        private val onCommit: (Int) -> Unit,
    ) {
        var hoveredIndex: Int = -1
            private set

        /** Updates the currently highlighted option row based on screen coordinates `(rawX, rawY)`. */
        fun updateDragPointer(
            rawX: Float,
            rawY: Float,
        ): Int {
            val loc = IntArray(2)
            var hit = -1
            for (i in rowViews.indices) {
                val r = rowViews[i].row
                r.getLocationOnScreen(loc)
                if (rawX >= loc[0] && rawX <= loc[0] + r.width && rawY >= loc[1] && rawY <= loc[1] + r.height) {
                    hit = i
                    break
                }
            }
            if (hit != hoveredIndex) {
                hoveredIndex = hit
                onHighlight(hit)
            }
            return hit
        }

        /** Directly sets the hovered row index (useful for deterministic gesture verification). */
        internal fun updateHoveredIndex(index: Int) {
            hoveredIndex = if (index in rowViews.indices) index else -1
            onHighlight(hoveredIndex)
        }

        /** Confirms the currently hovered item if any, otherwise dismisses without changing value. */
        fun commitDragSelectionAndDismiss() {
            if (hoveredIndex in rowViews.indices) {
                onCommit(hoveredIndex)
            } else {
                popup.dismiss()
            }
        }

        fun dismiss() {
            popup.dismiss()
        }

        internal val optionCount: Int get() = rowViews.size
        internal val initialSelectedIndex: Int get() = selectedIndex
    }

    /**
     * Reusable Style #3 connected segmented control (`连体分段直选`, `clPriSoft` track + `clCard` pill):
     * - Single-select: one floating sliding indicator animating both X and width (~280ms ease-in-out)
     *   with smooth text-color transition (`clPri` <-> `clTx2`) and zero blue tap highlight.
     * - Multi-select (`hideSystemBars`): independent per-segment pill fade-in/out (~200ms),
     *   no checkmarks and zero blue tap highlight.
     */
    @SuppressLint("ViewConstructor")
    internal class PillIndicatorView(
        context: Context,
        private val radius: Float,
        private val dy: Float,
        @ColorInt color: Int,
    ) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0x18000000 }
        internal val rect = RectF()
        internal var hasPill = false

        fun setColor(
            @ColorInt c: Int,
        ) {
            if (fill.color != c) {
                fill.color = c
                invalidate()
            }
        }

        fun setBounds(
            l: Float,
            t: Float,
            r: Float,
            b: Float,
        ) {
            rect.set(l, t, r, b)
            hasPill = r > l && b > t
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (!hasPill) return
            rect.offset(0f, dy)
            canvas.drawRoundRect(rect, radius, radius, shade)
            rect.offset(0f, -dy)
            canvas.drawRoundRect(rect, radius, radius, fill)
        }
    }

    @SuppressLint("ViewConstructor")
    internal class SegmentedDirectSelectView(
        context: Context,
        val multiSelect: Boolean,
    ) : FrameLayout(context) {
        private val d = context.resources.displayMetrics.density
        private val interpolator = S.ezMain()
        private val colorEval = ArgbEvaluator()
        private val labelsRow =
            LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                clipToPadding = false
                clipChildren = false
                outlineProvider = null
            }
        internal val slidingIndicator: PillIndicatorView? =
            if (!multiSelect) {
                PillIndicatorView(context, S.SP_8 * d, d, S.clCard(context)).apply {
                    tag = TAG_SLIDING_INDICATOR
                }
            } else {
                null
            }
        internal val segmentViews = mutableListOf<TextView>()
        private val multiPills = mutableListOf<GradientDrawable>()
        private val multiAnimators = mutableListOf<ValueAnimator?>()
        private var activeFlags = listOf<Boolean>()
        private var currentSingleIndex = -1
        private var slideAnimator: ValueAnimator? = null
        private var onSegmentClick: ((Int) -> Unit)? = null

        init {
            clipToPadding = false
            clipChildren = false
            setPadding(dp(S.SP_4), dp(S.SP_4), dp(S.SP_4), dp(S.SP_4))
            background =
                GradientDrawable().apply {
                    cornerRadius = S.SP_12 * d
                    setColor(S.clPriSoft(context))
                }
            slidingIndicator?.let { addView(it, LayoutParams(0, 0)) }
            addView(labelsRow, LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            labelsRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (!multiSelect && slideAnimator?.isRunning != true) {
                    snapIndicatorTo(currentSingleIndex)
                }
            }
        }

        private fun dp(v: Int): Int = (v * d).roundToInt()

        internal fun isSlideAnimating(): Boolean = slideAnimator?.isRunning == true

        override fun onLayout(
            changed: Boolean,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
        ) {
            super.onLayout(changed, left, top, right, bottom)
            slidingIndicator?.layout(
                paddingLeft,
                paddingTop,
                (right - left - paddingRight).coerceAtLeast(paddingLeft),
                (bottom - top - paddingBottom).coerceAtLeast(paddingTop),
            )
        }

        private fun canAnimateNow(): Boolean =
            (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()) &&
                context.getSystemService(PowerManager::class.java)?.isPowerSaveMode != true

        fun configure(
            labels: List<CharSequence>,
            flags: List<Boolean>,
            enabled: Boolean = true,
            horizontalPadDp: Int = S.SP_12,
            verticalPadDp: Int = S.SP_6,
            textSizeSp: Float = S.FS_CAP,
            minSegHeightDp: Int = 0,
            onClick: (Int) -> Unit,
        ) {
            onSegmentClick = onClick
            val sameStructure =
                segmentViews.size == labels.size &&
                    segmentViews.indices.all { segmentViews[it].text?.toString() == labels[it].toString() }
            if (!sameStructure) {
                cancelAnimations()
                labelsRow.removeAllViews()
                segmentViews.clear()
                multiPills.clear()
                multiAnimators.clear()
                val hPad = dp(horizontalPadDp)
                val vPad = dp(verticalPadDp)
                labels.forEachIndexed { i, label ->
                    val pill =
                        if (multiSelect) {
                            GradientDrawable().apply {
                                cornerRadius = S.SP_8 * d
                                setColor(S.clCard(context))
                                alpha = 0
                            }
                        } else {
                            null
                        }
                    val seg =
                        TextView(context).apply {
                            text = label
                            textSize = textSizeSp
                            maxLines = 1
                            gravity = Gravity.CENTER
                            setPadding(hPad, vPad, hPad, vPad)
                            minWidth = ceil(TextPaint(paint).apply { typeface = Typeface.DEFAULT_BOLD }.measureText(label.toString())).toInt() + hPad * 2
                            background = pill
                            foreground = null
                            isClickable = true
                            isFocusable = true
                            setOnClickListener {
                                if (isEnabled) onSegmentClick?.invoke(i)
                            }
                        }
                    val segH = if (minSegHeightDp > 0) dp(minSegHeightDp) else WRAP_CONTENT
                    labelsRow.addView(
                        seg,
                        LinearLayout.LayoutParams(WRAP_CONTENT, segH).apply {
                            if (i > 0) marginStart = dp(S.SP_4)
                        },
                    )
                    segmentViews.add(seg)
                    if (pill != null) {
                        multiPills.add(pill)
                        multiAnimators.add(null)
                    }
                }
                activeFlags = emptyList()
                currentSingleIndex = -1
            }
            segmentViews.forEach { seg ->
                seg.isEnabled = enabled
                seg.alpha = if (enabled) 1f else 0.5f
            }
            updateSelection(flags, animate = sameStructure && isLaidOut)
        }

        fun updateSelection(
            flags: List<Boolean>,
            animate: Boolean,
        ) {
            val prevFlags = activeFlags
            activeFlags = flags.toList()
            val pri = S.clPri(context)
            val tx2 = S.clTx2(context)
            val allow = animate && canAnimateNow()
            if (!multiSelect) {
                val nextIdx = flags.indexOfFirst { it }
                val prevIdx = currentSingleIndex
                if (nextIdx == prevIdx && slideAnimator?.isRunning == true) return
                currentSingleIndex = nextIdx
                val ind = slidingIndicator ?: return
                ind.setColor(S.clCard(context))
                val target = segmentViews.getOrNull(nextIdx)
                val doSlide = allow && isLaidOut && target != null && target.width > 0 && ind.hasPill && prevIdx != nextIdx
                segmentViews.forEachIndexed { i, seg ->
                    val on = i == nextIdx
                    seg.isSelected = on
                    seg.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    if (!doSlide || (i != prevIdx && i != nextIdx)) {
                        seg.setTextColor(if (on) pri else tx2)
                    }
                }
                if (target == null) {
                    slideAnimator?.cancel()
                    ind.setBounds(0f, 0f, 0f, 0f)
                    return
                }
                if (doSlide) {
                    val startL = ind.rect.left
                    val startR = ind.rect.right
                    slideAnimator?.cancel()
                    val endL = target.left.toFloat()
                    val endR = target.right.toFloat()
                    val top = target.top.toFloat()
                    val bottom = target.bottom.toFloat()
                    val leaving = segmentViews.getOrNull(prevIdx)
                    var canceled = false
                    slideAnimator =
                        ValueAnimator.ofFloat(0f, 1f).apply {
                            duration = SLIDE_ANIM_MS
                            interpolator = this@SegmentedDirectSelectView.interpolator
                            addUpdateListener { anim ->
                                val f = anim.animatedValue as Float
                                ind.setBounds(startL + (endL - startL) * f, top, startR + (endR - startR) * f, bottom)
                                target.setTextColor(colorEval.evaluate(f, tx2, pri) as Int)
                                leaving?.setTextColor(colorEval.evaluate(f, pri, tx2) as Int)
                            }
                            doOnCancel {
                                canceled = true
                            }
                            doOnEnd {
                                if (!canceled) {
                                    ind.setBounds(endL, top, endR, bottom)
                                    target.setTextColor(pri)
                                    leaving?.setTextColor(tx2)
                                }
                            }
                            start()
                        }
                } else {
                    slideAnimator?.cancel()
                    target.setTextColor(pri)
                    snapIndicatorTo(nextIdx)
                }
            } else {
                val maxElev = dp(S.SP_2).toFloat()
                segmentViews.forEachIndexed { i, seg ->
                    val on = flags.getOrElse(i) { false }
                    val wasOn = prevFlags.getOrElse(i) { !on }
                    seg.isSelected = on
                    seg.typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    val pill = multiPills.getOrNull(i) ?: return@forEachIndexed
                    if (on == wasOn && multiAnimators[i]?.isRunning == true) return@forEachIndexed
                    multiAnimators[i]?.cancel()
                    if (allow && isLaidOut && on != wasOn) {
                        multiAnimators[i] =
                            ValueAnimator.ofFloat(pill.alpha / 255f, if (on) 1f else 0f).apply {
                                duration = FADE_ANIM_MS
                                interpolator = this@SegmentedDirectSelectView.interpolator
                                addUpdateListener { anim ->
                                    val f = anim.animatedValue as Float
                                    pill.alpha = (f * 255f).roundToInt().coerceIn(0, 255)
                                    seg.elevation = maxElev * f
                                    seg.setTextColor(colorEval.evaluate(f, tx2, pri) as Int)
                                }
                                start()
                            }
                    } else {
                        pill.alpha = if (on) 255 else 0
                        seg.elevation = if (on) maxElev else 0f
                        seg.setTextColor(if (on) pri else tx2)
                    }
                }
            }
        }

        private fun snapIndicatorTo(index: Int) {
            val ind = slidingIndicator ?: return
            val target = segmentViews.getOrNull(index)
            if (target == null || target.width <= 0 || target.height <= 0) {
                ind.setBounds(0f, 0f, 0f, 0f)
                return
            }
            ind.setBounds(target.left.toFloat(), target.top.toFloat(), target.right.toFloat(), target.bottom.toFloat())
        }

        private fun cancelAnimations() {
            slideAnimator?.cancel()
            slideAnimator = null
            multiAnimators.forEach { it?.cancel() }
        }

        override fun onDetachedFromWindow() {
            cancelAnimations()
            super.onDetachedFromWindow()
        }
    }

    private fun resolveInlineLabels(
        pref: ListPreference,
        entries: Array<CharSequence>,
        multi: Boolean,
    ): List<CharSequence> =
        when {
            multi -> listOf(entries[1], entries[2])
            isFullscreenModeInline(pref) -> {
                val isCjk = entries.any { e -> e.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN } }
                if (isCjk) listOf("关", "系统", "完全") else listOf("Off", "System", "Full")
            }
            else -> entries.toList()
        }

    private fun bindInlineSegmented(
        widgetFrame: ViewGroup,
        pref: ListPreference,
    ) {
        val ctx = widgetFrame.context
        val entries = pref.entries ?: return
        val values = pref.entryValues ?: return
        val multi = isHideSystemBarsMultiSelect(pref)
        val existing = widgetFrame.findViewWithTag<View>(TAG_INLINE_SEGMENTED)
        val segView =
            if (existing is SegmentedDirectSelectView && existing.multiSelect == multi) {
                existing
            } else {
                existing?.let { widgetFrame.removeView(it) }
                SegmentedDirectSelectView(ctx, multiSelect = multi).apply {
                    tag = TAG_INLINE_SEGMENTED
                }.also { widgetFrame.addView(it) }
            }
        val labels = resolveInlineLabels(pref, entries, multi)
        val cur = pref.value
        val activeFlags =
            if (multi) {
                val idx = pref.findIndexOfValue(cur).coerceAtLeast(0)
                listOf((idx and 1) != 0, (idx and 2) != 0)
            } else {
                values.map { it.toString() == cur }
            }
        segView.configure(
            labels = labels,
            flags = activeFlags,
            enabled = pref.isEnabled,
        ) { i ->
            if (!pref.isEnabled) return@configure
            val next =
                if (multi) {
                    val curIdx = pref.findIndexOfValue(pref.value).coerceAtLeast(0)
                    val nextIdx = curIdx xor (1 shl i)
                    values[nextIdx].toString()
                } else {
                    values[i].toString()
                }
            if (next != pref.value && pref.callChangeListener(next)) {
                pref.value = next
                val updatedFlags =
                    if (multi) {
                        val idx = pref.findIndexOfValue(next).coerceAtLeast(0)
                        listOf((idx and 1) != 0, (idx and 2) != 0)
                    } else {
                        values.map { it.toString() == next }
                    }
                segView.updateSelection(updatedFlags, animate = true)
            }
        }
    }

    /** Refined thin gray up/down chevron (`⌄⌃`) matching native system settings selectors. */
    private class DoubleChevronDrawable(
        @ColorInt color: Int,
        private val density: Float,
    ) : Drawable() {
        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        private val path = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            paint.strokeWidth = (1.2f * density).coerceAtLeast(1.2f)
            val cx = b.left + w / 2f
            val dx = w * 0.20f
            val upTop = b.top + h * 0.25f
            val upBot = b.top + h * 0.41f
            val dnTop = b.top + h * 0.59f
            val dnBot = b.top + h * 0.75f
            path.reset()
            path.moveTo(cx - dx, upBot)
            path.lineTo(cx, upTop)
            path.lineTo(cx + dx, upBot)
            path.moveTo(cx - dx, dnTop)
            path.lineTo(cx, dnBot)
            path.lineTo(cx + dx, dnTop)
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Crisp checkmark (`✓`) drawn in primary color for the active dropdown option. */
    private class CheckmarkDrawable(
        @ColorInt color: Int,
    ) : Drawable() {
        private val paint =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        private val path = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            paint.strokeWidth = (w * 0.13f).coerceAtLeast(2f)
            path.reset()
            path.moveTo(b.left + w * 0.18f, b.top + h * 0.52f)
            path.lineTo(b.left + w * 0.42f, b.top + h * 0.74f)
            path.lineTo(b.left + w * 0.84f, b.top + h * 0.28f)
            canvas.drawPath(path, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
