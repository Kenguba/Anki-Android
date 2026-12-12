// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.themes.Themes
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.sameInstance
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import androidx.appcompat.R as AppCompatR
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class NestedOverflowPopupTest : RobolectricTest() {
    @Test
    fun `submenu swaps in same PopupWindow instance and back returns to root`() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.setTheme(CommonR.style.Theme_AnkiDroid)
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
        val popup =
            NestedOverflowPopup(
                activity,
                onItemSelected = { _, item ->
                    clickedId = item.itemId
                    true
                },
            )
        val windowBefore = popup.popupWindow
        popup.show(anchor, menu)

        assertThat(popup.isShowing, equalTo(true))
        assertThat(popup.popupWindow.background, notNullValue())
        assertThat(popup.stackDepth, equalTo(1))
        val list = (popup.contentRoot.getChildAt(0) as ScrollView).getChildAt(0) as LinearLayout
        assertThat(list.childCount, equalTo(2))

        list.getChildAt(0).performClick()
        assertThat(popup.popupWindow, sameInstance(windowBefore))
        assertThat(popup.stackDepth, equalTo(2))
        assertThat(list.childCount, equalTo(4))
        val headerTitle = list.getChildAt(0).findViewById<TextView>(R.id.title).text.toString()
        assertThat(headerTitle, equalTo("Check"))

        popup.contentRoot.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        assertThat(popup.isShowing, equalTo(true))
        assertThat(popup.stackDepth, equalTo(1))

        list.getChildAt(0).performClick()
        list.getChildAt(1).performClick()
        assertThat(popup.isShowing, equalTo(false))
        assertThat(clickedId, equalTo(R.id.action_check_database))
    }

    @Test
    fun `eink theme uses zero popup elevation and escape closes root`() {
        val prevTheme = Themes.currentTheme
        try {
            Themes.currentTheme = DayTheme.EINK
            val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
            activity.setTheme(CommonR.style.Theme_AnkiDroid)
            val anchor = View(activity)
            activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

            val menu = MenuBuilder(activity)
            menu.add(0, R.id.action_create_backup, 0, "Create backup")

            val popup = NestedOverflowPopup(activity)
            popup.show(anchor, menu)
            assertThat(popup.popupWindow.elevation, equalTo(0f))
            assertThat(popup.popupWindow.animationStyle, equalTo(0))

            popup.contentRoot.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ESCAPE))
            assertThat(popup.isShowing, equalTo(false))
            assertThat(popup.stackDepth, equalTo(0))
        } finally {
            Themes.currentTheme = prevTheme
        }
    }

    @Test
    fun `onBeforeShow callback runs and dismiss clears stack`() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.setTheme(CommonR.style.Theme_AnkiDroid)
        val anchor = View(activity)
        activity.setContentView(FrameLayout(activity).apply { addView(anchor) })

        val menu = MenuBuilder(activity)
        menu.addSubMenu(0, R.id.checks, 0, "Check").add(0, R.id.action_check_database, 0, "Check database")

        var beforeShowCount = 0
        val popup = NestedOverflowPopup(activity, onBeforeShow = { beforeShowCount++ })
        popup.toggle(anchor, menu)
        assertThat(beforeShowCount, equalTo(1))
        val list = (popup.contentRoot.getChildAt(0) as ScrollView).getChildAt(0) as LinearLayout
        list.getChildAt(0).performClick()
        assertThat(popup.stackDepth, equalTo(2))

        popup.dismiss()
        assertThat(popup.isShowing, equalTo(false))
        assertThat(popup.stackDepth, equalTo(0))
    }

    @Test
    fun `clicking overflow button falls back to toolbar showOverflowMenu when no visible overflow items`() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.setTheme(CommonR.style.Theme_AnkiDroid)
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
    fun `rebind attaches new overflow button after ActionMenuView replaces it`() {
        val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        activity.setTheme(CommonR.style.Theme_AnkiDroid)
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
    }
}
