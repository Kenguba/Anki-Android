// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StatisticsThemeInjectionTest : RobolectricTest() {
    @Test
    fun `statistics theme css asset contains Emerald Sage light and dark tokens`() {
        val css =
            targetContext.assets
                .open(StatisticsWebViewClient.STATS_THEME_CSS_ASSET)
                .bufferedReader()
                .use { it.readText() }
        assertThat(css, containsString("#0B6B53"))
        assertThat(css, containsString("#8CD5BF"))
        assertThat(css, containsString("#EEF3F1"))
        assertThat(css, containsString("#111514"))
        assertThat(css, containsString("#FFFFFF"))
        assertThat(css, containsString("#1A201E"))
        assertThat(css, containsString("border-radius: 24px"))
    }

    @Test
    fun `buildInjectThemeCssScript toggles night-mode class and injects style element`() {
        val lightScript = StatisticsWebViewClient.buildInjectThemeCssScript("body{}", isNightTheme = false)
        assertThat(lightScript, containsString("""classList.remove("night-mode")"""))
        assertThat(lightScript, containsString(StatisticsWebViewClient.STYLE_ELEMENT_ID))

        val darkScript = StatisticsWebViewClient.buildInjectThemeCssScript("body{}", isNightTheme = true)
        assertThat(darkScript, containsString("""classList.add("night-mode")"""))
    }
}
