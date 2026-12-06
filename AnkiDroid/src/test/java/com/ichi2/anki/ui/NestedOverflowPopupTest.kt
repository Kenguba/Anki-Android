// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import android.view.KeyEvent
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.view.menu.MenuBuilder
import androidx.appcompat.widget.Toolbar
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

@RunWith(AndroidJUnit4::class)
class NestedOverflowPopupTest : RobolectricTest() {
    @Test
    fun `filters action buttons and invisible items on root page`() {
        val activity = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Light)
        val anchor = View(activity)
        val menu = MenuBuilder(activity)
        menu.add(Menu.NONE, 1, 0, "Sync").setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(Menu.NONE, 2, 1, "Hidden").apply { isVisible = false }
        menu.add(Menu.NONE, 3, 2, "Backup")
        menu.flagActionItems()

        val popup = NestedOverflowPopup(activity, menuProvider = { menu })
        assertTrue(popup.show(anchor))
        val list = (popup.activePopupWindow!!.contentView as android.widget.ScrollView).getChildAt(0) as LinearLayout
        assertThat(list.childCount, equalTo(1))
        assertThat(list.getChildAt(0).findViewById<TextView>(R.id.nested_overflow_title).text.toString(), equalTo("Backup"))
        popup.dismiss()
    }

    @Test
    fun `navigates submenu in place within same PopupWindow and pops back`() {
        val activity = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Light)
        val anchor = View(activity)
        val menu = MenuBuilder(activity)
        val sub = menu.addSubMenu(Menu.NONE, 10, 0, "Check")
        sub.add(Menu.NONE, 11, 0, "Check database")
        sub.add(Menu.NONE, 12, 1, "Check media")
        sub.add(Menu.NONE, 13, 2, "Empty cards")
        menu.flagActionItems()

        val popup = NestedOverflowPopup(activity, menuProvider = { menu })
        assertTrue(popup.show(anchor))
        val initialWindow = assertNotNull(popup.activePopupWindow)
        val scroll = initialWindow.contentView as android.widget.ScrollView
        val list = scroll.getChildAt(0) as LinearLayout

        // Open submenu
        list.getChildAt(0).performClick()
        assertSame(initialWindow, popup.activePopupWindow)
        assertThat(popup.depth, equalTo(2))
        // Back row + divider + 3 sub items
        assertThat(list.childCount, equalTo(5))

        // Navigate back via back header
        list.getChildAt(0).performClick()
        assertSame(initialWindow, popup.activePopupWindow)
        assertThat(popup.depth, equalTo(1))

        // Re-open submenu and pop via BACK key
        list.getChildAt(0).performClick()
        assertThat(popup.depth, equalTo(2))
        scroll.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        assertThat(popup.depth, equalTo(1))

        // BACK on root dismisses
        scroll.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
        assertFalse(popup.isShowing)
    }

    @Test
    fun `clicking leaf item dismisses before dispatching performIdentifierAction`() {
        val activity = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Light)
        val anchor = View(activity)
        var dispatchedId = -1
        var showingDuringDispatch = true
        lateinit var popup: NestedOverflowPopup
        val menu = MenuBuilder(activity).apply {
            setCallback(
                object : MenuBuilder.Callback {
                    override fun onMenuItemSelected(
                        menu: MenuBuilder,
                        item: MenuItem,
                    ): Boolean {
                        showingDuringDispatch = popup.isShowing
                        dispatchedId = item.itemId
                        return true
                    }

                    override fun onMenuModeChange(menu: MenuBuilder) = Unit
                },
            )
        }
        menu.add(Menu.NONE, 42, 0, "Export")
        menu.flagActionItems()

        popup = NestedOverflowPopup(activity, menuProvider = { menu })
        assertTrue(popup.show(anchor))
        val list = (popup.activePopupWindow!!.contentView as android.widget.ScrollView).getChildAt(0) as LinearLayout
        list.getChildAt(0).performClick()

        assertThat(dispatchedId, equalTo(42))
        assertFalse(showingDuringDispatch)
        assertFalse(popup.isShowing)
    }

    @Test
    fun `detach dismisses popup and clears toolbar listener`() {
        val activity = Robolectric.buildActivity(androidx.appcompat.app.AppCompatActivity::class.java).setup().get()
        activity.setTheme(R.style.Theme_Light)
        val toolbar = Toolbar(activity)
        val menu = MenuBuilder(activity).apply {
            add(Menu.NONE, 7, 0, "Import")
            flagActionItems()
        }
        val popup = NestedOverflowPopup(activity, menuProvider = { menu })
        popup.attach(toolbar)
        assertTrue(popup.show(toolbar))
        assertThat(popup.depth, greaterThanOrEqualTo(1))

        popup.detach()
        assertFalse(popup.isShowing)
        assertThat(popup.depth, equalTo(0))
    }
}
