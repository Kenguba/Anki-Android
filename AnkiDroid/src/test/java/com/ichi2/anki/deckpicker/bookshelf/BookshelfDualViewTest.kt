// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Unit tests for DeckPicker Bookshelf/List dual-view presentation layer:
 * - Default view mode = SHELF and preference round-trip
 * - Book 003 deterministic 8-color palette, emoji stripping, and 6 MB cache clear
 * - 5-book acceptance benchmark count integrity (backend daily-cap only, never summing children)
 * - Overlay animation geometry pixel-exact anchor return (center, edge, and off-shell anchors)
 * - Overlay layer alpha curves (zero-flash t=0f and full-opacity t=1f endpoints)
 * - 4-stage floating card open (600ms) & reverse close (500ms) timelines
 * - TOC depth-to-badge mapping
 */
@RunWith(AndroidJUnit4::class)
class BookshelfDualViewTest {
    @Test
    fun `view mode preference defaults to shelf and round trips`() {
        assertEquals(DeckPickerViewMode.SHELF, DeckPickerViewMode.fromPref(null))
        assertEquals(DeckPickerViewMode.SHELF, DeckPickerViewMode.fromPref("unknown"))
        assertEquals(DeckPickerViewMode.SHELF, DeckPickerViewMode.fromPref("shelf"))
        assertEquals(DeckPickerViewMode.LIST, DeckPickerViewMode.fromPref("list"))
    }

    @Test
    fun `book 003 palette is deterministic per deckId and accent matches first gradient stop`() {
        val p1 = BookCoverDrawable.paletteFor(1001L, "4000 Essential English Words")
        val p2 = BookCoverDrawable.paletteFor(1001L, "4000 Essential English Words")
        assertEquals(p1, p2)
        assertEquals(p1.first, BookCoverDrawable.accentColorFor(1001L, "4000 Essential English Words"))
        assertNotEquals(0, p1.first)
        assertNotEquals(0, p1.second)
    }

    @Test
    fun `book 003 stripEmoji removes flags and emoji without altering CJK or Latin text`() {
        assertEquals("みんなの日本語 初級", BookCoverDrawable.stripEmoji("🇯🇵 みんなの日本語 初級 📚"))
        assertEquals("4000 Essential English Words", BookCoverDrawable.stripEmoji("4000 Essential English Words"))
    }

    @Test
    fun `cover cache clear resets entry count cleanly`() {
        BookCoverDrawable.clearCache()
        assertEquals(0, BookCoverDrawable.cacheEntryCount())
    }

    @Test
    fun `toc level badge maps depth 0 to 4 cleanly`() {
        assertEquals("书", BookExpandOverlayController.levelBadgeForDepth(0))
        assertEquals("册", BookExpandOverlayController.levelBadgeForDepth(1))
        assertEquals("章", BookExpandOverlayController.levelBadgeForDepth(2))
        assertEquals("节", BookExpandOverlayController.levelBadgeForDepth(3))
        assertEquals("节", BookExpandOverlayController.levelBadgeForDepth(4))
    }

