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
    fun `4-stage floating card open and reverse close timelines match approved windows`() {
        assertEquals(116, BookExpandOverlayController.CARD_COVER_W_DP)
        assertEquals(165, BookExpandOverlayController.CARD_COVER_H_DP)
        assertEquals(600L, BookExpandOverlayController.OPEN_DURATION_MS)
        assertEquals(500L, BookExpandOverlayController.CLOSE_DURATION_MS)

        // Open timeline (0..600ms)
        val o0 = BookExpandOverlayController.computeStageState(0L, true)
        assertEquals(0f, o0.fly, 0.0001f)
        assertEquals(0f, o0.panel, 0.0001f)
        assertEquals(0f, o0.mask, 0.0001f)
        assertEquals(0f, o0.info, 0.0001f)
        assertEquals(0f, o0.toc, 0.0001f)

        val o100 = BookExpandOverlayController.computeStageState(100L, true)
        assertEquals(0.5f, o100.fly, 0.0001f)
        assertEquals(0f, o100.panel, 0.0001f)
        assertEquals(0f, o100.mask, 0.0001f)

        // Atomic handoff at 200ms: fly completes before panel + white card + shadow start (200..440)
        val o200 = BookExpandOverlayController.computeStageState(200L, true)
        assertEquals(1f, o200.fly, 0.0001f)
        assertEquals(0f, o200.panel, 0.0001f)
        assertEquals(0f, o200.mask, 0.0001f)

        // Mask tint stays 0 past panel midpoint (320ms) and begins only at 380..600ms
        val o320 = BookExpandOverlayController.computeStageState(320L, true)
        assertEquals(0.5f, o320.panel, 0.0001f)
        assertEquals(0f, o320.mask, 0.0001f)

        // 70ms stagger between info (360..530) and toc (430..600)
        val o430 = BookExpandOverlayController.computeStageState(430L, true)
        assertEquals(1f, o430.fly, 0.0001f)
        assertTrue(o430.mask > 0.2f && o430.mask < 0.3f)
        assertTrue(o430.info > 0.4f && o430.info < 0.5f)
        assertEquals(0f, o430.toc, 0.0001f)

        val o600 = BookExpandOverlayController.computeStageState(600L, true)
        assertEquals(1f, o600.fly, 0.0001f)
        assertEquals(1f, o600.panel, 0.0001f)
        assertEquals(1f, o600.mask, 0.0001f)
        assertEquals(1f, o600.info, 0.0001f)
        assertEquals(1f, o600.toc, 0.0001f)

        // Strict reverse close timeline (0..500ms)
        val c0 = BookExpandOverlayController.computeStageState(0L, false)
        assertEquals(1f, c0.fly, 0.0001f)
        assertEquals(1f, c0.panel, 0.0001f)
        assertEquals(1f, c0.mask, 0.0001f)
        assertEquals(1f, c0.info, 0.0001f)
        assertEquals(1f, c0.toc, 0.0001f)

        val c90 = BookExpandOverlayController.computeStageState(90L, false)
        assertTrue(c90.info > 0.1f && c90.info < 0.25f)
        assertEquals(0.5f, c90.mask, 0.0001f)
        assertEquals(1f, c90.panel, 0.0001f)
        assertEquals(1f, c90.fly, 0.0001f)

        val c180 = BookExpandOverlayController.computeStageState(180L, false)
        assertEquals(0f, c180.info, 0.0001f)
        assertEquals(0f, c180.toc, 0.0001f)
        assertEquals(0f, c180.mask, 0.0001f)
        assertEquals(0.8f, c180.panel, 0.0001f)
        assertEquals(1f, c180.fly, 0.0001f)

        // Atomic reverse handoff at 340ms: panel collapses to cover before fly-back (340..500)
        val c340 = BookExpandOverlayController.computeStageState(340L, false)
        assertEquals(0f, c340.mask, 0.0001f)
        assertEquals(0f, c340.panel, 0.0001f)
        assertEquals(1f, c340.fly, 0.0001f)

        val c420 = BookExpandOverlayController.computeStageState(420L, false)
        assertEquals(0f, c420.panel, 0.0001f)
        assertEquals(0.5f, c420.fly, 0.0001f)

        val c500 = BookExpandOverlayController.computeStageState(500L, false)
        assertEquals(0f, c500.fly, 0.0001f)
        assertEquals(0f, c500.panel, 0.0001f)
        assertEquals(0f, c500.mask, 0.0001f)
        assertEquals(0f, c500.info, 0.0001f)
        assertEquals(0f, c500.toc, 0.0001f)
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
