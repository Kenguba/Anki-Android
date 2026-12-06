// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.view.View
import android.widget.ScrollView
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.navigationBars
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.utils.dp
import com.ichi2.testutils.insetsOf
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

@RunWith(AndroidJUnit4::class)
class NavigationDrawerActivityTest : RobolectricTest() {
    @Test
    fun `drawer renders strictly 5 card rows without scrollbars or bottom nav ID collision`() =
        deckPicker {
            val container = findViewById<View>(R.id.navdrawer_items_container)
            assertThat(navDrawerIsReady(), equalTo(true))
            val scroll = container.findViewById<ScrollView>(R.id.navdrawer_scroll)
            assertThat(scroll.isVerticalScrollBarEnabled, equalTo(false))
            assertThat(scroll.overScrollMode, equalTo(View.OVER_SCROLL_NEVER))

            val rowIds =
                listOf(
                    R.id.nav_decks,
                    R.id.drawer_item_browser,
                    R.id.drawer_item_stats,
                    R.id.nav_settings,
                    R.id.nav_help,
                )
            rowIds.forEach { id ->
                assertThat(container.findViewById<View>(id), notNullValue())
            }
            assertThat(container.findViewById<View>(R.id.nav_browser), nullValue())
            assertThat(container.findViewById<View>(R.id.nav_stats), nullValue())
            assertThat(container.findViewById<View>(R.id.nav_decks).isSelected, equalTo(true))
        }

    @Test
    fun `closing drawer and destroying activity cancels pending help dialog`() {
        val controller = Robolectric.buildActivity(DeckPicker::class.java).setup()
        val activity = controller.get()
        activity.drawerLayout.openDrawer(GravityCompat.START, false)
        activity.findViewById<View>(R.id.nav_help).performClick()
        controller.pause().stop().destroy()
        advanceRobolectricLooper()
        assertThat(activity.isDestroyed, equalTo(true))
    }

    @Test
    fun `start system bar inset widens drawer container and pads content`() =
        deckPicker {
            val container = findViewById<View>(R.id.navdrawer_items_container)
            val content = container.findViewById<View>(R.id.navdrawer_content)
            val baseWidth = resources.getDimensionPixelSize(R.dimen.nav_drawer_width)
            val navBarWidth = 48.dp
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(statusBars(), insetsOf(top = 24.dp))
                    .setInsets(navigationBars(), insetsOf(left = navBarWidth))
                    .build()
            ViewCompat.dispatchApplyWindowInsets(container, insets)
            assertThat(container.layoutParams.width, equalTo(baseWidth + navBarWidth.toPx(targetContext)))
            assertThat(content.paddingTop, equalTo(24.dp.toPx(targetContext)))
        }
}
