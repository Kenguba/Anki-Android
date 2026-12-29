// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.themedContext
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class CardInfoThemeInjectionTest : RobolectricTest() {
    @Test
    fun `card info css uses native layout without edge clipping and preserves stats table`() {
        val css = targetContext.assets.open(CardInfoWebViewClient.CARD_INFO_CSS_ASSET).bufferedReader().use { it.readText() }
        assertThat(css, containsString("--anki-surface"))
        assertThat(css, containsString("box-sizing:border-box"))
        assertThat(css, containsString("overflow-x:clip"))
        assertThat(css, not(containsString("overflow:visible")))
        assertThat(css, containsString("justify-content:flex-start;gap:6px"))
        assertThat(css, containsString("clip-path:inset(50%)"))
        assertThat(css, not(containsString("display:none")))
        assertThat(css, not(containsString(".ci-bt")))
        assertThat(css, containsString(".forgetting-curve .container{display:contents!important"))
        assertThat(css, containsString("var(--anki-pd)"))
        assertThat(css, containsString("var(--anki-fs-cap)"))
    }

    @Test
    fun `card info js is idempotent and uses kpi grid with progressbar`() {
        val js = targetContext.assets.open(CardInfoWebViewClient.CARD_INFO_JS_ASSET).bufferedReader().use { it.readText() }
        assertThat(js, containsString("__CI_INIT__"))
        assertThat(js, containsString("MutationObserver"))
        assertThat(js, containsString("ci-row"))
        assertThat(js, containsString("ci-sr-only"))
        assertThat(js, containsString("anki-kpi-grid"))
        assertThat(js, containsString("progressbar"))
    }

    @Test
    fun `buildConfigJson emits four localized native group titles without Overview`() {
        val g = JSONObject(CardInfoWebViewClient.buildConfigJson(targetContext)).getJSONArray("g")
        assertThat(g.length(), equalTo(4))
        assertThat(g.getString(0), containsString("Schedule"))
        assertThat(g.getString(0), not(containsString("Overview")))
        assertThat(g.getString(1), containsString("Time"))
        assertThat(g.getString(2), containsString("Card"))
        assertThat(g.getString(3), containsString("Review"))
    }

    @Test
    fun `onPageStarted injects only for internal pages`() {
        val ctx = NightTheme.DARK.themedContext(targetContext)
        val client = CardInfoWebViewClient(true, StatisticsWebViewClient.buildThemeCssVariables(ctx), """{"g":[],"m":{}}""")
        val internal = mock<WebView> { on { context } doReturn ctx }
        client.onPageStarted(internal, "${PostRequestBridge.BASE_URL}card-info/123", null)
        verify(internal, times(1)).evaluateJavascript(argThat<String> { contains(StatisticsWebViewClient.STYLE_ELEMENT_ID) }, anyOrNull())
        verify(internal, times(1)).evaluateJavascript(argThat<String> { contains(CardInfoWebViewClient.CARD_INFO_STYLE_ID) }, anyOrNull())
        verify(internal, times(1)).evaluateJavascript(argThat<String> { contains("__CI_CFG__") }, anyOrNull())

        val external = mock<WebView> { on { context } doReturn ctx }
        client.onPageStarted(external, "https://docs.ankiweb.net/", null)
        client.onPageStarted(external, null, null)
        verify(external, never()).evaluateJavascript(argThat<String> { contains(CardInfoWebViewClient.CARD_INFO_STYLE_ID) }, anyOrNull())
    }
}
