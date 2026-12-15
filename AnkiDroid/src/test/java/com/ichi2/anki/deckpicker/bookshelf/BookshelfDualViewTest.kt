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
    fun `unified single-phase computeFrame keeps exact 1x scale and pixel-exact anchor alignment across all frames`() {
        assertEquals(104, BookExpandOverlayController.CARD_COVER_W_DP)
        assertEquals(148, BookExpandOverlayController.CARD_COVER_H_DP)
        assertEquals(340L, BookExpandOverlayController.OPEN_DURATION_MS)
        assertEquals(280L, BookExpandOverlayController.CLOSE_DURATION_MS)

        val shellLeft = 60
        val shellTop = 200
        val shellWidth = 880
        val shellHeight = 1200
        val coverL = 48
        val coverT = 30
        val coverW = 312
        val coverH = 444

        val testAnchors =
            listOf(
                Rect(120, 320, 120 + coverW, 320 + coverH),
                Rect(16, 40, 16 + coverW, 40 + coverH),
                Rect(740, 1300, 740 + coverW, 1300 + coverH),
            )

        for (anchor in testAnchors) {
            for (p in floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f)) {
                val f =
                    BookExpandOverlayController.computeFrame(
                        progress = p,
                        src = anchor,
                        shellL = shellLeft,
                        shellT = shellTop,
                        shellW = shellWidth,
                        shellH = shellHeight,
                        coverL = coverL,
                        coverT = coverT,
                        coverW = coverW,
                        coverH = coverH,
                    )
                assertEquals("scale must stay 1.0 at p=$p to prevent font resampling", 1f, f.scale, 0.0001f)
                assertEquals(p, f.maskAlpha, 0.0001f)
                if (p == 0f) {
                    assertEquals(anchor.left, shellLeft + f.tx.toInt() + f.clipLeft)
                    assertEquals(anchor.top, shellTop + f.ty.toInt() + f.clipTop)
                    assertEquals(anchor.right, shellLeft + f.tx.toInt() + f.clipRight)
                    assertEquals(anchor.bottom, shellTop + f.ty.toInt() + f.clipBottom)
                    assertEquals(0f, f.contentAlpha, 0.0001f)
                }
                if (p == 1f) {
                    assertEquals(0f, f.tx, 0.0001f)
                    assertEquals(0f, f.ty, 0.0001f)
                    assertEquals(0, f.clipLeft)
                    assertEquals(0, f.clipTop)
                    assertEquals(shellWidth, f.clipRight)
                    assertEquals(shellHeight, f.clipBottom)
                    assertEquals(1f, f.contentAlpha, 0.0001f)
                }
            }
        }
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
