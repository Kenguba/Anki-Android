// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.previewer

import android.content.Context
import android.view.ViewGroup.MarginLayoutParams
import androidx.appcompat.widget.ThemeUtils
import androidx.core.view.updateLayoutParams
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.ShapeAppearanceModel
import com.ichi2.anki.LanguageUtils
import com.ichi2.anki.common.android.appContext
import com.ichi2.anki.libanki.CardOrdinal
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.FrameStyle
import com.ichi2.themes.Themes
import com.ichi2.utils.toRGBHex
import org.intellij.lang.annotations.Language
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

internal const val BASE_STYLESHEETS_CSS = """@layer anki-base;
@import url("file:///android_asset/backend/css/root-vars.css") layer(anki-base);
@import url("file:///android_asset/backend/css/reviewer.css") layer(anki-base);
@import url("file:///android_asset/ankidroid.css") layer(anki-base);"""

/**
 * Not exactly equal to anki's stdHtml. Some differences:
 * * `ankidroid.css` and `ankidroid-cardviewer.js` are added
 *
 * Aimed to be used only for reviewing/previewing cards
 *
 * @param extraJsAssets paths of additional Javascript assets
 * in the `android_assets` folder to be included
 */
@Language("HTML")
fun stdHtml(
    context: Context = appContext,
    extraJsAssets: List<String> = emptyList(),
    nightMode: Boolean = false,
    debugConsoleMode: String? = null,
): String {
    val languageDirectionality = if (LanguageUtils.appLanguageIsRTL()) "rtl" else "ltr"
    val baseTheme = if (nightMode) "dark" else "light"
    val kv = injectionParams(context)
    val docClass = if (nightMode) sanitizeNightClasses(kv["nightClasses"]) else ""
    val kvFontScale = sanitizeFontScale(kv["fontScale"])
    val kvCanvas = sanitizeCanvasColor(kv["canvasColor"])
    val kvCss = listOfNotNull(
        kvFontScale.takeIf { it != 100 }?.let { "html { font-size: $it%; }" },
        kvCanvas.takeIf { it.isNotEmpty() }?.let { ":root { --canvas: $it; }" },
    ).joinToString("\n")

    val colors = rootColorsCss(nightMode) { attr -> ThemeUtils.getThemeAttrColor(context, attr) }
    // Preserve the system font size while scaling text and em-based layout together.
    val fontScale = context.resources.configuration.fontScale
    val fontScaleCss = if (fontScale != 1f) "html { zoom: $fontScale }" else ""
    val imgZoom = Prefs.imageZoom.coerceIn(50, 300)
    val imgZoomCss = if (imgZoom != 100) "img { zoom: $imgZoom%; }" else ""

    val resolvedDebugMode = debugConsoleMode?.let(::normalizeDebugConsoleMode)
    val injectDebugBootstrap = shouldInjectDebugConsoleBootstrap(resolvedDebugMode)
    val debugAttr = if (injectDebugBootstrap) """ data-debug-console="$resolvedDebugMode"""" else ""
    val jsAssets: List<String> =
        listOf(
            "backend/js/jquery.min.js",
            "backend/js/reviewer.js",
            "scripts/ankidroid-cardviewer.js",
        ) + extraJsAssets + listOfNotNull("scripts/debug_console_bootstrap.js".takeIf { injectDebugBootstrap })
    val jsTxt =
        jsAssets.joinToString("\n") {
            """<script src="file:///android_asset/$it"></script>"""
        }

    return """
        <!DOCTYPE html>
        <html class="$docClass" dir="$languageDirectionality" data-bs-theme="$baseTheme"$debugAttr>
        <head>
            <title>AnkiDroid</title>
            <style>
                $BASE_STYLESHEETS_CSS
                .night-mode button { --canvas: #606060; --fg: #eee; }
                $colors
                $fontScaleCss
                $imgZoomCss
                $kvCss
            </style>
        </head>
        <body class="${bodyClass()}">
            <div id="qa" dir="auto"></div>
            $jsTxt
        </body>
        </html>
        """.trimIndent()
}

