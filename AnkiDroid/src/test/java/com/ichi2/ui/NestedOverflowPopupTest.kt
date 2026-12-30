// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.themes.Themes
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.sameInstance
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowLooper
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class NestedOverflowPopupTest : RobolectricTest() {
    private fun createActivity(): FragmentActivity =
        Robolectric
            .buildActivity(FragmentActivity::class.java)
            .setup()
            .also { saveControllerForCleanup(it) }
            .get()
            .apply { setTheme(CommonR.style.Theme_AnkiDroid) }

    @Test
    fun `layered back via onBackPressedDispatcher restores scrollY and focus before dismissing root`() {
        val activity = createActivity()
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

        val menu = MenuBuilder(activity)
        val sub = menu.addSubMenu(0, R.id.checks, 0, "Check")
        sub.add(0, R.id.action_check_database, 0, "Check database")
        sub.add(0, R.id.action_check_media, 1, "Check media")
        sub.add(0, R.id.action_empty_cards, 2, "Empty cards")
        menu.add(0, R.id.action_create_backup, 1, "Create backup")
        menu.add(0, R.id.action_undo, 2, "Undo").isVisible = false

        var clickedId = -1
        val popup = NestedOverflowPopup(activity, onItemSelected = {
            _, item ->
            clickedId = item.itemId
            true
        })
        popup.show(anchor, menu)

        assertThat(popup.isShowing, equalTo(true))
        assertThat(popup.cardContainer.background, notNullValue())
        assertThat(popup.stackDepth, equalTo(1))
        val rootList = popup.currentList!!
        val rootScroller = popup.currentScroller!!
        assertThat(rootList.childCount, equalTo(2))

        rootList.minimumHeight = 2000
        rootScroller.layout(0, 0, 200, 40)
        rootList.layout(0, 0, 200, 2000)
        rootScroller.scrollTo(0, 42)
        val hostBefore = popup.overlayHost
        rootList.getChildAt(0).performClick()
        assertThat(popup.overlayHost, sameInstance(hostBefore))
        assertThat(popup.stackDepth, equalTo(2))
        val subList = popup.currentList!!
        assertThat(subList.childCount, equalTo(4))
        assertThat(subList.getChildAt(0).findViewById<TextView>(R.id.title).text.toString(), equalTo("Check"))

        activity.onBackPressedDispatcher.onBackPressed()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertThat(popup.isShowing, equalTo(true))
        assertThat(popup.stackDepth, equalTo(1))
        assertThat(popup.currentScroller!!.scrollY, equalTo(42))

        activity.onBackPressedDispatcher.onBackPressed()
        assertThat(popup.isShowing, equalTo(false))
        assertThat(popup.stackDepth, equalTo(0))

        popup.show(anchor, menu)
        popup.currentList!!.getChildAt(0).performClick()
        popup.currentList!!.getChildAt(1).performClick()
        assertThat(popup.isShowing, equalTo(false))
        assertThat(clickedId, equalTo(R.id.action_check_database))
    }

    @Test
    fun `width horizontal x and anchor edge remain locked across submenu push and pop`() {
        val activity = createActivity()
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

        val menu = MenuBuilder(activity)
        val sub = menu.addSubMenu(0, R.id.checks, 0, "Check")
        sub.add(0, R.id.action_check_database, 0, "Very long submenu item label for width locking")
        sub.add(0, R.id.action_check_media, 1, "Check media")
        sub.add(0, R.id.action_empty_cards, 2, "Empty cards")
        menu.add(0, R.id.action_create_backup, 1, "Backup")

        val popup = NestedOverflowPopup(activity)
        popup.show(anchor, menu)

        val lp = popup.cardContainer.layoutParams as FrameLayout.LayoutParams
        val width0 = popup.lockedWidth
        val x0 = popup.lockedX
        val edge0 = if (popup.openAbove) lp.topMargin + lp.height else lp.topMargin
        assertThat(width0, greaterThan(0))

        popup.currentList!!.getChildAt(0).performClick()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val lpSub = popup.cardContainer.layoutParams as FrameLayout.LayoutParams
        val edgeSub = if (popup.openAbove) lpSub.topMargin + lpSub.height else lpSub.topMargin
        assertThat(lpSub.width, equalTo(width0))
        assertThat(lpSub.leftMargin, equalTo(x0))
        assertThat(edgeSub, equalTo(edge0))

        popup.handleBack()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        val lpBack = popup.cardContainer.layoutParams as FrameLayout.LayoutParams
        val edgeBack = if (popup.openAbove) lpBack.topMargin + lpBack.height else lpBack.topMargin
        assertThat(lpBack.width, equalTo(width0))
        assertThat(lpBack.leftMargin, equalTo(x0))
        assertThat(edgeBack, equalTo(edge0))
    }

    @Test
    fun `eink theme uses zero elevation instant transitions and escape closes root`() {
        val prevTheme = Themes.currentTheme
        try {
            Themes.currentTheme = DayTheme.EINK
            val activity = createActivity()
            val anchor = View(activity)
            activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

            val menu = MenuBuilder(activity)
            menu.addSubMenu(0, R.id.checks, 0, "Check").add(0, R.id.action_check_database, 0, "Check database")

            val popup = NestedOverflowPopup(activity)
            popup.show(anchor, menu)
            assertThat(popup.cardContainer.elevation, equalTo(0f))
            assertThat(popup.cardContainer.scaleX, equalTo(1f))
            assertThat(popup.cardContainer.alpha, equalTo(1f))

            popup.currentList!!.getChildAt(0).performClick()
            assertThat(popup.stackDepth, equalTo(2))
            assertThat(kotlin.math.abs(popup.currentScroller!!.translationX), equalTo(0f))

            popup.overlayHost.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
            assertThat(popup.isShowing, equalTo(true))
            assertThat(popup.stackDepth, equalTo(1))

            popup.overlayHost.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
            assertThat(popup.isShowing, equalTo(false))
            assertThat(popup.stackDepth, equalTo(0))
        } finally {
            Themes.currentTheme = prevTheme
        }
    }

    @Test
    fun `checkable item renders trailing indicator and outside tap dismisses`() {
        val activity = createActivity()
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

        val menu = MenuBuilder(activity)
        menu.add(0, R.id.action_toggle_stylus, 0, "Stylus mode").apply {
            isCheckable = true
            isChecked = true
        }

        var selectedId = -1
        val popup = NestedOverflowPopup.show(anchor, menu) {
            _, item ->
            selectedId = item.itemId
            true
        }
        assertThat(popup.isShowing, equalTo(true))
        val trailing = popup.currentList!!.getChildAt(0).findViewById<ImageView>(R.id.chevron)
        assertThat(trailing.isVisible, equalTo(true))
        assertThat(trailing.drawable, notNullValue())

        val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        assertThat(popup.overlayHost.onTouchEvent(down), equalTo(true))
        down.recycle()
        assertThat(popup.isShowing, equalTo(false))
        assertThat(selectedId, equalTo(-1))
    }

    @Test
    fun `onBeforeShow runs before visibility check and dismiss clears stack`() {
        val activity = createActivity()
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

        val menu = MenuBuilder(activity)
        val sub = menu.addSubMenu(0, R.id.checks, 0, "Check")
        sub.add(0, R.id.action_check_database, 0, "Check database")
        sub.item.isVisible = false

        var beforeShowCount = 0
        val popup =
            NestedOverflowPopup(
                activity,
                onBeforeShow = {
                    beforeShowCount++
                    sub.item.isVisible = true
                },
            )
        popup.toggle(anchor, menu)
        assertThat(beforeShowCount, equalTo(1))
        assertThat(popup.isShowing, equalTo(true))
        popup.currentList!!.getChildAt(0).performClick()
        assertThat(popup.stackDepth, equalTo(2))

        popup.dismiss()
        assertThat(popup.isShowing, equalTo(false))
        assertThat(popup.stackDepth, equalTo(0))
    }

    @Test
    fun `clicking overflow button falls back to toolbar showOverflowMenu when no visible overflow items`() {
        val activity = createActivity()
        var fallbackShowCount = 0
        val toolbar =
            object : Toolbar(activity) {
                override fun showOverflowMenu(): Boolean {
                    fallbackShowCount++
                    return true
                }
            }
        toolbar.menu.add(0, R.id.action_undo, 0, "Undo").isVisible = false
        val menuView = toolbar.children.filterIsInstance<ActionMenuView>().first()
        menuView.removeAllViews()
        val overflowButton =
            View(activity).apply {
                contentDescription = activity.getString(AppCompatR.string.abc_action_menu_overflow_description)
            }
        menuView.addView(overflowButton)
        activity.setContentView(toolbar)

        val popup = NestedOverflowPopup.attach(activity, toolbar)
        overflowButton.performClick()

        assertThat(popup.isShowing, equalTo(false))
        assertThat(fallbackShowCount, equalTo(1))
    }

    @Test
    fun `rebind attaches new overflow button and ActionMenuView overload dispatches item clicks`() {
        val activity = createActivity()
        val toolbar = Toolbar(activity)
        toolbar.menu.add(0, R.id.action_create_backup, 0, "Create backup")
        val menuView = toolbar.children.filterIsInstance<ActionMenuView>().first()
        menuView.removeAllViews()
        val overflowDesc = activity.getString(AppCompatR.string.abc_action_menu_overflow_description)
        val firstButton = View(activity).apply { contentDescription = overflowDesc }
        menuView.addView(firstButton)
        activity.setContentView(toolbar)

        val popup = NestedOverflowPopup.attach(activity, toolbar)
        toolbar.layout(0, 0, 300, 100)
        firstButton.performClick()
        assertThat(popup.isShowing, equalTo(true))

        menuView.removeView(firstButton)
        val rebuiltButton = View(activity).apply { contentDescription = overflowDesc }
        menuView.addView(rebuiltButton)
        toolbar.layout(0, 0, 400, 100)
        assertThat(popup.isShowing, equalTo(false))

        rebuiltButton.performClick()
        assertThat(popup.isShowing, equalTo(true))
        assertThat(popup.stackDepth, equalTo(1))
        popup.detach()

        var selectedFromAmv = -1
        val amv = ActionMenuView(activity)
        amv.menu.add(0, R.id.action_create_backup, 0, "Create backup")
        amv.removeAllViews()
        val amvBtn = View(activity).apply { contentDescription = overflowDesc }
        amv.addView(amvBtn)
        val amvPopup = NestedOverflowPopup.attach(activity, amv, onItemSelected = {
            _, item ->
            selectedFromAmv = item.itemId
            true
        })
        amvBtn.performClick()
        assertThat(amvPopup.isShowing, equalTo(true))
        amvPopup.currentList!!.getChildAt(0).performClick()
        assertThat(selectedFromAmv, equalTo(R.id.action_create_backup))
        amvPopup.detach()
    }

    @Test
    fun `submenu transition uses opaque page surface and frame-0 offset without double-layer overlap`() {
        val activity = createActivity()
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

        val menu = MenuBuilder(activity)
        val sub = menu.addSubMenu(0, R.id.checks, 0, "检查")
        sub.add(0, R.id.action_check_database, 0, "检查数据库")
        sub.add(0, R.id.action_check_media, 1, "检查媒体文件")
        sub.add(0, R.id.action_empty_cards, 2, "空卡片")
        menu.add(0, R.id.action_create_backup, 1, "创建备份")
        menu.add(0, 1002, 2, "导出")

        val popup = NestedOverflowPopup(activity)
        popup.show(anchor, menu)
        val rootScroller = popup.currentScroller!!
        assertThat(rootScroller.background, notNullValue())
        assertThat((rootScroller.background as android.graphics.drawable.ColorDrawable).alpha, equalTo(255))

        // Enter submenu: incoming scroller must be opaque and start at lockedWidth (no frame-0 text overlap)
        popup.currentList!!.getChildAt(0).performClick()
        val subScroller = popup.currentScroller!!
        assertThat(subScroller.background, notNullValue())
        assertThat((subScroller.background as android.graphics.drawable.ColorDrawable).alpha, equalTo(255))
        assertThat(subScroller.translationX, equalTo(popup.lockedWidth.toFloat()))

        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertThat(subScroller.translationX, equalTo(0f))
        assertThat(popup.stackDepth, equalTo(2))

        // Back to root: settles cleanly to single layer
        popup.handleBack()
        ShadowLooper.runUiThreadTasksIncludingDelayedTasks()
        assertThat(popup.stackDepth, equalTo(1))
        assertThat(kotlin.math.abs(popup.currentScroller!!.translationX), equalTo(0f))
        popup.dismiss()
    }

    @Test
    fun `no-icon page collapses icon slot, groups get hairlines, back circle centers on row axis`() {
        val activity = createActivity()
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })
        val menu = MenuBuilder(activity)
        menu.addSubMenu(1, R.id.checks, 0, "检查").add(1, R.id.action_check_database, 0, "检查数据库")
        menu.add(2, R.id.action_create_backup, 1, "创建备份")
        menu.add(2, R.id.action_import, 2, "恢复备份")
        menu.add(3, R.id.action_model_browser_open, 3, "笔记类型")
        val popup = NestedOverflowPopup(activity)
        popup.show(anchor, menu)
        val list = popup.currentList!!
        // 4 rows + 2 group hairlines
        assertThat(list.childCount, equalTo(6))
        assertThat(list.children.count { it.tag == null }, equalTo(2))
        val row = list.children.first { it.tag == R.id.action_create_backup }
        assertThat(row.findViewById<ImageView>(R.id.icon).visibility, equalTo(View.GONE))
        list.children.first { it.tag == R.id.checks }.performClick()
        val sub = popup.currentList!!
        val back = sub.getChildAt(0)
        val iv = back.findViewById<ImageView>(R.id.icon)
        val tv = back.findViewById<TextView>(R.id.title)
        val d = activity.resources.displayMetrics.density
        assertThat(iv.layoutParams.width, equalTo(iv.layoutParams.height))
        assertThat(iv.layoutParams.width in 1..(24 * d).toInt() && back.minimumHeight >= (48 * d).toInt(), equalTo(true))
        val tb = android.graphics.Rect().also { tv.paint.getTextBounds("检查", 0, 2, it) }
        assertThat(kotlin.math.abs(iv.layoutParams.width - ((tb.height().takeIf { it > 0 } ?: tv.textSize.toInt()) + (2 * d).toInt())) <= 1, equalTo(true))
        back.measure(View.MeasureSpec.makeMeasureSpec(popup.lockedWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        back.layout(0, 0, popup.lockedWidth, back.measuredHeight)
        assertThat(sub.paddingTop, equalTo(0))
        val pri = com.ichi2.anki.common.style.ShareStyleTokens.clPri(activity)
        assertThat((back.background as android.graphics.drawable.ColorDrawable).color, equalTo(pri))
        assertThat(back.findViewWithTag<TextView>("subtitle"), equalTo(null))
        assertThat(kotlin.math.abs((iv.top + iv.height / 2) - back.height / 2) <= 1 && kotlin.math.abs(iv.top - (tv.top + (tv.height - iv.height) / 2)) <= 1, equalTo(true))
        popup.dismiss()
        // mixed page keeps the slot so text edges stay aligned
        val mixed = MenuBuilder(activity)
        mixed.add(0, R.id.action_create_backup, 0, "有图标").icon = androidx.core.content.ContextCompat.getDrawable(activity, R.drawable.ic_baseline_check_box_24)
        mixed.add(0, R.id.action_import, 1, "无图标")
        popup.show(anchor, mixed)
        val mixedRow = popup.currentList!!.children.first { it.tag == R.id.action_import }
        assertThat(mixedRow.findViewById<ImageView>(R.id.icon).visibility, equalTo(View.INVISIBLE))
        popup.dismiss()
    }

    @Test
    fun `attach ignores explicit action item even when contentDescription matches overflow description`() {
        val activity = Robolectric.buildActivity(AppCompatActivity::class.java).setup().get()
        val toolbar = Toolbar(activity)
        val menuView = ActionMenuView(activity)
        var actionClicked = false
        val actionMore =
            View(activity).apply {
                id = R.id.action_more
                contentDescription = activity.getString(AppCompatR.string.abc_action_menu_overflow_description)
                setOnClickListener { actionClicked = true }
            }
        menuView.addView(actionMore)
        toolbar.addView(menuView)
        val popup = NestedOverflowPopup.attach(activity, toolbar)
        actionMore.performClick()
        assertTrue(actionClicked)
        assertFalse(popup.isShowing)
        popup.detach()
    }
}