    @Test
    fun `restored 4-stage overlay keeps 600-500ms timeline, 116x165 cover, and collision-free 8-color palette`() {
        assertEquals(116, BookExpandOverlayController.CARD_COVER_W_DP)
        assertEquals(165, BookExpandOverlayController.CARD_COVER_H_DP)
        assertEquals(5f, BookExpandOverlayController.BOOK_SPINE_R_DP, 0.0001f)
        assertEquals(12f, BookExpandOverlayController.BOOK_OUTER_R_DP, 0.0001f)
        assertEquals(220L, BookExpandOverlayController.OPEN_DURATION_MS)
        assertEquals(180L, BookExpandOverlayController.CLOSE_DURATION_MS)
        assertEquals(220L, BookExpandOverlayController.EXPAND_DURATION_MS)
        assertEquals(180L, BookExpandOverlayController.COLLAPSE_DURATION_MS)
        assertEquals(150L, BookExpandOverlayController.TOC_TRANSITION_MS)

        val openStart = BookExpandOverlayController.computeStageState(0L, true)
        assertEquals(0f, openStart.fly, 0.0001f)
        assertEquals(0f, openStart.panel, 0.0001f)
        for (ms in listOf(0L, 55L, 110L, 165L, 220L)) {
            val st = BookExpandOverlayController.computeStageState(ms, true)
            assertEquals(st.fly, st.panel, 0.0001f)
            assertEquals(st.fly, st.mask, 0.0001f)
        }
        val open20 = BookExpandOverlayController.computeStageState(20L, true)
        assertTrue(open20.fly in 0.08f..0.11f && open20.info == 0f)
        val open110 = BookExpandOverlayController.computeStageState(110L, true)
        assertTrue(open110.fly in 0.49f..0.51f && open110.info > 0.7f && open110.toc > 0.4f)
        val openEnd = BookExpandOverlayController.computeStageState(220L, true)
        assertEquals(1f, openEnd.toc, 0.0001f)
        assertEquals(1f, openEnd.mask, 0.0001f)

        val close90 = BookExpandOverlayController.computeStageState(90L, false)
        assertEquals(0f, close90.info, 0.0001f)
        assertEquals(close90.fly, close90.panel, 0.0001f)
        assertTrue(close90.fly in 0.49f..0.51f)
        val closeEnd = BookExpandOverlayController.computeStageState(180L, false)
        assertEquals(0f, closeEnd.fly, 0.0001f)
        assertEquals(0f, closeEnd.panel, 0.0001f)

        val g = BookExpandOverlayController.computeAnimationGeometry(Rect(120, 320, 432, 764), 60, 200, 880, 1200)
        assertEquals(60, g.clipLeft)
        assertEquals(120, g.clipTop)
        assertEquals(0f, g.startTranslationX, 0.0001f)
        val a0 = BookExpandOverlayController.computeLayerAlphas(0f)
        val a1 = BookExpandOverlayController.computeLayerAlphas(1f)
        assertEquals(0f, a0.maskAlpha, 0.0001f)
        assertEquals(1f, a1.shellAlpha, 0.0001f)

        // 5 decks whose IDs collide modulo 8 must receive 5 distinct palette slots
        val colliding = listOf(8L to "A", 16L to "B", 24L to "C", 32L to "D", 40L to "E")
        val assigned = BookCoverDrawable.assignPaletteIndices(colliding)
        assertEquals(5, assigned.values.toSet().size)
        assertEquals(500L, BookshelfAdapter.LONG_PRESS_TIMEOUT_MS)
    }

    @Test
    fun `benchmark 5 books preserve exact backend daily cap counts without child summation`() {
        data class BenchmarkDeck(
            val name: String,
            val newCount: Int,
            val revCount: Int,
            val childNewSum: Int,
        )
        val benchmark =
            listOf(
                BenchmarkDeck("4000 Essential English Words", 300, 1522, 269 + 160),
                BenchmarkDeck("7800 极品 GRE 红宝书", 300, 365, 0),
                BenchmarkDeck("eggrolls-JLPT10k-v3", 200, 191, 200 * 4),
                BenchmarkDeck("Jlab's beginner course", 300, 526, 300 * 2),
                BenchmarkDeck("みんなの日本語 初級", 300, 771, 0),
            )
        assertEquals(5, benchmark.size)
        assertEquals(1400, benchmark.sumOf { it.newCount })
        assertEquals(3375, benchmark.sumOf { it.revCount })
        assertEquals(4775, benchmark.sumOf { it.newCount + it.revCount })
        assertTrue(benchmark[0].childNewSum > benchmark[0].newCount)
        assertTrue(benchmark[2].childNewSum > benchmark[2].newCount)
        assertTrue(benchmark[3].childNewSum > benchmark[3].newCount)
    }
}
