// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.previewer

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.junit.Test
import java.io.File

class DebugConsoleModeTest {
    @Test
    fun normalizeDebugConsoleModeDefaultsToNone() {
        assertThat(normalizeDebugConsoleMode(null), equalTo(DEBUG_CONSOLE_NONE))
        assertThat(normalizeDebugConsoleMode(""), equalTo(DEBUG_CONSOLE_NONE))
        assertThat(normalizeDebugConsoleMode("invalid"), equalTo(DEBUG_CONSOLE_NONE))
        assertThat(normalizeDebugConsoleMode("vconsole"), equalTo(DEBUG_CONSOLE_VCONSOLE))
        assertThat(normalizeDebugConsoleMode("eruda"), equalTo(DEBUG_CONSOLE_ERUDA))
    }

    @Test
    fun shouldInjectDebugConsoleBootstrapSkipsNoneMode() {
        assertThat(shouldInjectDebugConsoleBootstrap(null), equalTo(false))
        assertThat(shouldInjectDebugConsoleBootstrap(DEBUG_CONSOLE_NONE), equalTo(false))
        assertThat(shouldInjectDebugConsoleBootstrap(DEBUG_CONSOLE_VCONSOLE), equalTo(true))
        assertThat(shouldInjectDebugConsoleBootstrap(DEBUG_CONSOLE_ERUDA), equalTo(true))
    }

    @Test
    fun stripCardDebugConsoleScriptsRemovesTemplateTailInjectionsOnly() {
        val html =
            """
            <div id="word">hello vconsole note</div>
            <script>document.getElementById("word").textContent = "ok";</script>
            <script src="https://unpkg.com/vconsole@latest/dist/vconsole.min.js"></script>
            <script>var vConsole = new window.VConsole();</script>
            <script src="_eruda.js"></script>
            <script>eruda.init();</script>
            """.trimIndent()
        val stripped = stripCardDebugConsoleScripts(html)
        assertThat(stripped, containsString("hello vconsole note"))
        assertThat(stripped, containsString("document.getElementById(\"word\").textContent = \"ok\";"))
        assertThat(stripped, not(containsString("vconsole.min.js")))
        assertThat(stripped, not(containsString("new window.VConsole()")))
        assertThat(stripped, not(containsString("_eruda.js")))
        assertThat(stripped, not(containsString("eruda.init()")))
    }

    @Test
    fun stripCardDebugConsoleScriptsPreservesMixedBusinessScript() {
        val mixed = "<script>document.getElementById('a').innerHTML='x'; new VConsole();</script>"
        assertThat(stripCardDebugConsoleScripts(mixed), equalTo(mixed))
    }

    @Test
    fun isBlockedThirdPartyDebugConsoleUrlEnforcesPinnedModeOnly() {
        val templateCdn = "https://unpkg.com/vconsole@latest/dist/vconsole.min.js"
        val localMedia = "https://appassets.androidplatform.net/_vconsole.min.js"
        val normalJs = "https://appassets.androidplatform.net/_card_helper.js"

        assertThat(isBlockedThirdPartyDebugConsoleUrl(templateCdn, DEBUG_CONSOLE_NONE), equalTo(true))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(localMedia, DEBUG_CONSOLE_NONE), equalTo(true))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(VCONSOLE_CDN_PRIMARY, DEBUG_CONSOLE_NONE), equalTo(true))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(VCONSOLE_CDN_PRIMARY, DEBUG_CONSOLE_VCONSOLE), equalTo(false))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(VCONSOLE_CDN_FALLBACK, DEBUG_CONSOLE_VCONSOLE), equalTo(false))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(ERUDA_CDN_PRIMARY, DEBUG_CONSOLE_VCONSOLE), equalTo(true))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(ERUDA_CDN_PRIMARY, DEBUG_CONSOLE_ERUDA), equalTo(false))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(ERUDA_CDN_FALLBACK, DEBUG_CONSOLE_ERUDA), equalTo(false))
        assertThat(isBlockedThirdPartyDebugConsoleUrl(normalJs, DEBUG_CONSOLE_NONE), equalTo(false))
    }

    @Test
    fun bootstrapScriptDefersNetworkLoadUntilAfterWindowLoadWithTimeout() {
        val script =
            listOf(
                File("src/main/assets/scripts/debug_console_bootstrap.js"),
                File("AnkiDroid/src/main/assets/scripts/debug_console_bootstrap.js"),
            ).first(File::exists).readText()
        assertThat(script, containsString("""window.addEventListener("load""""))
        assertThat(script, containsString("setTimeout(fn, 0)"))
        assertThat(script, containsString("LOAD_TIMEOUT_MS"))
        assertThat(script, containsString("s.async = true"))
    }
}
