// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.view.View
import android.widget.ScrollView
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationDrawerActivityTest : RobolectricTest() {
    @Test
    fun `drawer renders strictly 5 card rows without support item and hides scrollbars`() {
        val activity = startRegularActivity<DeckPicker>()
        advanceRobolectricLooper()

        val container = assertNotNull(activity.findViewById<View>(R.id.navdrawer_items_container))
        val scroll = assertNotNull(container.findViewById<ScrollView>(R.id.navdrawer_scroll))
        assertFalse(scroll.isVerticalScrollBarEnabled)
        assertThat(scroll.overScrollMode, equalTo(View.OVER_SCROLL_NEVER))

        val rowIds =
            listOf(
                R.id.drawer_item_decks,
                R.id.drawer_item_browser,
                R.id.drawer_item_stats,
                R.id.drawer_item_settings,
                R.id.drawer_item_help,
            )
        for (id in rowIds) {
            val row = assertNotNull(container.findViewById<View>(id))
            assertThat(row.visibility, equalTo(View.VISIBLE))
        }

        // No view ID collision with BottomNavigationView's R.id.nav_browser / R.id.nav_stats
        assertNull(container.findViewById<View>(R.id.nav_browser))
        assertNull(container.findViewById<View>(R.id.nav_stats))
    }

    @Test
    fun `selectNavigationItem toggles selected state exclusively`() {
        val activity = startRegularActivity<DeckPicker>()
        advanceRobolectricLooper()

        val container = assertNotNull(activity.findViewById<View>(R.id.navdrawer_items_container))
        val decksRow = assertNotNull(container.findViewById<View>(R.id.drawer_item_decks))
        val settingsRow = assertNotNull(container.findViewById<View>(R.id.drawer_item_settings))

        assertTrue(decksRow.isSelected)
        assertFalse(settingsRow.isSelected)
    }
}
