// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.MainThread
import androidx.annotation.VisibleForTesting
import androidx.appcompat.widget.ThemeUtils
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import anki.search.BrowserRow.Color
import com.ichi2.anki.AnkiDroidApp.Companion.sharedPrefs
import com.ichi2.anki.Flag
import com.ichi2.anki.R
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.android.darkenColor
import com.ichi2.anki.common.utils.android.lightenColorAbsolute
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.common.utils.ext.replaceWith
import com.ichi2.anki.common.utils.ext.setBitFlag
import com.ichi2.anki.databinding.ItemCardBrowserBinding
import com.ichi2.anki.databinding.ViewBrowserColumnCellBinding
import com.ichi2.themes.Themes
import net.ankiweb.rsdroid.BackendException
import timber.log.Timber
import com.ichi2.anki.common.android.R as CommonR

typealias RowIsSelected = Boolean

/**
 * An adapter over a list of [CardOrNoteId].
 *
 * This has two states: regular and multi-select.
 * Renders each record as a modern 16dp rounded card with semantic hierarchy,
 * single-line deck pill, and a 3dp left semantic color strip.
 *
 * @see R.layout.item_card_browser
 */
class BrowserMultiColumnAdapter(
    private val context: Context,
    private val viewModel: CardBrowserViewModel,
    private val onLongPress: (CardOrNoteId) -> Unit,
    private val onTap: (CardOrNoteId) -> Unit,
    private val onRightClick: (CardOrNoteId) -> Unit = onLongPress,
) : RecyclerView.Adapter<BrowserMultiColumnAdapter.MultiColumnViewHolder>() {
    val fontSizeScalePercent =
        sharedPrefs().getInt("relativeCardBrowserFontSize", DEFAULT_FONT_SIZE_RATIO)

    // Search updates must not change the adapter's rows before RecyclerView is notified.
    private var rows: List<CardOrNoteId> = viewModel.cards.toList()
    private var cachedColumnsSource: List<CardBrowserColumn>? = null
    private var cachedColumnKeys: List<String> = emptyList()
    private var cachedDeckIndex: Int = -1

    private fun syncColumnCache(): List<String> {
        val cols = viewModel.activeColumns
        if (cols !== cachedColumnsSource && cols != cachedColumnsSource) {
            cachedColumnsSource = cols
            cachedColumnKeys = cols.map { it.ankiColumnKey }
            cachedDeckIndex = cachedColumnKeys.indexOf("deck")
        }
        return cachedColumnKeys
    }

    @MainThread
    fun refreshRows() {
        syncColumnCache()
        rows = viewModel.cards.toList()
        notifyDataSetChanged()
    }

    inner class MultiColumnViewHolder(
        private val binding: ItemCardBrowserBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var id: CardOrNoteId? = null

        val columnViews = mutableListOf<TextView>()
        private var columnKeys: List<String> = emptyList()
        private var currentRowSelected: Boolean = false
        private var currentPaneHighlighted: Boolean = false
        private var lastFill = 0
        private var lastStroke = 0
        private var lastStrokeW = -1
        private var lastNight = false

        var numberOfColumns: Int = 0
            set(value) {
                val activeKeys = syncColumnCache()
                if (field == value && columnKeys == activeKeys) return
                field = value
                columnKeys = activeKeys
                binding.rowPrimaryLine.removeAllViews()
                binding.rowSecondaryLine.removeAllViews()
                binding.rowFooterLine.removeAllViews()

                val layoutInflater = LayoutInflater.from(context)
                val deckIndex = cachedDeckIndex
                val dueIndex = activeKeys.indexOf("cardDue").takeIf { it >= 0 }
                val views = mutableListOf<TextView>()
                val secondaryInk = ShareStyleTokens.clTx2(context)
                for (index in 0 until value) {
                    val tv = ViewBrowserColumnCellBinding.inflate(layoutInflater, null, false).root
                    tv.setPaddingRelative(0, 0, 0, 0)
                    when {
                        index == 0 -> {
                            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                            tv.setTypeface(tv.typeface, Typeface.BOLD)
                            tv.setTextColor(ShareStyleTokens.clTx(context))
                            tv.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                            binding.rowPrimaryLine.addView(tv)
                        }
                        index == dueIndex && index != 1 -> {
                            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                            tv.fontFeatureSettings = ShareStyleTokens.FONT_FEATURE_TNUM
                            tv.setTextColor(secondaryInk)
                            tv.gravity = Gravity.END
                            tv.layoutParams =
                                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                                    marginStart = 8.dp.toPx(context)
                                }
                            binding.rowPrimaryLine.addView(tv)
                        }
                        index == deckIndex -> {
                            styleAsDeckChip(tv)
                            binding.rowFooterLine.addView(tv)
                        }
                        index == 1 -> {
                            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                            tv.setTextColor(secondaryInk)
                            tv.layoutParams =
                                LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                            binding.rowSecondaryLine.addView(tv)
                        }
                        else -> {
                            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                            tv.setTextColor(secondaryInk)
                            tv.maxLines = 1
                            tv.ellipsize = TextUtils.TruncateAt.END
                            tv.layoutParams =
                                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                                    if (binding.rowFooterLine.isNotEmpty()) {
                                        marginStart = 8.dp.toPx(context)
                                    }
                                }
                            binding.rowFooterLine.addView(tv)
                        }
                    }
                    tv.setupTextSize()
                    views += tv
                }
                columnViews.replaceWith(views)
                binding.rowSecondaryLine.isVisible = binding.rowSecondaryLine.isNotEmpty()
                binding.rowFooterLine.isVisible = binding.rowFooterLine.isNotEmpty()
            }

        private fun styleAsDeckChip(tv: TextView) {
            val chipBg =
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = ShareStyleTokens.RD_6.dp.toPx(context).toFloat()
                    setColor(ShareStyleTokens.clCard2(context))
                }
            tv.background = chipBg
            tv.setTextColor(ShareStyleTokens.clTx2(context))
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            tv.maxLines = 1
            tv.isSingleLine = true
            tv.ellipsize = TextUtils.TruncateAt.MIDDLE
            val padH = 8.dp.toPx(context)
            val padV = 3.dp.toPx(context)
            tv.setPaddingRelative(padH, padV, padH, padV)
            tv.layoutParams =
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (binding.rowFooterLine.isNotEmpty()) {
                        marginStart = 8.dp.toPx(context)
                    }
                }
        }

        init {
            this.itemView.setOnClickListener {
                id?.let { id ->
                    Timber.d("Tapped: %s", id)
                    onTap(id)
                }
            }
            this.itemView.setOnLongClickListener {
                val id = id ?: return@setOnLongClickListener false
                Timber.d("Long press: %s", id)
                onLongPress(id)
                return@setOnLongClickListener true
            }

            this.itemView.setOnTouchListener { _, event ->
                if (event.action == MotionEvent.ACTION_DOWN &&
                    event.buttonState and MotionEvent.BUTTON_SECONDARY != 0
                ) {
                    return@setOnTouchListener onRightClick()
                }
                return@setOnTouchListener false
            }
            binding.rowSelectedCheckBox.setOnClickListener {
                id?.let { id ->
                    Timber.d("Tapped on checkbox: %s", id)
                    onTap(id)
                }
            }
        }

        private fun onRightClick(): Boolean =
            id?.let {
                Timber.d("Right Click: %s", it)
                onRightClick(it)
                true
            } ?: false

        fun setInMultiSelect(inMultiSelect: Boolean) {
            binding.rowSelectedCheckBox.isVisible = inMultiSelect
        }

        fun setIsSelected(value: RowIsSelected) {
            val changed = currentRowSelected != value || lastStrokeW < 0
            currentRowSelected = value
            binding.rowSelectedCheckBox.isChecked = value
            if (changed) updateCardSurface()
        }

        fun setPaneHighlighted(highlighted: Boolean) {
            if (currentPaneHighlighted == highlighted && lastStrokeW >= 0) return
            currentPaneHighlighted = highlighted
            updateCardSurface()
        }

        fun setSemanticColor(
            @ColorInt semanticColor: Int?,
        ) {
            if (semanticColor == null) {
                binding.rowSemanticStrip.visibility = View.INVISIBLE
            } else {
                binding.rowSemanticStrip.visibility = View.VISIBLE
                binding.rowSemanticStrip.setBackgroundColor(semanticColor)
            }
        }

        private fun updateCardSurface() {
            val highlighted = currentRowSelected || currentPaneHighlighted
            val einkStrokeWidth = ShareStyleTokens.widgetStrokeWidthPx(context)
            val surfaceColor =
                if (highlighted && einkStrokeWidth == 0) ShareStyleTokens.clPriSoft(context) else ShareStyleTokens.clCard(context)
            val strokeColor =
                when {
                    highlighted -> ShareStyleTokens.clPri(context)
                    einkStrokeWidth > 0 -> ShareStyleTokens.widgetStrokeColor(context)
                    else -> ShareStyleTokens.clLn(context)
                }
            val strokeWidth =
                when {
                    highlighted -> if (einkStrokeWidth > 0) einkStrokeWidth * 2 else (1.5f * context.resources.displayMetrics.density).toInt()
                    einkStrokeWidth > 0 -> einkStrokeWidth
                    else -> ShareStyleTokens.bd05Px(context)
                }
            setColorWithCardShape(surfaceColor, strokeColor, strokeWidth)
        }

        private fun setColorWithCardShape(
            @ColorInt fillColor: Int,
            @ColorInt strokeColor: Int,
            strokeWidthPx: Int,
        ) {
            val nightMode = Themes.isNightTheme
            if (itemView.background != null && lastFill == fillColor && lastStroke == strokeColor && lastStrokeW == strokeWidthPx && lastNight == nightMode) return
            lastFill = fillColor; lastStroke = strokeColor; lastStrokeW = strokeWidthPx; lastNight = nightMode
            val pressedColor = if (nightMode) lightenColorAbsolute(fillColor, 0.25f) else darkenColor(fillColor, 0.92f)
            val focusedColor = if (nightMode) lightenColorAbsolute(fillColor, 0.25f) else darkenColor(fillColor, 0.85f)
            val radiusPx = CARD_CORNER_RADIUS_DP.dp.toPx(context).toFloat()

            fun roundedRect(color: Int) =
                GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = radiusPx
                    setColor(color)
                    setStroke(strokeWidthPx, strokeColor)
                }

            val rippleDrawable =
                RippleDrawable(
                    ColorStateList.valueOf(pressedColor),
                    roundedRect(fillColor),
                    roundedRect(0xFFFFFFFF.toInt()),
                )
            val background =
                StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_focused), roundedRect(focusedColor))
                    addState(intArrayOf(), rippleDrawable)
                }
            itemView.background = background
            itemView.clipToOutline = true
        }

        @NeedsTest("17731 - maybe check all activities load in dark mode, at least check this code")
        fun setColor(
            @ColorInt color: Int,
        ) {
            val einkStrokeWidth = ShareStyleTokens.widgetStrokeWidthPx(context)
            val strokeColor =
                if (einkStrokeWidth > 0) ShareStyleTokens.widgetStrokeColor(context) else ShareStyleTokens.clLn(context)
            val strokeWidth = if (einkStrokeWidth > 0) einkStrokeWidth else ShareStyleTokens.bd05Px(context)
            setColorWithCardShape(color, strokeColor, strokeWidth)
        }

        fun setIsTruncated(truncated: Boolean) {
            val deckIndex = cachedDeckIndex
            columnViews.forEachIndexed { index, textView ->
                if (index == deckIndex) {
                    textView.maxLines = 1
                    textView.ellipsize = TextUtils.TruncateAt.MIDDLE
                } else {
                    textView.setIsTruncated(truncated)
                }
            }
        }

        fun setIsDeleted(isDeleted: Boolean) {
            columnViews.forEach { it.setStrikeThrough(isDeleted) }
        }

        private fun TextView.setIsTruncated(isTruncated: Boolean) {
            if (isTruncated) {
                maxLines = LINES_VISIBLE_WHEN_COLLAPSED
                ellipsize = TextUtils.TruncateAt.END
            } else {
                maxLines = Int.MAX_VALUE
                ellipsize = null
            }
        }

        private fun TextView.setStrikeThrough(strikeThrough: Boolean) {
            paintFlags = paintFlags.setBitFlag(Paint.STRIKE_THRU_TEXT_FLAG, enabled = strikeThrough)
        }

        private fun TextView.setupTextSize() {
            if (fontSizeScalePercent != 100) {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, textSize * (fontSizeScalePercent / 100.0f))
            }
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): MultiColumnViewHolder {
        val layoutInflater = LayoutInflater.from(context)
        val binding = ItemCardBrowserBinding.inflate(layoutInflater, parent, false)
        return MultiColumnViewHolder(binding)
    }

    override fun getItemCount(): Int = rows.size

    override fun onBindViewHolder(
        holder: MultiColumnViewHolder,
        position: Int,
    ) {
        val id = rows[position]

        try {
            val (row, isSelected) = viewModel.transformBrowserRow(id)
            syncColumnCache()
            val deckIndex = cachedDeckIndex

            fun renderColumn(columnIndex: Int): String {
                val cleaned =
                    removeSounds(
                        input = row.getCells(columnIndex).text,
                        showMediaFilenames = viewModel.showMediaFilenames,
                    )
                return if (columnIndex == deckIndex) formatDeckDisplayName(cleaned) else cleaned
            }
            holder.numberOfColumns = row.cellsCount

            for (i in 0 until row.cellsCount) {
                holder.columnViews[i].text = renderColumn(i)
            }
            holder.setPaneHighlighted(viewModel.paneRow == id)
            holder.setIsSelected(isSelected)
            holder.setSemanticColor(backendColorToSemanticStripColor(row.color))
            holder.setIsDeleted(false)
        } catch (e: BackendException) {
            holder.columnViews.forEach { it.text = e.localizedMessage }
            holder.setPaneHighlighted(false)
            holder.setIsSelected(false)
            holder.setSemanticColor(null)
            holder.setIsDeleted(true)
        }

        holder.setInMultiSelect(viewModel.isInMultiSelectMode)
        holder.setIsTruncated(viewModel.isTruncated)
        holder.id = id
    }

    @ColorInt
    private fun backendColorToSemanticStripColor(color: Color): Int? =
        when (color) {
            Color.COLOR_FLAG_RED -> context.getColor(Flag.RED.browserColorRes!!)
            Color.COLOR_FLAG_ORANGE -> context.getColor(Flag.ORANGE.browserColorRes!!)
            Color.COLOR_FLAG_GREEN -> context.getColor(Flag.GREEN.browserColorRes!!)
            Color.COLOR_FLAG_BLUE -> context.getColor(Flag.BLUE.browserColorRes!!)
            Color.COLOR_FLAG_PINK -> context.getColor(Flag.PINK.browserColorRes!!)
            Color.COLOR_FLAG_TURQUOISE -> context.getColor(Flag.TURQUOISE.browserColorRes!!)
            Color.COLOR_FLAG_PURPLE -> context.getColor(Flag.PURPLE.browserColorRes!!)
            Color.COLOR_SUSPENDED -> ThemeUtils.getThemeAttrColor(context, CommonR.attr.suspendedColor)
            Color.COLOR_MARKED -> ThemeUtils.getThemeAttrColor(context, CommonR.attr.markedColor)
            Color.COLOR_BURIED -> ThemeUtils.getThemeAttrColor(context, CommonR.attr.buriedColor)
            Color.COLOR_DEFAULT, Color.UNRECOGNIZED -> null
        }

    companion object {
        private val mediaFilenameRegex = Regex("\uD83D\uDD09(.*?)\uD83D\uDD09") // 🔉(.*?)🔉
        private const val CARD_CORNER_RADIUS_DP = ShareStyleTokens.RD_16

        @VisibleForTesting
        fun formatDeckDisplayName(rawDeck: String): String = rawDeck.replace("::", " \u203A ")

        /**
         * Strips instances of '🔉filename.mp3🔉' if [showMediaFilenames] is not set
         */
        @VisibleForTesting
        fun removeSounds(
            input: String,
            showMediaFilenames: Boolean,
        ): String {
            if (showMediaFilenames) return input
            return mediaFilenameRegex.replace(input, "")
        }

        private const val DEFAULT_FONT_SIZE_RATIO = 100

        @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
        const val LINES_VISIBLE_WHEN_COLLAPSED = 3
    }
}
