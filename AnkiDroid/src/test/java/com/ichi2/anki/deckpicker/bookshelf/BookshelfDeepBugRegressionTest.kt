// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import anki.decks.deckTreeNode
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.deckpicker.DisplayDeckNode
import com.ichi2.anki.libanki.sched.DeckNode
import com.ichi2.anki.setIntroductionSlidesShown
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class BookshelfDeepBugRegressionTest : RobolectricTest() {
    private fun makeNode(
        name: String,
        deckId: Long,
        level: Int,
        children: List<DeckNode> = emptyList(),
        newCount: Int = 10,
    ): DeckNode {
        val treeNode =
            deckTreeNode {
                this.name = name
                this.deckId = deckId
                this.level = level
                this.collapsed = false
                children.forEach { this.children.add(it.node) }
                this.newCount = newCount
                this.learnCount = 0
                this.reviewCount = 0
                this.filtered = false
            }
        return DeckNode(treeNode, name)
    }

    @Test
    fun `bookshelf diff detects subdeck changes when top-level DisplayDeckNode fields match`() {
        var tappedChildrenCount = -1
        val adapter =
            BookshelfAdapter(
                ctx = targetContext,
                isNight = false,
                onSingleTap = { node, _ -> tappedChildrenCount = node.deckNode.children.size },
                onDoubleTap = { _, _ -> },
                onLongPress = {},
            )
        val rv =
            RecyclerView(targetContext).apply {
                layoutManager = LinearLayoutManager(targetContext)
                this.adapter = adapter
            }

        val child1 = makeNode("Unit 1", 2L, 2)
        val child2 = makeNode("Unit 2", 3L, 2)
        val v1 = makeNode("English", 1L, 1, children = listOf(child1), newCount = 10)
        val v2 = makeNode("English", 1L, 1, children = listOf(child1, child2), newCount = 10)
        val d1 = DisplayDeckNode.from(v1, matchesSearchOrChild = true, selectedDeckId = 1L)
        val d2 = DisplayDeckNode.from(v2, matchesSearchOrChild = true, selectedDeckId = 1L)
        assertEquals(d1, d2)

        fun layoutRv() {
            rv.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY))
            rv.layout(0, 0, 1080, 1080)
        }
        adapter.submitDecks(listOf(d1))
        advanceRobolectricLooperUntil { adapter.currentList.firstOrNull()?.books?.firstOrNull()?.deckNode?.children?.size == 1 }
        layoutRv()

        adapter.submitDecks(listOf(d2))
        advanceRobolectricLooperUntil { adapter.currentList.firstOrNull()?.books?.firstOrNull()?.deckNode?.children?.size == 2 }
        layoutRv()

        val shelfRv = rv.getChildAt(0).findViewById<RecyclerView>(com.ichi2.anki.R.id.shelf_books_recycler)
        @Suppress("UNCHECKED_CAST")
        val rowAdapter = shelfRv.adapter as ListAdapter<DisplayDeckNode, *>
        advanceRobolectricLooperUntil { rowAdapter.currentList.firstOrNull()?.deckNode?.children?.size == 2 }
        layoutRv()
        shelfRv.getChildAt(0).performClick()
        ShadowLooper.idleMainLooper(BookshelfAdapter.DOUBLE_TAP_WINDOW_MS + 50L, TimeUnit.MILLISECONDS)
        assertEquals(2, tappedChildrenCount)
    }

    @Test
    fun `overlay floating card uses parent size when host is initially GONE and refreshes on tree update`() {
        val parent = FrameLayout(targetContext)
        val host = FrameLayout(targetContext).apply { visibility = View.GONE }
        val anchor = View(targetContext)
        parent.addView(anchor, FrameLayout.LayoutParams(200, 280))
        parent.addView(host, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        parent.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        parent.layout(0, 0, 1080, 2200)
        assertEquals(0, host.width)

        val controller =
            BookExpandOverlayController(
                host = host,
                isNight = false,
                animOn = { false },
                onStudy = {},
                onLongPress = {},
                onActiveChanged = {},
            )
        val sub1 = makeNode("Chapter 1", 20L, 2)
        val book1 = makeNode("Book A", 10L, 1, children = listOf(sub1))
        val root1 = makeNode("", 0L, 0, children = listOf(book1))

        controller.showFloatingCard(book1, anchor)
        val shadowLayer = host.getChildAt(1)
        val shell = host.getChildAt(2) as LinearLayout
        assertEquals((1080 * 0.88f).toInt(), shell.layoutParams.width)
        assertEquals((2200 * 0.68f).toInt(), shell.layoutParams.height)
        assertTrue(controller.isOpen)
        assertTrue(shadowLayer.isVisible)
        assertTrue(shadowLayer.elevation > 0f)
        assertTrue(shell.z > shadowLayer.z)
        assertNull(shell.outlineProvider)

        val bookRenamed = makeNode("Book A (Updated)", 10L, 1, children = emptyList())
        val root2 = makeNode("", 0L, 0, children = listOf(bookRenamed))
        controller.refresh(root2)
        val titles = mutableListOf<String>()

        fun collectText(v: View) {
            if (v is TextView) titles += v.text.toString()
            if (v is android.view.ViewGroup) for (i in 0 until v.childCount) collectText(v.getChildAt(i))
        }
        collectText(shell)
        assertTrue(titles.contains("Book A (Updated)"))

        controller.showFullPage(book1, anchor)
        assertFalse(shadowLayer.isVisible)
        assertEquals(0f, shadowLayer.z, 0f)
        assertEquals(0f, shell.z, 0f)

        val emptyRoot = makeNode("", 0L, 0, children = emptyList())
        controller.refresh(emptyRoot)
        assertFalse(controller.isOpen)
        assertFalse(host.isVisible)
    }

    @Test
    fun `floating card 4-stage flight uses 116x165 cover, index-3 flying layer, restores anchor alpha, and isolates fullPage`() {
        val act = Robolectric.buildActivity(FragmentActivity::class.java).setup().also { saveControllerForCleanup(it) }.get()
        val parent = FrameLayout(act).also { act.setContentView(it) }
        val host = FrameLayout(act)
        val anchor1 = View(act)
        val anchor2 = View(act)
        parent.addView(anchor1, FrameLayout.LayoutParams(200, 280))
        parent.addView(anchor2, FrameLayout.LayoutParams(200, 280))
        parent.addView(host, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        parent.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        parent.layout(0, 0, 1080, 2200)

        val controller =
            BookExpandOverlayController(
                host = host,
                isNight = false,
                animOn = { true },
                onStudy = {},
                onLongPress = {},
                onActiveChanged = {},
            )
        val book1 = makeNode("Book A", 10L, 1, children = listOf(makeNode("Ch 1", 20L, 2)))
        val book2 = makeNode("Book B", 11L, 1)

        controller.showFloatingCard(book1, anchor1)
        assertEquals(4, host.childCount)
        val mask = host.getChildAt(0)
        assertEquals(View.VISIBLE, mask.visibility)
        assertTrue(mask.isClickable)
        assertEquals(0f, mask.alpha, 0.0001f)
        val shadowLayer = host.getChildAt(1)
        val shell = host.getChildAt(2) as LinearLayout
        val flyingCover = host.getChildAt(3)
        assertTrue(flyingCover.z > shell.z)
        assertTrue(shell.z > shadowLayer.z)
        assertNull(flyingCover.outlineProvider)

        val d = targetContext.resources.displayMetrics.density
        val expectedW = (116 * d + 0.5f).toInt()
        val expectedH = (165 * d + 0.5f).toInt()
        assertEquals(expectedW, flyingCover.layoutParams.width)
        assertEquals(expectedH, flyingCover.layoutParams.height)
        val content = shell.getChildAt(0) as LinearLayout
        val header = content.getChildAt(1) as LinearLayout
        val cardCover = header.getChildAt(0)
        assertEquals(expectedW, cardCover.layoutParams.width)
        assertEquals(expectedH, cardCover.layoutParams.height)

        // Layout host/shell and kick off 4-stage flight
        host.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        host.layout(0, 0, 1080, 2200)
        ShadowLooper.idleMainLooper()
        assertEquals(0f, anchor1.alpha, 0.0001f)

        // Rapid switch to another book must restore previous anchor alpha
        controller.showFloatingCard(book2, anchor2)
        assertEquals(1f, anchor1.alpha, 0.0001f)

        // Immediate dismiss must restore active anchor alpha and hide flyingCover
        controller.dismiss(immediate = true)
        assertEquals(1f, anchor2.alpha, 0.0001f)
        assertEquals(View.INVISIBLE, flyingCover.visibility)
        assertFalse(controller.isOpen)

        // Full-page path must stay isolated (no flyingCover elevation, anchor untouched)
        controller.showFullPage(book1, anchor1)
        assertEquals(0f, flyingCover.elevation, 0f)
        assertEquals(1f, anchor1.alpha, 0.0001f)
        controller.dismiss(immediate = true)
    }

    @Test
    fun `deck picker keeps pull to sync enabled on cold start and view mode switch`() {
        ensureCollectionLoadIsSynchronous()
        setIntroductionSlidesShown(true)
        addDeck("Solo Deck")
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        advanceRobolectricLooper()
        assertTrue(deckPicker.deckPickerBinding.pullToSyncWrapper.isEnabled)
        deckPicker.deckPickerBinding.modeListBtn.performClick()
        advanceRobolectricLooper()
        assertTrue(deckPicker.deckPickerBinding.pullToSyncWrapper.isEnabled)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `book cover drawable resets paint alpha on cache eviction re-render`() {
        for (isNight in listOf(false, true)) {
            BookCoverDrawable.clearCache()
            val drawable = BookCoverDrawable(targetContext, 1001L, "Test Book", "12", isNight = isNight)
            drawable.setBounds(0, 0, 120, 168)

            val first = Bitmap.createBitmap(120, 168, Bitmap.Config.ARGB_8888)
            drawable.draw(Canvas(first))

            BookCoverDrawable.clearCache()

            val second = Bitmap.createBitmap(120, 168, Bitmap.Config.ARGB_8888)
            drawable.draw(Canvas(second))

            assertTrue("isNight=$isNight: re-rendered cover must match initial render", first.sameAs(second))
            assertEquals("isNight=$isNight: cover center pixel must stay opaque", 255, Color.alpha(second.getPixel(60, 84)))
        }
    }

    @Test
    fun `shelf board is hidden on last row, visible between rows, and restores across recycling and row count changes`() {
        val adapter =
            BookshelfAdapter(
                ctx = targetContext,
                isNight = false,
                onSingleTap = { _, _ -> },
                onDoubleTap = { _, _ -> },
                onLongPress = {},
            )
        val rv =
            RecyclerView(targetContext).apply {
                layoutManager = LinearLayoutManager(targetContext)
                this.adapter = adapter
            }
        val d1 = DisplayDeckNode.from(makeNode("Book 1", 101L, 1), matchesSearchOrChild = true, selectedDeckId = 101L)
        val d2 = DisplayDeckNode.from(makeNode("Book 2", 102L, 1), matchesSearchOrChild = true, selectedDeckId = 101L)

        fun layout(expectedRows: Int) {
            advanceRobolectricLooperUntil { adapter.itemCount == expectedRows }
            rv.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
            rv.layout(0, 0, 1080, 1600)
        }

        // Single row: last row hides shelf_board with View.GONE
        adapter.submitDecks(listOf(d1), perShelf = 1)
        layout(1)
        assertEquals(View.GONE, rv.getChildAt(0).findViewById<View>(com.ichi2.anki.R.id.shelf_board).visibility)

        // Expand to 2 rows without changing row 0's books: row 0 restores VISIBLE, row 1 is GONE
        adapter.submitDecks(listOf(d1, d2), perShelf = 1)
        layout(2)
        assertEquals(View.VISIBLE, rv.getChildAt(0).findViewById<View>(com.ichi2.anki.R.id.shelf_board).visibility)
        assertEquals(View.GONE, rv.getChildAt(1).findViewById<View>(com.ichi2.anki.R.id.shelf_board).visibility)

        // Direct ViewHolder recycling check: last -> non-last -> last
        val holder = adapter.onCreateViewHolder(rv, 0)
        val board = holder.itemView.findViewById<View>(com.ichi2.anki.R.id.shelf_board)
        adapter.onBindViewHolder(holder, 1)
        assertEquals(View.GONE, board.visibility)
        adapter.onBindViewHolder(holder, 0)
        assertEquals(View.VISIBLE, board.visibility)

        // Shrink back to 1 row without changing row 0's books: row 0 returns to GONE
        adapter.submitDecks(listOf(d1), perShelf = 1)
        layout(1)
        assertEquals(View.GONE, rv.getChildAt(0).findViewById<View>(com.ichi2.anki.R.id.shelf_board).visibility)
    }
}