internal fun rootColorsCss(
    nightMode: Boolean,
    resolveColor: (attr: Int) -> Int,
): String {
    val rootNightMode = if (nightMode) "[class*=night-mode]" else ""
    val canvasColor = resolveColor(android.R.attr.colorBackground).toRGBHex()
    val fgColor = resolveColor(android.R.attr.textColor).toRGBHex()
    val themeColors =
        listOf(
            "primary" to AppCompatR.attr.colorPrimary,
            "on-primary" to MaterialR.attr.colorOnPrimary,
            "secondary" to MaterialR.attr.colorSecondary,
            "on-secondary" to MaterialR.attr.colorOnSecondary,
            "surface" to MaterialR.attr.colorSurface,
            "on-surface" to MaterialR.attr.colorOnSurface,
            "background" to android.R.attr.colorBackground,
            "on-background" to MaterialR.attr.colorOnBackground,
        ).joinToString(" ") { (name, attr) ->
            "--ankidroid-color-$name: ${resolveColor(attr).toRGBHex()};"
        }
    return ":root$rootNightMode { --canvas: $canvasColor; --fg: $fgColor; $themeColors }"
}

/**
 * "mathjax-rendered" is a legacy class kept only to support old note types.
 *
 * @return body classes used when showing a card
 */
fun bodyClassForCardOrd(
    cardOrd: CardOrdinal,
    nightMode: Boolean = Themes.isNightTheme,
): String = "card card${cardOrd + 1} ${bodyClass(nightMode)} mathjax-rendered"

private fun bodyClass(nightMode: Boolean = Themes.isNightTheme): String = listOfNotNull("nightMode night_mode".takeIf { nightMode }, "vertically_centered".takeIf { Prefs.centerVertically }).joinToString(" ")

fun MaterialCardView.setFrameStyle() {
    if (Prefs.frameStyle == FrameStyle.BOX) {
        updateLayoutParams<MarginLayoutParams> {
            leftMargin = 0
            rightMargin = 0
        }
        cardElevation = 0F
        shapeAppearanceModel = ShapeAppearanceModel() // Remove corners
        strokeWidth = 0
    }
}

internal const val DEFAULT_NIGHT_CLASSES = "night-mode nightMode night_mode"
private val CSS_CLASS_RE = Regex("[A-Za-z0-9_-]+")
private val HEX_COLOR_RE = Regex("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")

fun parseInjectionParams(raw: String?): Map<String, String> =
    raw?.lineSequence()
        ?.mapNotNull { line -> line.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }
        ?.toMap()
        ?: emptyMap()

fun sanitizeNightClasses(raw: String?): String =
    raw?.let { CSS_CLASS_RE.findAll(it).joinToString(" ") { m -> m.value } }?.ifEmpty { DEFAULT_NIGHT_CLASSES } ?: DEFAULT_NIGHT_CLASSES

fun sanitizeFontScale(raw: String?): Int = raw?.toIntOrNull()?.coerceIn(50, 300) ?: 100

fun sanitizeCanvasColor(raw: String?): String = raw?.trim()?.takeIf { HEX_COLOR_RE.matches(it) } ?: ""

fun injectionParams(context: Context): Map<String, String> =
    parseInjectionParams(androidx.preference.PreferenceManager.getDefaultSharedPreferences(context).getString("injectionParams", null))

const val DEBUG_CONSOLE_NONE = "none"
const val DEBUG_CONSOLE_VCONSOLE = "vconsole"
const val DEBUG_CONSOLE_ERUDA = "eruda"

internal const val VCONSOLE_CDN_PRIMARY = "https://cdn.jsdelivr.net/npm/vconsole@3.15.1/dist/vconsole.min.js?ankidroid_debug=1"
internal const val VCONSOLE_CDN_FALLBACK = "https://unpkg.com/vconsole@3.15.1/dist/vconsole.min.js?ankidroid_debug=1"
internal const val ERUDA_CDN_PRIMARY = "https://cdn.jsdelivr.net/npm/eruda@3.4.3/eruda.js?ankidroid_debug=1"
internal const val ERUDA_CDN_FALLBACK = "https://unpkg.com/eruda@3.4.3/eruda.js?ankidroid_debug=1"

