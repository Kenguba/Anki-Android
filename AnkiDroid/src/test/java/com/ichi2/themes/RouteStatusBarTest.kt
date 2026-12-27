// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.themes

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.core.view.WindowInsetsControllerCompat
import androidx.fragment.app.FragmentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric

@RunWith(AndroidJUnit4::class)
class RouteStatusBarTest : RobolectricTest() {
    @Test
    fun `applyRouteStatusBar derives icon polarity from luminance and paints root`() {
        val act = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
        val root = View(act)
        val green = Color.rgb(0x16, 0xA3, 0x4A)

        act.applyRouteStatusBar(green, root)
        assertThat(act.window.statusBarColor, equalTo(Color.TRANSPARENT))
        assertThat(WindowInsetsControllerCompat(act.window, act.window.decorView).isAppearanceLightStatusBars, equalTo(false))
        assertThat((root.background as ColorDrawable).color, equalTo(green))

        act.applyRouteStatusBar(Color.WHITE, root)
        assertThat(WindowInsetsControllerCompat(act.window, act.window.decorView).isAppearanceLightStatusBars, equalTo(true))
        assertThat((root.background as ColorDrawable).color, equalTo(Color.WHITE))
    }

    @Test
    fun `parseCssRgb parses rgb and rgba strings`() {
        assertThat(parseCssRgb("\"rgb(255, 255, 255)\""), equalTo(Color.WHITE))
        assertThat(parseCssRgb("\"rgba(22, 163, 74, 1)\""), equalTo(Color.rgb(22, 163, 74)))
        assertThat(parseCssRgb("\"rgba(0, 0, 0, 0)\""), nullValue())
        assertThat(parseCssRgb("\"\""), nullValue())
        assertThat(parseCssRgb(null), nullValue())
    }
}
