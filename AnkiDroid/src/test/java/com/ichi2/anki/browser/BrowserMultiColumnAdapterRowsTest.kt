// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import android.annotation.SuppressLint

import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.AnkiDroidApp.Companion.sharedPrefs
import com.ichi2.anki.RobolectricTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test
import org.junit.runner.RunWith
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class BrowserMultiColumnAdapterRowsTest : RobolectricTest() {
    private val browserContext by lazy { ContextThemeWrapper(targetContext, CommonR.style.Theme_AnkiDroid) }

    @Test
    fun `scroll during search refresh does not crash - Issue 17759`() =
        runCardBrowserViewModelTest(notes = 20) {
            val adapter = createAdapterWithSearchResults()
            val recyclerView = adapter.createLaidOutRecyclerView()

            cards.reset()
            recyclerView.scrollBy(0, 200)
        }

    @Test
    fun `clearing search results does not change adapter rows before notification - Issue 17759`() =
        runCardBrowserViewModelTest(notes = 2) {
            val adapter = createAdapterWithSearchResults()
            val originalRows = cards.toList()
            assertThat(originalRows.size, equalTo(2))

            // A search clears the ViewModel before the fragment collects its update flow.
            // RecyclerView can lay out the previous results during that interval.
            cards.reset()

            assertThat(adapter.itemCount, equalTo(originalRows.size))
            val holder = adapter.onCreateViewHolder(FrameLayout(browserContext), 0)
            adapter.onBindViewHolder(holder, 1)
            assertThat(holder.id, equalTo(originalRows[1]))

            val notifiedCounts = adapter.recordNotifiedItemCounts()
            adapter.refreshRows()
            assertThat(adapter.itemCount, equalTo(0))
            assertThat(notifiedCounts, equalTo(listOf(0)))

            cards.replaceWith(cardsOrNotes, originalRows.reversed())
            assertThat(adapter.itemCount, equalTo(0))
            adapter.refreshRows()
            assertThat(notifiedCounts, equalTo(listOf(0, 2)))
            adapter.onBindViewHolder(holder, 0)
            assertThat(holder.id, equalTo(originalRows[1]))
        }

    @Test
    fun `all columns respect relativeCardBrowserFontSize preference`() =
        runCardBrowserViewModelTest(notes = 1) {
            sharedPrefs().edit { putInt("relativeCardBrowserFontSize", 150) }
            try {
                val adapter = createAdapterWithSearchResults()
                val holder = adapter.onCreateViewHolder(FrameLayout(browserContext), 0)
                adapter.onBindViewHolder(holder, 0)
                val dm = browserContext.resources.displayMetrics
                val expectedCol0 = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, dm) * 1.5f
                val expectedCol1 = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 13f, dm) * 1.5f
                assertThat(holder.columnViews.size >= 2, equalTo(true))
                assertThat(kotlin.math.abs(holder.columnViews[0].textSize - expectedCol0) < 1f, equalTo(true))
                assertThat(kotlin.math.abs(holder.columnViews[1].textSize - expectedCol1) < 1f, equalTo(true))
            } finally {
                sharedPrefs().edit { remove("relativeCardBrowserFontSize") }
            }
        }

    @Test
    @SuppressLint("NewApi")
    fun `eink highlighted row preserves readable contrast between card fill and text`() =
        runCardBrowserViewModelTest(notes = 1) {
            val einkContext = ContextThemeWrapper(targetContext, CommonR.style.Theme_AnkiDroid_Eink)
            launchSearchForCards()
            searchJob?.join()
            val adapter = BrowserMultiColumnAdapter(einkContext, this, onLongPress = {}, onTap = {})
            val holder = adapter.onCreateViewHolder(FrameLayout(einkContext), 0)
            adapter.onBindViewHolder(holder, 0)
            holder.setIsSelected(true)
            val sld = holder.itemView.background as StateListDrawable
            val ripple = sld.getStateDrawable(1) as RippleDrawable
            val fill = (ripple.getDrawable(0) as GradientDrawable).color!!.defaultColor
            val textColor = holder.columnViews[0].currentTextColor
            assertThat(ColorUtils.calculateContrast(textColor, fill) >= 4.5, equalTo(true))
        }

    private suspend fun CardBrowserViewModel.createAdapterWithSearchResults(): BrowserMultiColumnAdapter {
        launchSearchForCards()
        searchJob?.join()
        return BrowserMultiColumnAdapter(browserContext, this, onLongPress = {}, onTap = {})
    }

    private fun BrowserMultiColumnAdapter.createLaidOutRecyclerView(): RecyclerView =
        RecyclerView(browserContext).apply {
            layoutManager = LinearLayoutManager(browserContext)
            adapter = this@createLaidOutRecyclerView
            measure(
                MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(200, MeasureSpec.EXACTLY),
            )
            layout(0, 0, 1080, 200)
        }

    private fun BrowserMultiColumnAdapter.recordNotifiedItemCounts(): List<Int> {
        val counts = mutableListOf<Int>()
        registerAdapterDataObserver(
            object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() {
                    counts.add(itemCount)
                }
            },
        )
        return counts
    }
}