private val DEBUG_SRC_RE = Regex("\\bsrc\\s*=\\s*['\"]?[^'\"\\s>]*(?:vconsole|eruda)[^'\"\\s>]*", RegexOption.IGNORE_CASE)
private val DEBUG_INLINE_RE = Regex("(?:new\\s+(?:window\\.|globalThis\\.)?VConsole\\b|eruda\\.init\\b|createElement\\s*\\(\\s*['\"]script['\"]\\s*\\))", RegexOption.IGNORE_CASE)
private val CARD_LOGIC_RE = Regex("(?:ankidroid\\b|playAudio|innerHTML|textContent|addEventListener\\s*\\(\\s*['\"]click)", RegexOption.IGNORE_CASE)
private val DEBUG_URL_RE = Regex("(?:^|[/_.-])(?:vconsole|eruda)(?:[._@-][^/?#]*)?\\.(?:js|css)(?:\\?|#|$)", RegexOption.IGNORE_CASE)

fun normalizeDebugConsoleMode(raw: String?): String =
    when (raw) {
        DEBUG_CONSOLE_VCONSOLE -> DEBUG_CONSOLE_VCONSOLE
        DEBUG_CONSOLE_ERUDA -> DEBUG_CONSOLE_ERUDA
        else -> DEBUG_CONSOLE_NONE
    }

/** Only injects `debug_console_bootstrap.js` when an active online console (`vconsole` or `eruda`) is selected. */
fun shouldInjectDebugConsoleBootstrap(mode: String?): Boolean =
    mode == DEBUG_CONSOLE_VCONSOLE || mode == DEBUG_CONSOLE_ERUDA

private fun findDebugKeyword(s: String, from: Int): Int {
    val v = s.indexOf("vconsole", from, ignoreCase = true)
    val e = s.indexOf("eruda", from, ignoreCase = true)
    return when {
        v < 0 -> e
        e < 0 -> v
        else -> minOf(v, e)
    }
}

/** Removes standalone vConsole/Eruda script tags via linear keyword lookup without full-card regex scans. */
fun stripCardDebugConsoleScripts(html: String): String {
    var hit = findDebugKeyword(html, 0)
    if (hit < 0) return html
    var out: StringBuilder? = null
    var cursor = 0
    while (hit >= 0) {
        val open = html.lastIndexOf("<script", hit, ignoreCase = true)
        val openEnd = if (open >= cursor) html.indexOf('>', open + 7) else -1
        val close = if (openEnd >= 0) html.indexOf("</script>", openEnd + 1, ignoreCase = true) else -1
        if (open >= cursor && openEnd in (open + 7)..<close && hit < close) {
            val tagEnd = close + 9
            val isScriptTag = open + 7 == openEnd || !html[open + 7].isLetterOrDigit()
            val attrs = html.substring(open + 7, openEnd)
            val body = html.substring(openEnd + 1, close)
            val strip =
                isScriptTag && (
                    DEBUG_SRC_RE.containsMatchIn(attrs) ||
                        (body.length <= 1200 && DEBUG_INLINE_RE.containsMatchIn(body) && !CARD_LOGIC_RE.containsMatchIn(body))
                    )
            if (strip) {
                if (out == null) out = StringBuilder(html.length)
                out.append(html, cursor, open)
                cursor = tagEnd
            }
            hit = findDebugKeyword(html, tagEnd)
        } else {
            hit = findDebugKeyword(html, hit + 5)
        }
    }
    return out?.append(html, cursor, html.length)?.toString() ?: html
}

/** Blocks third-party/template vConsole or Eruda requests while allowing only the active mode's pinned official CDN URLs. */
fun isBlockedThirdPartyDebugConsoleUrl(url: String, debugConsoleMode: String): Boolean {
    if (!url.contains("vconsole", ignoreCase = true) && !url.contains("eruda", ignoreCase = true)) return false
    if (!DEBUG_URL_RE.containsMatchIn(url)) return false
    val allowed =
        when (normalizeDebugConsoleMode(debugConsoleMode)) {
            DEBUG_CONSOLE_VCONSOLE -> url == VCONSOLE_CDN_PRIMARY || url == VCONSOLE_CDN_FALLBACK
            DEBUG_CONSOLE_ERUDA -> url == ERUDA_CDN_PRIMARY || url == ERUDA_CDN_FALLBACK
            else -> false
        }
    return !allowed
}
