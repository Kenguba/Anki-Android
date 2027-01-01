// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import com.google.android.material.color.MaterialColors
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bytehamster.lib.preferencesearch.SearchPreference
import com.ichi2.anki.common.android.R as CommonR
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.ui.topbar.MyTopAppBarView

/**
 * Renders grouped rounded-card surfaces (24dp corner radius) with 0.5dp inset hairline dividers
 * for [HeaderFragment]'s categorized settings list, while keeping [SearchPreference] as an
 * independent full-width pill and merging [AccountHeaderPreference] into the top card.
 */
class SettingsGroupedCardDecoration(
    private val context: Context,
    private val firstCategoryTopDp: Int? = null,
    private val categoryGapDp: Int? = null,
    private val categoryBottomDp: Int? = null,
    private val showFragmentChevron: Boolean = false,
) : RecyclerView.ItemDecoration() {
    private fun Int.px() = dp.toPx(context)

    private val sideMarginPx = ShareStyleTokens.PD_16.px()
    // Net sp24 visual group gap = 24dp minus PreferenceCategory built-in ~16dp top padding
    private val sp8Px = ShareStyleTokens.SP_8.px()
    private val spBarPx = ShareStyleTokens.SP_BAR.px()
    private val sp4Px = ShareStyleTokens.SP_4.px()
    private val cardRadiusPx = ShareStyleTokens.RD_24.px().toFloat()
    private val iconInsetPx = 56.px()
    private val chevronSizePx = 20.px()
    private val chevronDrawable by lazy {
        ContextCompat.getDrawable(context, CommonR.drawable.ic_chevron_right)?.mutate()?.apply {
            setTint(ShareStyleTokens.clTx2(context))
        }
    }

    internal fun dividerInset(hasIcon: Boolean) = if (hasIcon) iconInsetPx else sideMarginPx

    private val widgetStrokeWidthPx = ShareStyleTokens.widgetStrokeWidthPx(context)
    private val widgetStrokeColor = ShareStyleTokens.widgetStrokeColor(context)
    private val dividerPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ShareStyleTokens.clLn(context)
            strokeWidth = ShareStyleTokens.bd05Px(context).toFloat()
        }

    private fun isCardRow(adapter: PreferenceGroupAdapter, pos: Int): Boolean {
        if (pos < 0 || pos >= adapter.itemCount) return false
        val pref = adapter.getItem(pos) ?: return false
        return pref !is PreferenceCategory && pref !is SearchPreference
    }

    private fun clearVerticalInsets(v: View) {
        v.minimumHeight = 0
        if (v.paddingTop != 0 || v.paddingBottom != 0) {
            v.setPadding(v.paddingLeft, 0, v.paddingRight, 0)
        }
        (v.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            if (lp.topMargin != 0 || lp.bottomMargin != 0) {
                lp.topMargin = 0
                lp.bottomMargin = 0
                v.layoutParams = lp
            }
        }
    }

    private class CardRipple(val k: Int, c: ColorStateList, b: Drawable, m: Drawable) : RippleDrawable(c, b, m)
    private val shapes = java.util.WeakHashMap<View, CardRipple>()

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return
        val pos = parent.getChildAdapterPosition(view)
        if (pos == RecyclerView.NO_POSITION) return
        when (adapter.getItem(pos) ?: return) {
            is SearchPreference -> {
                outRect.set(sideMarginPx, spBarPx, sideMarginPx, sp4Px)
                view.background = null
                shapes.remove(view)
                MyTopAppBarView.alignSearchField(view, com.bytehamster.lib.preferencesearch.R.id.search)
            }
            is PreferenceCategory -> {
                shapes.remove(view)
                if (firstCategoryTopDp != null || categoryGapDp != null || categoryBottomDp != null) {
                    val isFirst = (0 until pos).none { adapter.getItem(it) is PreferenceCategory }
                    val topPx = (if (isFirst) (firstCategoryTopDp ?: ShareStyleTokens.SP_8) else (categoryGapDp ?: ShareStyleTokens.SP_8)).px()
                    val botPx = (categoryBottomDp ?: 0).px()
                    clearVerticalInsets(view)
                    // AndroidX preference_category_material nests @android:id/title inside an intermediate
                    // RelativeLayout with 16dp paddingTop and 8dp paddingBottom; walk up to clear all wrappers.
                    var cur: View? = view.findViewById(android.R.id.title)
                    while (cur != null && cur !== view) {
                        clearVerticalInsets(cur)
                        cur = cur.parent as? View
                    }
                    outRect.set(sideMarginPx, topPx, sideMarginPx, botPx)
                } else {
                    outRect.set(sideMarginPx, sp8Px, sideMarginPx, 0)
                }
            }
            else -> {
                val topMargin = if (pos > 0 && adapter.getItem(pos - 1) is SearchPreference) sp8Px else 0
                outRect.set(sideMarginPx, topMargin, sideMarginPx, 0)
                val topR = if (isCardRow(adapter, pos - 1)) 0f else cardRadiusPx
                val botR = if (isCardRow(adapter, pos + 1)) 0f else cardRadiusPx
                val k = (if (topR > 0f) 1 else 0) or (if (botR > 0f) 2 else 0) or (widgetStrokeWidthPx shl 2)
                view.clipToOutline = topR > 0f || botR > 0f
                if ((view.background as? CardRipple)?.k == k) return
                shapes[view]?.takeIf { it.k == k }?.let { view.background = it; return }
                val radii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                fun rect(c: Int) = GradientDrawable().apply { cornerRadii = radii; setColor(c) }
                val card = rect(ShareStyleTokens.clCard(context)).apply {
                    if (widgetStrokeWidthPx > 0) setStroke(widgetStrokeWidthPx, widgetStrokeColor)
                }
                val rc = MaterialColors.getColor(context, android.R.attr.colorControlHighlight, 0x1F000000)
                view.background = CardRipple(k, ColorStateList.valueOf(rc), card, rect(-1)).also { shapes[view] = it }
            }
        }
    }

    override fun onDrawOver(
        c: Canvas,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val pos = parent.getChildAdapterPosition(child)
            if (pos == RecyclerView.NO_POSITION) continue
            if (isCardRow(adapter, pos) && isCardRow(adapter, pos + 1)) {
                val y = child.bottom.toFloat()
                val startX = (child.left + dividerInset(adapter.getItem(pos)?.icon != null || adapter.getItem(pos + 1)?.icon != null)).toFloat()
                val endX = (child.right - sideMarginPx).toFloat()
                if (endX > startX) c.drawLine(startX, y, endX, y, dividerPaint)
            }
            if (showFragmentChevron && isCardRow(adapter, pos) && adapter.getItem(pos)?.fragment != null) {
                chevronDrawable?.let { d ->
                    val r = child.right - sideMarginPx
                    val t = (child.top + child.bottom - chevronSizePx) / 2
                    d.setBounds(r - chevronSizePx, t, r, t + chevronSizePx)
                    d.draw(c)
                }
            }
        }
    }
}
