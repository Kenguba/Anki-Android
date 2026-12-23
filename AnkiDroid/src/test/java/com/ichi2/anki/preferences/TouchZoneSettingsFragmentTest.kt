// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.res.Configuration
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.drawer.TouchZoneConfig
import com.ichi2.anki.drawer.TouchZonePage
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import com.ichi2.anki.preferences.TouchZoneSettingsFragment as F

@RunWith(AndroidJUnit4::class)
class TouchZoneSettingsFragmentTest : RobolectricTest() {
    @Test
    fun `Jmail 1to1 constants formatting and zh-rCN strings`() {
        assertThat(F.ACCENT_BLUE, equalTo(TouchZoneConfig.ACCENT_BLUE))
        assertThat(F.CARD_RADIUS_DP, equalTo(10f))
        assertThat(F.CARD_GAP_DP, equalTo(10))
        assertThat(F.CARD_SELECTED_ELEVATION_DP, equalTo(6f))
        assertThat(F.DESC_GAP_DP, equalTo(4))
        assertThat(F.GLOW_FADE_MS, equalTo(300L))
        assertThat(F.STEP_HAPTIC_MS, equalTo(45L))
        assertThat(F.NO_SELECTION, equalTo("__none__"))
        assertThat(F.formatZeta(0.88f), equalTo("0.88"))
        assertThat(F.formatOmega(7.1f), equalTo("7.1"))
        assertThat(TouchZonePage.entries.size, equalTo(3))
        val cfg = Configuration(targetContext.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        val zh = targetContext.createConfigurationContext(cfg).resources
        assertThat(zh.getString(R.string.tz_global), equalTo("全局默认"))
        assertThat(zh.getString(R.string.tz_spring), equalTo("弹簧"))
        assertThat(zh.getString(R.string.tz_entry), equalTo("边缘触控"))
        assertThat(zh.getString(R.string.tz_reset), equalTo("恢复跟随全局"))
    }
}
