// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.View
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroupAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bytehamster.lib.preferencesearch.SearchPreference
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens

/**
 * Renders grouped rounded-card surfaces (24dp corner radius) with 0.5dp inset hairline dividers
 * for [HeaderFragment]'s categorized settings list, while keeping [SearchPreference] as an
 * independent full-width pill and [AccountHeaderPreference] as its own 28dp identity card.
 */
class SettingsGroupedCardDecoration(
    private val context: Context,
) : RecyclerView.ItemDecoration() {
    private val sideMarginPx = 16.dp.toPx(context)
    private val groupTopGapPx = 12.dp.toPx(context)
    private val cardRadiusPx = 24.dp.toPx(context).toFloat()
    private val searchPillRadiusPx = 24.dp.toPx(context).toFloat()
    private val dividerInsetStartPx = 56.dp.toPx(context)
    private val dividerInsetEndPx = 16.dp.toPx(context)
    private val dividerPaint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeWidth = (0.5f * context.resources.displayMetrics.density).coerceAtLeast(1f)
        }

    private fun isCardRow(adapter: PreferenceGroupAdapter, pos: Int): Boolean {
        if (pos < 0 || pos >= adapter.itemCount) return false
        val pref = adapter.getItem(pos) ?: return false
        return pref !is PreferenceCategory && pref !is SearchPreference && pref !is AccountHeaderPreference
    }

    override fun getItemOffsets(
        outRect: Rect,
        view: View,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return
        val pos = parent.getChildAdapterPosition(view)
        if (pos == RecyclerView.NO_POSITION) return
        val pref = adapter.getItem(pos) ?: return
        when (pref) {
            is SearchPreference -> {
                outRect.set(sideMarginPx, 8.dp.toPx(context), sideMarginPx, 4.dp.toPx(context))
                view.background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadius = searchPillRadiusPx
                        setColor(MyTopAppBarTokens.cardSurface())
                    }
            }
            is AccountHeaderPreference -> {
                outRect.set(sideMarginPx, 8.dp.toPx(context), sideMarginPx, 12.dp.toPx(context))
            }
            is PreferenceCategory -> {
                outRect.set(sideMarginPx, groupTopGapPx, sideMarginPx, 0)
            }
            else -> {
                outRect.set(sideMarginPx, 0, sideMarginPx, 0)
                val prevInGroup = isCardRow(adapter, pos - 1)
                val nextInGroup = isCardRow(adapter, pos + 1)
                val topR = if (!prevInGroup) cardRadiusPx else 0f
                val botR = if (!nextInGroup) cardRadiusPx else 0f
                view.background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.RECTANGLE
                        cornerRadii = floatArrayOf(topR, topR, topR, topR, botR, botR, botR, botR)
                        setColor(MyTopAppBarTokens.cardSurface())
                    }
            }
        }
    }

    override fun onDrawOver(
        c: Canvas,
        parent: RecyclerView,
        state: RecyclerView.State,
    ) {
        val adapter = parent.adapter as? PreferenceGroupAdapter ?: return
        dividerPaint.color = MyTopAppBarTokens.divider()
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            val pos = parent.getChildAdapterPosition(child)
            if (pos == RecyclerView.NO_POSITION) continue
            if (isCardRow(adapter, pos) && isCardRow(adapter, pos + 1)) {
                val y = child.bottom.toFloat()
                val startX = (child.left + dividerInsetStartPx).toFloat()
                val endX = (child.right - dividerInsetEndPx).toFloat()
                if (endX > startX) {
                    c.drawLine(startX, y, endX, y, dividerPaint)
                }
            }
        }
    }
}
