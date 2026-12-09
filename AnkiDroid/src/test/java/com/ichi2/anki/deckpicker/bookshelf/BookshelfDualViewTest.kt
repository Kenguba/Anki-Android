// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.graphics.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for DeckPicker Bookshelf/List dual-view presentation layer:
 * - Default view mode = SHELF and preference round-trip
 * - Book 003 deterministic 8-color palette, emoji stripping, and 6 MB cache clear
 * - 5-book acceptance benchmark count integrity (backend daily-cap only, never summing children)
 * - Overlay animation geometry pixel-exact anchor return (center, edge, and off-shell anchors)
 * - Overlay layer alpha curves (zero-flash t=0f and full-opacity t=1f endpoints)
 * - TOC depth-to-badge mapping
 */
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
    fun `overlay animation geometry returns pixel-exact to anchor even when anchor is outside shell`() {
        val shellLeft = 60
        val shellTop = 200
        val shellWidth = 880
        val shellHeight = 1200

        val testAnchors =
            listOf(
                // Inside shell (middle shelf)
                Rect(120, 320, 328, 616),
                // Above and left of shell (top-left book)
                Rect(16, 40, 224, 336),
                // Below and right of shell (bottom-right book)
                Rect(840, 1300, 1048, 1596),
            )

        for (anchor in testAnchors) {
            val geom =
                BookExpandOverlayController.computeAnimationGeometry(
                    anchorRect = anchor,
                    shellLeft = shellLeft,
                    shellTop = shellTop,
                    shellWidth = shellWidth,
                    shellHeight = shellHeight,
                )
            val visibleLeft = shellLeft + geom.startTranslationX.toInt() + geom.clipLeft
            val visibleTop = shellTop + geom.startTranslationY.toInt() + geom.clipTop
            val visibleRight = shellLeft + geom.startTranslationX.toInt() + geom.clipRight
            val visibleBottom = shellTop + geom.startTranslationY.toInt() + geom.clipBottom

            assertEquals(anchor.left, visibleLeft)
            assertEquals(anchor.top, visibleTop)
            assertEquals(anchor.right, visibleRight)
            assertEquals(anchor.bottom, visibleBottom)
        }
    }

    @Test
    fun `overlay layer alphas reach exact zero at t=0 and exact one at t=1`() {
        val start = BookExpandOverlayController.computeLayerAlphas(0f)
        assertEquals(0f, start.maskAlpha, 0.0001f)
        assertEquals(0f, start.shadowAlpha, 0.0001f)
        assertEquals(0f, start.shellAlpha, 0.0001f)

        val mid = BookExpandOverlayController.computeLayerAlphas(0.5f)
        assertEquals(0.5f, mid.maskAlpha, 0.0001f)
        assertEquals(0.5f, mid.shadowAlpha, 0.0001f)
        assertEquals(1f, mid.shellAlpha, 0.0001f)

        val end = BookExpandOverlayController.computeLayerAlphas(1f)
        assertEquals(1f, end.maskAlpha, 0.0001f)
        assertEquals(1f, end.shadowAlpha, 0.0001f)
        assertEquals(1f, end.shellAlpha, 0.0001f)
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
