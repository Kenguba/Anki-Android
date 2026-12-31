// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.themedContext
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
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
        assertThat(css, containsString("#000000"))
        assertThat(css, containsString("#FFFFFF"))
        assertThat(css, containsString("#1C1C1E"))
        assertThat(css, containsString("border-radius: 24px"))
        assertThat(css, containsString("scrollbar-width: none"))
    }

    @Test
    fun `buildInjectThemeCssScript toggles night-mode class and injects style element`() {
        val lightScript = StatisticsWebViewClient.buildInjectThemeCssScript("body{}", isNightTheme = false)
        assertThat(lightScript, containsString("""classList.remove("night-mode")"""))
        assertThat(lightScript, containsString(StatisticsWebViewClient.STYLE_ELEMENT_ID))

        val darkScript = StatisticsWebViewClient.buildInjectThemeCssScript("body{}", isNightTheme = true)
        assertThat(darkScript, containsString("""classList.add("night-mode")"""))
    }

    @Test
    fun `buildThemeCssVariables resolves dynamic colors from active XML theme`() {
        val darkVars = StatisticsWebViewClient.buildThemeCssVariables(NightTheme.DARK.themedContext(targetContext))
        assertThat(darkVars, containsString("--anki-bg:#000000"))
        assertThat(darkVars, containsString("--anki-surface:#1C1C1E"))
        assertThat(darkVars, containsString("--anki-accent:#8CD5BF"))
        assertThat(darkVars, containsString("--anki-pd:16px"))
        assertThat(darkVars, containsString("--anki-fs-cap:12px"))
        assertThat(darkVars, containsString("--anki-du-fade:150ms"))

        val einkVars = StatisticsWebViewClient.buildThemeCssVariables(DayTheme.EINK.themedContext(targetContext))
        assertThat(einkVars, containsString("--anki-bg:#FFFFFF"))
        assertThat(einkVars, containsString("--anki-accent:#000000"))
    }

    @Test
    fun `onPageStarted injects theme css only for internal pages`() {
        val themedCtx = NightTheme.DARK.themedContext(targetContext)
        val client = StatisticsWebViewClient(isNightTheme = false)
        val internalWebView = mock<WebView> { on { context } doReturn themedCtx }
        client.onPageStarted(internalWebView, "${PostRequestBridge.BASE_URL}deck-options/1", null)
        verify(internalWebView, times(1)).evaluateJavascript(
            argThat<String> { contains(StatisticsWebViewClient.STYLE_ELEMENT_ID) },
            anyOrNull(),
        )
        verify(internalWebView, never()).evaluateJavascript(argThat { contains("__STATS_UI__") }, anyOrNull())

        val externalWebView = mock<WebView> { on { context } doReturn themedCtx }
        client.onPageStarted(externalWebView, "https://docs.ankiweb.net/deck-options.html", null)
        client.onPageStarted(externalWebView, null, null)
        verify(externalWebView, never()).evaluateJavascript(
            argThat<String> { contains(StatisticsWebViewClient.STYLE_ELEMENT_ID) },
            anyOrNull(),
        )
    }

    @Test
    fun `statistics theme css asset enforces responsive layout and filter wrapping rules`() {
        val css =
            targetContext.assets
                .open(StatisticsWebViewClient.STATS_THEME_CSS_ASSET)
                .bufferedReader()
                .use { it.readText() }
        assertThat(css, containsString("box-sizing: border-box;"))
        assertThat(css, containsString("overflow-x: clip;"))
        assertThat(css, containsString("main .container, main .container-fluid { padding: 0 !important; }"))
        assertThat(css, containsString(".card div[class*=\"graph-container\"]"))
        assertThat(css, containsString("max-width: 100% !important; height: auto !important;"))
        assertThat(css, containsString("overflow-wrap: anywhere;"))
        assertThat(css, containsString("flex-wrap: wrap !important;"))
        assertThat(css, containsString("white-space: nowrap !important;"))
        assertThat(css, containsString(".input-group { flex-wrap: wrap !important; gap: 8px !important; }"))
        assertThat(css, containsString("#statisticsSearchText { flex: 1 1 160px !important; min-width: 0 !important; }"))
        assertThat(css, containsString(".graphs-container"))
        assertThat(css, containsString(".range-box"))
        assertThat(css, containsString("var(--anki-pd)"))
        assertThat(css, containsString(".anki-seg-thumb"))
        assertThat(css, containsString("position:sticky!important;top:0!important"))
        assertThat(css, containsString(":is(.range-box,.graphs-container,.anki-seg,.anki-chk-pill)"))
        assertThat(css, containsString("minmax(0,1fr)"))
        assertThat(css, org.hamcrest.Matchers.not(containsString("anki-s31")))
        val js = targetContext.assets.open(StatisticsWebViewClient.STATS_UI_ENHANCE_JS_ASSET).bufferedReader().use { it.readText() }
        assertThat(js, containsString("__STATS_UI__"))
        assertThat(js, containsString("学习时长"))
        assertThat(js, containsString("熟练卡片正确率"))
        assertThat(js, containsString("innerWidth===lw"))
    }

    @Test
    fun `header 13 scroll-collapse and shared popover assets satisfy contract`() {
        val css = targetContext.assets.open(StatisticsWebViewClient.STATS_THEME_CSS_ASSET).bufferedReader().use { it.readText() }
        val js = targetContext.assets.open(StatisticsWebViewClient.STATS_UI_ENHANCE_JS_ASSET).bufferedReader().use { it.readText() }
        assertThat(css, containsString(".range-box.anki-f"))
        assertThat(css, containsString("translate3d(0,-100%,0)"))
        assertThat(css, containsString(".anki-ts"))
        assertThat(css, containsString(".anki-pop"))
        assertThat(css, containsString(".anki-pop.t::after"))
        assertThat(css, containsString(".anki-inf"))
        assertThat(js, containsString("__ANKI_POP__"))
        assertThat(js, containsString("anki-hr"))
        assertThat(js, containsString("anki-f"))
    }

    @Test
    fun `r42 jelly icon kpi and forecast 5-col contract`() {
        val css = targetContext.assets.open(StatisticsWebViewClient.STATS_THEME_CSS_ASSET).bufferedReader().use { it.readText() }
        val js = targetContext.assets.open(StatisticsWebViewClient.STATS_UI_ENHANCE_JS_ASSET).bufferedReader().use { it.readText() }
        assertThat(css, containsString("overscroll-behavior:none;touch-action:pan-y;overflow-x: clip;max-width:100%;-webkit-text-size-adjust:100%;"))
        assertThat(js, containsString("u=r.top>h+16"))
        assertThat(js, containsString("l.dataset.ankiR=1"))
        assertThat(js, containsString("Q(\"#statisticsSearchText\",p)"))
        assertThat(css, containsString("div:has(>#statisticsSearchText)"))
        assertThat(css, containsString(".anki-hr{display:inline-flex!important;gap:6px"))
        assertThat(js, containsString("(?:没有|尚未)学习"))
        assertThat(js, containsString("length<=16"))
    }

    @Test
    fun `safe webview layout disables stretch overscroll by default`() {
        val layout = com.ichi2.anki.workarounds.SafeWebViewLayout(targetContext)
        val child = layout.getChildAt(0)
        assertThat(child.overScrollMode, org.hamcrest.Matchers.`is`(android.view.View.OVER_SCROLL_NEVER))
    }

    @Test
    fun `r46 today zero-data 9-cell and option 01 header calendar contract`() {
        val css = targetContext.assets.open(StatisticsWebViewClient.STATS_THEME_CSS_ASSET).bufferedReader().use { it.readText() }
        val js = targetContext.assets.open(StatisticsWebViewClient.STATS_UI_ENHANCE_JS_ASSET).bufferedReader().use { it.readText() }
        assertThat(js, containsString("return K.map((l,i)=>[l,\"0\",i>7])"))
        assertThat(js, containsString("hd=(c,x)=>"))
        assertThat(js, containsString("s.getBBox()"))
        assertThat(js, containsString("anki-cal-yr"))
        assertThat(css, containsString(".anki-cal-hd .anki-seg"))
        assertThat(css, containsString(".anki-cal-yr"))
        assertThat(css, org.hamcrest.Matchers.not(containsString(".btn-group")))
        assertThat(js, containsString("\"卡片记忆可提取性\":\"记忆提取\"")); assertThat(js, containsString("\"卡片记忆稳定期\":\"记忆稳定期\""))
        assertThat(js, org.hamcrest.Matchers.not(containsString("卡片记忆稳定性"))); assertThat(js, containsString("viewBox=\"2 2 20 20\""))
        assertThat(css, containsString(".range-box>.spin{display:none!important}")); assertThat(css, containsString("font-size:17px!important"))
        assertThat(css, containsString("height:24px")); assertThat(css, containsString("width:17px"))
        assertThat(css, containsString("clip-path:inset(50%)")); assertThat(css, containsString("height:28px"))
        assertThat(css, containsString("padding:2px!important")); assertThat(css, org.hamcrest.Matchers.not(containsString("transform:translateY(1px)")))
        assertThat(css, org.hamcrest.Matchers.not(containsString(".nav-tabs"))); assertThat(css, org.hamcrest.Matchers.not(containsString(".accordion-button")))
        assertThat(js, containsString("记忆保留率|True Retention")); assertThat(js, containsString("重新学习|学习|复习|已筛选"))
        assertThat(css, containsString("anki-seg-chk{margin-right:2px")); assertThat(css, containsString("font-size:10px;"))
        assertThat(css, containsString("width:1%!important;white-space:nowrap")); assertThat(js, containsString("nth-last-child(2)"))
        assertThat(css, containsString("border-radius:10px!important;gap:2px!important")); assertThat(css, containsString("padding:0 10px!important;margin:0 0 0 auto!important"))
        assertThat(css, containsString(".anki-cal-hd:has(>.anki-chk-pill){flex-wrap:wrap!important;gap:6px!important}"))
        assertThat(js, containsString(".anki-chk-pill.anki-wide")); assertThat(js, containsString("""replace(/\s*[:：]\s*$/,"")"""))
    }
}
