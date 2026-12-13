// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.topbar

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.MenuItemCompat
import androidx.core.view.ViewCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.drawer.DrawerPalette
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.themedContext
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens.NavMode
import com.ichi2.testutils.windowInsetsOf
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MyTopAppBarViewTest : RobolectricTest() {
    @Test
    fun `navMode switches between CLOSE, BACK, and NONE`() {
        val bar = MyTopAppBarView(targetContext)
        bar.title = "Settings"
        assertThat(bar.title.toString(), equalTo("Settings"))
        assertThat(bar.navMode, equalTo(NavMode.BACK))

        bar.setNavigationMode(NavMode.CLOSE)
        assertThat(bar.navMode, equalTo(NavMode.CLOSE))

        bar.setNavigationMode(NavMode.NONE)
        assertThat(bar.navMode, equalTo(NavMode.NONE))
    }

    @Test
    fun `addActionIcon populates trailingSlot and clearActions removes it`() {
        val bar = MyTopAppBarView(targetContext)
        var clicked = false
        val action: ImageView =
            bar.addActionIcon(R.drawable.ic_settings_black, "Settings") {
                clicked = true
            }
        assertThat(bar.trailingSlot.childCount, equalTo(1))
        action.performClick()
        assertThat(clicked, equalTo(true))
        bar.clearActions()
        assertThat(bar.trailingSlot.childCount, equalTo(0))
    }

    @Test
    fun `top bar resolves background from active theme including E-Ink`() {
        val lightBar = MyTopAppBarView(DayTheme.LIGHT.themedContext(targetContext))
        assertThat((lightBar.background as ColorDrawable).color, equalTo(0xFFEEF3F1.toInt()))

        val darkCtx = NightTheme.DARK.themedContext(targetContext)
        val darkBar = MyTopAppBarView(darkCtx)
        assertThat((darkBar.background as ColorDrawable).color, equalTo(0xFF000000.toInt()))
        assertThat(DrawerPalette.color(targetContext, DrawerPalette.PAGE), equalTo(DrawerPalette.PAGE))
        assertThat(DrawerPalette.color(darkCtx, DrawerPalette.PAGE) to DrawerPalette.color(darkCtx, DrawerPalette.PAPER), equalTo(Color.BLACK to 0xFF1C1C1E.toInt()))

        val einkBar = MyTopAppBarView(DayTheme.EINK.themedContext(targetContext))
        assertThat((einkBar.background as ColorDrawable).color, equalTo(Color.WHITE))
    }

    @Test
    fun `top bar uses 44dp height, 4dp horizontal padding, 17sp bold title, and single statusBar inset`() {
        val bar = MyTopAppBarView(targetContext)
        val row = bar.getChildAt(0) as LinearLayout
        val titleColumn = row.getChildAt(1) as LinearLayout
        val titleView = titleColumn.getChildAt(0) as TextView

        assertThat(ShareStyleTokens.HT_44, equalTo(44))
        assertThat(ShareStyleTokens.FS_17, equalTo(17f))
        assertThat(row.layoutParams.height, equalTo(44.dp.toPx(targetContext)))
        assertThat(row.paddingStart, equalTo(4.dp.toPx(targetContext)))
        assertThat(row.paddingEnd, equalTo(4.dp.toPx(targetContext)))
        assertThat(bar.clipChildren, equalTo(false))
        assertThat(row.clipChildren, equalTo(false))
        assertThat(titleView.typeface, equalTo(Typeface.DEFAULT_BOLD))

        val insets = with(targetContext) { windowInsetsOf() }
        ViewCompat.dispatchApplyWindowInsets(bar, insets)
        assertThat(bar.paddingTop, equalTo(24.dp.toPx(targetContext)))
    }

    @Test
    fun `heightDp defaults to ht44 and updates row height when customized`() {
        val bar = MyTopAppBarView(targetContext)
        val row = bar.getChildAt(0) as LinearLayout

        assertThat(bar.heightDp, equalTo(44))
        assertThat(row.layoutParams.height, equalTo(44.dp.toPx(targetContext)))

        bar.heightDp = 56
        assertThat(bar.heightDp, equalTo(56))
        assertThat(row.layoutParams.height, equalTo(56.dp.toPx(targetContext)))
    }

    @Test
    fun `applyShareStyle consolidates Toolbar onto ht44, clBg, zero elevation, and unclipped children`() {
        for (ctx in listOf(
            DayTheme.LIGHT.themedContext(targetContext),
            NightTheme.DARK.themedContext(targetContext),
            DayTheme.EINK.themedContext(targetContext),
        )) {
            val container = FrameLayout(ctx)
            val toolbar = Toolbar(ctx)
            container.addView(toolbar)

            MyTopAppBarView.applyShareStyle(toolbar, container)

            val expectedBg = ShareStyleTokens.clBg(ctx)
            val expectedHeight = ShareStyleTokens.HT_44.dp.toPx(ctx)
            assertThat((container.background as ColorDrawable).color, equalTo(expectedBg))
            assertThat((toolbar.background as ColorDrawable).color, equalTo(expectedBg))
            assertThat(container.elevation, equalTo(0f))
            assertThat(toolbar.elevation, equalTo(0f))
            assertThat(container.clipChildren, equalTo(false))
            assertThat(toolbar.clipChildren, equalTo(false))
            assertThat(toolbar.minimumHeight, equalTo(expectedHeight))
            assertThat(toolbar.layoutParams.height, equalTo(expectedHeight))
        }
    }

    @Test
    fun `tintMenuIcons applies clTx tint to menu items with icons`() {
        val ctx = DayTheme.LIGHT.themedContext(targetContext)
        val toolbar = Toolbar(ctx)
        val withIcon = toolbar.menu.add(0, 1, 0, "Sync").setIcon(R.drawable.ic_sync)
        val withoutIcon = toolbar.menu.add(0, 2, 0, "Backup")

        MyTopAppBarView.tintMenuIcons(toolbar.menu, ctx)

        assertThat(MenuItemCompat.getIconTintList(withIcon)?.defaultColor, equalTo(ShareStyleTokens.clTx(ctx)))
        assertThat(MenuItemCompat.getIconTintList(withoutIcon), equalTo(null))
    }
}
