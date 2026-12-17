// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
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
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.ListPreference
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.ichi2.anki.common.style.ShareStyleTokens as S
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Anchored right-side dropdown (`value + ⌄⌃`) for concise, short-option [ListPreference] rows
 * (2..4 options with short labels) across all settings screens, supporting both:
 * - Tap to open and tap any option to select & dismiss.
 * - Long-press to open, drag/slide finger across items with real-time hover highlight, and release to confirm.
 */
object AnchoredPreferenceDropdown {
    internal const val TAG_INLINE_VALUE = "anchored_pref_dropdown_inline"
    internal const val TAG_VALUE_TEXT = "anchored_pref_dropdown_text"
    private const val MAX_SHORT_OPTIONS = 4
    private const val MAX_CJK_LABEL_LEN = 10
    private const val MAX_LATIN_LABEL_LEN = 30
    internal const val POPUP_DIM_AMOUNT = 0.16f
    private val SILENT_SUMMARY_PROVIDER = Preference.SummaryProvider<ListPreference> { null }

    /** Returns `true` when [pref] has 2..4 concise options suited for the anchored dropdown menu. */
    fun isShortDropdownCandidate(pref: ListPreference): Boolean {
        val entries = pref.entries ?: return false
        val values = pref.entryValues ?: return false
        if (entries.size !in 2..MAX_SHORT_OPTIONS || entries.size != values.size) return false
        return entries.all(::isConciseLabel)
    }

    /**
     * Returns `true` when [pref]'s left subtitle merely duplicates the right-side current value
     * (e.g. `SimpleSummaryProvider`, `%s`, or text matching an option label) rather than providing
     * an explicit short purpose explanation.
     */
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
                    if (isShortDropdownCandidate(pref) && shouldHideLeftSummary(pref)) {
                        pref.summaryProvider = SILENT_SUMMARY_PROVIDER
                    }
                }
            }
        }
    }

    fun shouldHideLeftSummary(pref: ListPreference): Boolean {
        val sp = pref.summaryProvider
        if (sp === SILENT_SUMMARY_PROVIDER || sp is ListPreference.SimpleSummaryProvider) return true
        val raw = pref.summary?.toString()?.trim().orEmpty()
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

                override fun onChildViewDetachedFromWindow(view: View) = Unit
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

        if (pref is ListPreference && isShortDropdownCandidate(pref)) {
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
            val touchSlop = ViewConfiguration.get(itemView.context).scaledTouchSlop.toFloat()
            val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
            var downX = 0f
            var downY = 0f
            var dragModeActive = false
            var session: DropdownSession? = null
            val longPressRunnable =
                Runnable {
                    if (!pref.isEnabled) return@Runnable
                    dragModeActive = true
                    itemView.parent?.requestDisallowInterceptTouchEvent(true)
                    itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    session = show(itemView, pref, dragMode = true)
                }
            itemView.setTag(TAG_INLINE_VALUE.hashCode(), true)
            itemView.setOnTouchListener { v, event ->
                if (!pref.isEnabled) return@setOnTouchListener false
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
                            session?.updateDragPointer(event.rawX, event.rawY)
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
                            session?.commitDragSelectionAndDismiss()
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
                            session?.dismiss()
                            session = null
                        }
                        false
                    }
                    else -> false
                }
            }
        } else {
            widgetFrame?.findViewWithTag<View>(TAG_INLINE_VALUE)?.let { widgetFrame.removeView(it) }
            if (itemView.getTag(TAG_INLINE_VALUE.hashCode()) == true) {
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
        val maxPopupW = (dm.widthPixels - dp(S.PD_16 * 2)).coerceAtMost(dp(280))
        container.measure(
            View.MeasureSpec.makeMeasureSpec(maxPopupW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST),
        )
        val popupW = container.measuredWidth.coerceIn(dp(168), maxPopupW)
        val popupH = container.measuredHeight

        popup =
            PopupWindow(container, popupW, WRAP_CONTENT, !dragMode).apply {
                isOutsideTouchable = true
                setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                elevation = dp(S.SP_8).toFloat()
            }

        val loc = IntArray(2)
        anchor.getLocationOnScreen(loc)
        val x = (loc[0] + anchor.width - popupW).coerceIn(dp(S.PD_16), (dm.widthPixels - popupW - dp(S.PD_16)).coerceAtLeast(dp(S.PD_16)))
        val spaceBelow = dm.heightPixels - (loc[1] + anchor.height) - dp(S.PD_16)
        val y =
            if (spaceBelow >= popupH) {
                loc[1] + anchor.height - dp(S.SP_4)
            } else {
                (loc[1] - popupH + dp(S.SP_4)).coerceAtLeast(dp(S.PD_16))
            }
        popup.showAtLocation(anchor, Gravity.NO_GRAVITY, x, y)
        applyPopupScrim(ctx, popup)

        return DropdownSession(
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

    private fun applyPopupScrim(
        ctx: Context,
        popup: PopupWindow,
    ) {
        runCatching {
            val root = popup.contentView.rootView
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
            val lp = root.layoutParams as? WindowManager.LayoutParams ?: return
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_DIM_BEHIND
            lp.dimAmount = POPUP_DIM_AMOUNT
            wm.updateViewLayout(root, lp)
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
            paint.strokeWidth = (1.25f * density).coerceAtLeast(1.5f)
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
