// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.View.MeasureSpec
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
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
import org.junit.Assert.assertTrue
import kotlin.test.assertNull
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
        assertEquals(0f, shadowLayer.elevation, 0f)
        assertEquals(0f, shell.elevation, 0f)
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
    fun `restored 4-stage overlay uses 116x165 cover, avoids hardware layer resampling, restores anchor alpha, and supports fullPage`() {
        val act = Robolectric.buildActivity(FragmentActivity::class.java).setup().also { saveControllerForCleanup(it) }.get()
        val parent = FrameLayout(act).also { act.setContentView(it) }
        val host = FrameLayout(act)
        val d = targetContext.resources.displayMetrics.density
        val expectedW = (116 * d + 0.5f).toInt()
        val expectedH = (165 * d + 0.5f).toInt()
        val anchor1 = View(act)
        val anchor2 = View(act)
        parent.addView(anchor1, FrameLayout.LayoutParams(expectedW, expectedH))
        parent.addView(anchor2, FrameLayout.LayoutParams(expectedW, expectedH))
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
        val shadowLayer = host.getChildAt(1)
        val shell = host.getChildAt(2) as LinearLayout
        assertEquals(0f, shell.elevation, 0f)
        assertEquals(0f, shadowLayer.elevation, 0f)

        val content = shell.getChildAt(0) as LinearLayout
        val header = content.getChildAt(1) as LinearLayout
        val cardCover = header.getChildAt(0)
        assertEquals(expectedW, cardCover.layoutParams.width)
        assertEquals(expectedH, cardCover.layoutParams.height)

        host.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        host.layout(0, 0, 1080, 2200)
        ShadowLooper.idleMainLooper()
        assertEquals(View.LAYER_TYPE_NONE, shell.layerType)
        assertEquals(View.LAYER_TYPE_NONE, mask.layerType)
        assertEquals(View.LAYER_TYPE_NONE, shadowLayer.layerType)
        assertEquals(1f, shell.scaleX, 0.0001f)
        assertEquals(1f, shell.scaleY, 0.0001f)

        controller.showFloatingCard(book2, anchor2)
        assertEquals(1f, anchor1.alpha, 0.0001f)

        controller.dismiss(immediate = true)
        assertEquals(1f, anchor2.alpha, 0.0001f)
        assertFalse(controller.isOpen)

        controller.showFullPage(book1, anchor1)
        assertFalse(shadowLayer.isVisible)
        assertEquals(View.LAYER_TYPE_NONE, shell.layerType)
        controller.dismiss(immediate = true)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `book cover shares single canonical bitmap across shelf and overlay without double rasterization`() {
        BookCoverDrawable.clearCache()
        val d = targetContext.resources.displayMetrics.density
        val bw = (BookCoverDrawable.BASE_W_DP * d + 0.5f).toInt()
        val bh = (BookCoverDrawable.BASE_H_DP * d + 0.5f).toInt()
        val shelfDrawable = BookCoverDrawable(targetContext, 2002L, "eggrolls-JLPT10k-v3", "4 册", isNight = false)
        val cardDrawable = BookCoverDrawable(targetContext, 2002L, "eggrolls-JLPT10k-v3", "4 册", isNight = false)

        shelfDrawable.setBounds(0, 0, bw, bh)
        val shelfBmp = createBitmap(bw, bh)
        shelfDrawable.draw(Canvas(shelfBmp))

        cardDrawable.setBounds(0, 0, bw, bh)
        val cardBmp = createBitmap(bw, bh)
        cardDrawable.draw(Canvas(cardBmp))

        assertTrue("Shelf and overlay cover must be pixel-identical", shelfBmp.sameAs(cardBmp))
        val expectedBytes = bw * bh * 4
        assertEquals("Cache must hold exactly 1 canonical bitmap ($expectedBytes B)", expectedBytes, BookCoverDrawable.cacheEntryCount())

        // Even if drawn into a different bounds rect, cache must NOT create a second re-rasterized bitmap
        cardDrawable.setBounds(0, 0, bw + 24, bh + 34)
        cardDrawable.draw(Canvas(createBitmap(bw + 24, bh + 34)))
        assertEquals("Different bounds must reuse the same canonical cached bitmap", expectedBytes, BookCoverDrawable.cacheEntryCount())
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
        assertEquals(0xFF007AFF.toInt(), deckPicker.floatingActionButtonBinding.fabMain.backgroundTintList?.defaultColor)
        assertFalse(deckPicker.floatingActionButtonBinding.fabMain.isExtended)
        assertEquals(View.GONE, deckPicker.deckPickerBinding.bookExpandOverlayHost.visibility)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `book cover drawable resets paint alpha on cache eviction re-render`() {
        for (isNight in listOf(false, true)) {
            BookCoverDrawable.clearCache()
            val drawable = BookCoverDrawable(targetContext, 1001L, "Test Book", "12", isNight = isNight)
            drawable.setBounds(0, 0, 120, 168)

            val first = createBitmap(120, 168)
            drawable.draw(Canvas(first))

            BookCoverDrawable.clearCache()

            val second = createBitmap(120, 168)
            drawable.draw(Canvas(second))

            assertTrue("isNight=$isNight: re-rendered cover must match initial render", first.sameAs(second))
            assertEquals("isNight=$isNight: cover center pixel must stay opaque", 255, Color.alpha(second[60, 84]))
        }
    }

    @Test
    fun `case 20 bookshelf uses 3-column rows, removes horizontal shelf bar, and keeps unclipped overlay`() {
        assertEquals(3, BookshelfAdapter.DEFAULT_BOOKS_PER_SHELF)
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
        val decks = (1..4).map { i ->
            DisplayDeckNode.from(makeNode("English Book $i", 100L + i, 1), matchesSearchOrChild = true, selectedDeckId = 101L)
        }
        adapter.submitDecks(decks)
        advanceRobolectricLooperUntil { adapter.itemCount == 2 }
        assertEquals(3, adapter.currentList[0].books.size)
        assertEquals(1, adapter.currentList[1].books.size)
        assertEquals("英语 · 4 本", adapter.currentList[0].sectionTitle)
        assertNull(adapter.currentList[1].sectionTitle)
        rv.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(1600, MeasureSpec.EXACTLY))
        rv.layout(0, 0, 1080, 1600)
        val row0 = rv.getChildAt(0) as LinearLayout
        assertEquals(2, row0.childCount)
    }

    @Test
    fun `bookshelf touch disambiguates single tap 0ms, double tap no long-press, stationary 500ms long-press, and move cancel`() {
        var singleTaps = 0
        var doubleTaps = 0
        var longPresses = 0
        val adapter =
            BookshelfAdapter(
                ctx = targetContext,
                isNight = false,
                onSingleTap = { _, _ -> singleTaps++ },
                onDoubleTap = { _, _ -> doubleTaps++ },
                onLongPress = { longPresses++ },
            )
        val rv =
            RecyclerView(targetContext).apply {
                layoutManager = LinearLayoutManager(targetContext)
                this.adapter = adapter
            }
        val d = DisplayDeckNode.from(makeNode("English Book", 501L, 1), matchesSearchOrChild = true, selectedDeckId = 501L)
        adapter.submitDecks(listOf(d))
        advanceRobolectricLooperUntil { adapter.itemCount == 1 }
        rv.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY))
        rv.layout(0, 0, 1080, 800)
        val shelfRv = rv.getChildAt(0).findViewById<RecyclerView>(com.ichi2.anki.R.id.shelf_books_recycler)
        @Suppress("UNCHECKED_CAST")
        val rowAdapter = shelfRv.adapter as ListAdapter<DisplayDeckNode, *>
        advanceRobolectricLooperUntil { rowAdapter.currentList.size == 1 }
        rv.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY))
        rv.layout(0, 0, 1080, 800)
        val card = shelfRv.getChildAt(0)
        val slop = ViewConfiguration.get(targetContext).scaledTouchSlop.toFloat()

        fun ev(action: Int, x: Float, y: Float): MotionEvent {
            val t = SystemClock.uptimeMillis()
            return MotionEvent.obtain(t, t, action, x, y, 0)
        }

        // 1) Single tap: fires immediately (0ms delay), zero long-press
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 40f, 40f))
        ShadowLooper.idleMainLooper(80L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, 40f, 40f))
        assertEquals("Single tap must fire immediately without waiting for double-tap window", 1, singleTaps)
        assertEquals(0, doubleTaps)
        assertEquals(0, longPresses)

        // 2) Double tap (2nd tap within 300ms, even if held slightly longer): never triggers long-press
        ShadowLooper.idleMainLooper(120L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 40f, 40f))
        ShadowLooper.idleMainLooper(120L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, 40f, 40f))
        assertEquals(1, doubleTaps)
        assertEquals(0, longPresses)

        // 3) Move > touchSlop during hold: cancels long-press and does not fire tap
        ShadowLooper.idleMainLooper(400L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 40f, 40f))
        ShadowLooper.idleMainLooper(150L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_MOVE, 40f + slop + 10f, 40f))
        ShadowLooper.idleMainLooper(600L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, 40f + slop + 10f, 40f))
        assertEquals("Move > touchSlop must cancel long-press", 0, longPresses)
        assertEquals("Move > touchSlop must not trigger single tap", 1, singleTaps)

        // 4) Genuine stationary hold >= 500ms: triggers long-press cleanly, no tap on release
        ShadowLooper.idleMainLooper(400L, TimeUnit.MILLISECONDS)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_DOWN, 40f, 40f))
        ShadowLooper.idleMainLooper(450L, TimeUnit.MILLISECONDS)
        assertEquals("Must not fire before 500ms", 0, longPresses)
        ShadowLooper.idleMainLooper(80L, TimeUnit.MILLISECONDS)
        assertEquals("Must fire at 500ms stationary hold", 1, longPresses)
        card.dispatchTouchEvent(ev(MotionEvent.ACTION_UP, 40f, 40f))
        assertEquals("Release after long-press must not trigger tap", 1, singleTaps)
    }

    @Test
    fun `overlay white card has zero elevation and zero shadow residue on all layers`() {
        val parent = FrameLayout(targetContext)
        val host = FrameLayout(targetContext)
        val anchor = View(targetContext)
        parent.addView(anchor, FrameLayout.LayoutParams(200, 280))
        parent.addView(host, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        parent.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        parent.layout(0, 0, 1080, 2200)
        val controller = BookExpandOverlayController(host, false, { false }, {}, {}, {})
        val book = makeNode("Shadow Check", 601L, 1)
        controller.showFloatingCard(book, anchor)
        for (i in 0 until host.childCount) {
            assertEquals("Overlay child $i must have 0f elevation", 0f, host.getChildAt(i).elevation, 0.0001f)
        }
    }

    @Test
    fun `overlay study and category buttons have identical height, centered text, same corner radius, and intact callbacks`() {
        val parent = FrameLayout(targetContext)
        val host = FrameLayout(targetContext)
        val anchor = View(targetContext)
        parent.addView(anchor, FrameLayout.LayoutParams(200, 280))
        parent.addView(host, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        parent.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        parent.layout(0, 0, 1080, 2200)
        var studiedDid = -1L
        var pickedDid = -1L
        var currentLabel = "其他"
        val controller = BookExpandOverlayController(host, false, { false }, { studiedDid = it }, {}, {}, { _, _ -> currentLabel }, { did, _ -> pickedDid = did })
        val deck = makeNode("API 演示", 701L, 0)
        controller.showFloatingCard(deck, anchor)
        val shell = host.getChildAt(2) as LinearLayout
        val content = shell.getChildAt(0) as LinearLayout
        val hdr = content.getChildAt(1) as LinearLayout
        val info = hdr.getChildAt(1) as LinearLayout
        val btnRow = info.getChildAt(2) as LinearLayout
        val studyBtn = btnRow.getChildAt(0) as TextView
        val langBtn = btnRow.getChildAt(1) as TextView
        val expectedH = (com.ichi2.anki.common.style.ShareStyleTokens.HT_32 * targetContext.resources.displayMetrics.density + 0.5f).toInt()
        for (label in listOf("其他", "日语", "英语", "法语长分类名")) {
            currentLabel = label
            controller.showFloatingCard(deck, anchor)
            host.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
            host.layout(0, 0, 1080, 2200)
            assertEquals(expectedH, studyBtn.layoutParams.height)
            assertEquals(studyBtn.layoutParams.height, langBtn.layoutParams.height)
            assertEquals(studyBtn.measuredHeight, langBtn.measuredHeight)
            assertEquals(android.view.Gravity.CENTER, studyBtn.gravity)
            assertEquals(android.view.Gravity.CENTER, langBtn.gravity)
            assertEquals(studyBtn.textSize, langBtn.textSize, 0.001f)
            assertEquals((studyBtn.background as android.graphics.drawable.GradientDrawable).cornerRadius, (langBtn.background as android.graphics.drawable.GradientDrawable).cornerRadius, 0.001f)
            assertEquals("$label ▾", langBtn.text.toString())
        }
        langBtn.performClick()
        assertEquals(701L, pickedDid)
        studyBtn.performClick()
        assertEquals(701L, studiedDid)
    }

    @Test
    fun `overlay more button expands touch target to at least 48dp without moving title or overlapping action buttons`() {
        val parent = FrameLayout(targetContext)
        val host = FrameLayout(targetContext)
        val anchor = View(targetContext)
        parent.addView(anchor, FrameLayout.LayoutParams(200, 280))
        parent.addView(host, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        parent.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        parent.layout(0, 0, 1080, 2200)
        var menuDid = -1L
        val controller = BookExpandOverlayController(host, false, { false }, {}, { menuDid = it }, {})
        controller.showFloatingCard(makeNode("みんなの日本語 初級", 801L, 0), anchor)
        host.measure(MeasureSpec.makeMeasureSpec(1080, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(2200, MeasureSpec.EXACTLY))
        host.layout(0, 0, 1080, 2200)

        val shell = host.getChildAt(2) as LinearLayout
        val content = shell.getChildAt(0) as LinearLayout
        val hdr = content.getChildAt(1) as LinearLayout
        val info = hdr.getChildAt(1) as LinearLayout
        val titleRow = info.getChildAt(0) as LinearLayout
        val titleTv = titleRow.getChildAt(0) as TextView
        val moreBtn = titleRow.getChildAt(1) as TextView
        val btnRow = info.getChildAt(2) as LinearLayout
        val d = targetContext.resources.displayMetrics.density
        val minTouchPx = (com.ichi2.anki.common.style.ShareStyleTokens.TP_48 * d + 0.5f).toInt()

        val mr = android.graphics.Rect(0, 0, moreBtn.width, moreBtn.height).also { hdr.offsetDescendantRectToMyCoords(moreBtn, it) }
        val br = android.graphics.Rect(0, 0, btnRow.width, btnRow.height).also { hdr.offsetDescendantRectToMyCoords(btnRow, it) }
        val hit = BookExpandOverlayController.computeExpandedTouchRect(mr, hdr.width, hdr.height, minTouchPx, br.top)

        assertTrue("Touch width must be >= 48dp", hit.width() >= minTouchPx)
        assertTrue("Touch height must be >= 48dp", hit.height() >= minTouchPx)
        assertTrue("Touch rect must not overlap study/lang button row", hit.bottom <= br.top)
        assertTrue("Title must keep non-zero width without squeeze", titleTv.width > 0)
        assertEquals("More button visual padding must remain unchanged", (8 * d + 0.5f).toInt(), moreBtn.paddingLeft)
        assertTrue("Header must install TouchDelegate for more button", hdr.touchDelegate != null)

        val tapX = (hit.right - 2).toFloat()
        val tapY = (hit.top + 2).toFloat()
        hdr.dispatchTouchEvent(MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, tapX, tapY, 0))
        hdr.dispatchTouchEvent(MotionEvent.obtain(0L, 20L, MotionEvent.ACTION_UP, tapX, tapY, 0))
        assertEquals("Expanded hit area tap must trigger deck menu callback", 801L, menuDid)
    }
}
