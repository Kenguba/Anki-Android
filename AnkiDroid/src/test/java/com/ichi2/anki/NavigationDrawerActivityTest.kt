// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.ScrollView
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.navigationBars
import androidx.core.view.WindowInsetsCompat.Type.statusBars
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.dialogs.help.HelpDialog
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DrawerMode
import com.ichi2.testutils.insetsOf
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.closeTo
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NavigationDrawerActivityTest : RobolectricTest() {
    @Test
    fun `drawer renders strictly 6 card rows without scrollbars or bottom nav ID collision`() =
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
                    R.id.nav_drawer_settings,
                    R.id.nav_touch_zone_settings,
                    R.id.nav_study_screen,
                    R.id.nav_controls_settings,
                    R.id.nav_accessibility_settings,
                    R.id.nav_reviewing_settings,
                    R.id.nav_settings,
                )
            rowIds.forEach { id ->
                assertThat(container.findViewById<View>(id), notNullValue())
            }
            assertThat(container.findViewById<View>(R.id.nav_browser), nullValue())
            assertThat(container.findViewById<View>(R.id.nav_stats), nullValue())
            assertThat(container.findViewById<View>(R.id.nav_decks).isSelected, equalTo(true))
        }

    @Test
    fun `clicking drawer settings keeps drawer open and destroys cleanly`() {
        setIntroductionSlidesShown(true)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val activity = controller.get()
        activity.drawerLayout.openDrawer(GravityCompat.START, false)
        activity.findViewById<View>(R.id.nav_drawer_settings).performClick()
        assertThat(activity.isDrawerOpen, equalTo(true))
        controller.pause().stop().destroy()
        advanceRobolectricLooper()
        assertThat(activity.isDestroyed, equalTo(true))
    }

    @Test
    fun `help dialog show listener does not install first page after state is saved`() {
        setIntroductionSlidesShown(true)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val activity = controller.get()
        HelpDialog.newHelpInstance().show(activity.supportFragmentManager, null)
        // the show transaction executes synchronously, but under the PAUSED looper the
        // dialog's MSG_SHOW is still queued, so its first page is not installed yet
        val helpDialog =
            activity.supportFragmentManager.fragments
                .filterIsInstance<HelpDialog>()
                .singleOrNull()
        assertThat(helpDialog, notNullValue())
        val dialog = helpDialog!!
        assertThat(dialog.isAdded, equalTo(true))
        assertThat(dialog.childFragmentManager.fragments.isEmpty(), equalTo(true))
        controller.pause().saveInstanceState(Bundle()).stop()
        // the dialog is still added, but its child manager's state has now been saved
        assertThat(dialog.isAdded, equalTo(true))
        assertThat(dialog.childFragmentManager.isStateSaved, equalTo(true))
        assertThat(dialog.childFragmentManager.fragments.isEmpty(), equalTo(true))
        // MSG_SHOW finally dispatches: the listener must bail out instead of committing
        // the first page into a state-saved child fragment manager
        advanceRobolectricLooper()
        assertThat(dialog.childFragmentManager.fragments.isEmpty(), equalTo(true))
        controller.destroy()
        advanceRobolectricLooper()
        assertThat(activity.isDestroyed, equalTo(true))
    }

    @Test
    fun `start system bar inset widens drawer container and pads content`() =
        deckPicker {
            Prefs.drawerMode = DrawerMode.PUSH
            val container = findViewById<View>(R.id.navdrawer_items_container)
            val content = container.findViewById<View>(R.id.navdrawer_content)
            val viewport = drawerLayout.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val baseWidth = viewport * Prefs.drawerRatio(DrawerMode.PUSH) / 100
            val navBarWidth = 48.dp
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(statusBars(), insetsOf(top = 24.dp))
                    .setInsets(navigationBars(), insetsOf(left = navBarWidth))
                    .build()
            ViewCompat.dispatchApplyWindowInsets(container, insets)
            val expected = (baseWidth + navBarWidth.toPx(targetContext)).coerceAtMost(viewport)
            assertThat(container.layoutParams.width, equalTo(expected))
            assertThat(content.paddingTop, equalTo(24.dp.toPx(targetContext)))
        }

    @Test
    fun `full page is the default mode and ratios default to jpdict values`() =
        deckPicker {
            assertThat(Prefs.drawerMode, equalTo(DrawerMode.FULL_PAGE))
            assertThat(Prefs.drawerRatio(DrawerMode.FULL_PAGE), equalTo(100))
            assertThat(Prefs.drawerRatio(DrawerMode.OVERLAY), equalTo(90))
            assertThat(Prefs.drawerRatio(DrawerMode.PUSH), equalTo(90))
        }

    @Test
    fun `push mode translates content at 1x scale on drawer slide`() =
        deckPicker {
            Prefs.drawerMode = DrawerMode.PUSH
            val container = findViewById<View>(R.id.navdrawer_items_container)
            val content = drawerLayout.getChildAt(0)
            drawerToggle.onDrawerSlide(container, 0.5f)
            assertThat(content.translationX.toDouble(), closeTo((container.layoutParams.width * 0.5f).toDouble(), 0.01))
            assertThat(content.scaleX, equalTo(1f))
            drawerToggle.onDrawerClosed(container)
            assertThat(content.translationX, equalTo(0f))
            assertThat(content.scaleX, equalTo(1f))
        }

    @Test
    fun `overlay mode keeps content translation at zero and scales content during slide`() =
        deckPicker {
            Prefs.drawerMode = DrawerMode.OVERLAY
            val container = findViewById<View>(R.id.navdrawer_items_container)
            val content = drawerLayout.getChildAt(0)
            drawerToggle.onDrawerSlide(container, 0.75f)
            assertThat(content.translationX, equalTo(0f))
            assertThat(content.scaleX.toDouble(), closeTo((1f - 0.14f * 0.75f).toDouble(), 0.0001))
        }

    @Test
    fun `full page mode matches viewport width without inset overflow`() =
        deckPicker {
            Prefs.drawerMode = DrawerMode.FULL_PAGE
            val container = findViewById<View>(R.id.navdrawer_items_container)
            val viewport = drawerLayout.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val insets =
                WindowInsetsCompat
                    .Builder()
                    .setInsets(navigationBars(), insetsOf(left = 48.dp))
                    .build()
            ViewCompat.dispatchApplyWindowInsets(container, insets)
            assertThat(container.layoutParams.width, equalTo(viewport))
        }

    @Test
    fun `closable drawer layout remeasures drawer wider than 64dp min margin`() =
        deckPicker {
            val width = 400
            val height = 800
            val container = findViewById<View>(R.id.navdrawer_items_container)
            container.layoutParams.width = width
            drawerLayout.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY),
            )
            assertThat(container.measuredWidth, equalTo(width))
        }

    @Test fun `drawer bottom bar padding and inset`() = deckPicker {
        val bar = findViewById<View>(R.id.navdrawer_bottom_bar); val m = resources.getDimensionPixelSize(R.dimen.nav_drawer_card_margin)
        assertThat(bar.paddingBottom, equalTo(m))
        ViewCompat.dispatchApplyWindowInsets(findViewById(R.id.navdrawer_items_container), WindowInsetsCompat.Builder().setInsets(navigationBars(), insetsOf(bottom = 48.dp)).build())
        assertThat(bar.paddingLeft, equalTo(m)); assertThat(bar.paddingRight, equalTo(m)); assertThat(bar.paddingBottom, equalTo(m + 48.dp.toPx(this)))
    }
    @Test fun `sync before more and light page background`() = deckPicker {
        val row = findViewById<android.widget.LinearLayout>(R.id.deckpicker_view).getChildAt(0) as android.widget.LinearLayout
        val more = row.getChildAt(2) as android.widget.TextView
        assertThat(more.text.toString(), equalTo("⋯"))
        assertThat((row.getChildAt(1).layoutParams as android.widget.LinearLayout.LayoutParams).marginEnd > 0, equalTo(true))
        assertThat((more.layoutParams as android.widget.LinearLayout.LayoutParams).marginEnd, equalTo(0))
        assertThat((window.decorView.background as? android.graphics.drawable.ColorDrawable)?.color, equalTo(-1))
    }
}
