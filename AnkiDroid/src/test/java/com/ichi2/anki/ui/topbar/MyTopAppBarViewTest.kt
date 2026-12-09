// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.topbar

import android.widget.ImageView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens.NavMode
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
}
