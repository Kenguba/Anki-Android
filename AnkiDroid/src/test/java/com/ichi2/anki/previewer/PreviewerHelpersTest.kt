// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.previewer

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

class PreviewerHelpersTest {
    private val colors =
        mapOf(
            android.R.attr.colorBackground to 0xFF000001.toInt(),
            android.R.attr.textColor to 0xFF000002.toInt(),
            AppCompatR.attr.colorPrimary to 0xFF000003.toInt(),
            MaterialR.attr.colorOnPrimary to 0xFF000004.toInt(),
            MaterialR.attr.colorSecondary to 0xFF000005.toInt(),
            MaterialR.attr.colorOnSecondary to 0xFF000006.toInt(),
            MaterialR.attr.colorSurface to 0xFF000009.toInt(),
            MaterialR.attr.colorOnSurface to 0xFF00000A.toInt(),
            MaterialR.attr.colorOnBackground to 0xFF00000B.toInt(),
        )

    private fun resolveColor(attr: Int): Int = colors.getValue(attr)

    @Test
    fun `day mode targets plain root`() {
        val css = rootColorsCss(nightMode = false, ::resolveColor)
        assertTrue(css.startsWith(":root {"), css)
    }

    @Test
    fun `night mode targets night-mode root`() {
        val css = rootColorsCss(nightMode = true, ::resolveColor)
        assertTrue(css.startsWith(":root[class*=night-mode] {"), css)
    }

    @Test
    fun `variables are resolved from the matching theme attributes`() {
        val expected =
            mapOf(
                "--canvas" to "#000001",
                "--fg" to "#000002",
                "--ankidroid-color-primary" to "#000003",
                "--ankidroid-color-on-primary" to "#000004",
                "--ankidroid-color-secondary" to "#000005",
                "--ankidroid-color-on-secondary" to "#000006",
                "--ankidroid-color-surface" to "#000009",
                "--ankidroid-color-on-surface" to "#00000A",
                "--ankidroid-color-background" to "#000001",
                "--ankidroid-color-on-background" to "#00000B",
            )

        val css = rootColorsCss(nightMode = false, ::resolveColor)

        assertEquals(expected, parseVariables(css))
    }

    private fun parseVariables(css: String): Map<String, String> =
        Regex("""(--[\w-]+):\s*(#[0-9A-F]{6});""")
            .findAll(css)
            .associate { it.groupValues[1] to it.groupValues[2] }

    @Test
    fun `base stylesheets are layered under anki-base in cascade order`() {
        val lines = BASE_STYLESHEETS_CSS.lines().map { it.trim() }
        assertEquals(
            listOf(
                "@layer anki-base;",
                """@import url("file:///android_asset/backend/css/root-vars.css") layer(anki-base);""",
                """@import url("file:///android_asset/backend/css/reviewer.css") layer(anki-base);""",
                """@import url("file:///android_asset/ankidroid.css") layer(anki-base);""",
            ),
            lines,
        )
    }

    @Test
    fun `injection params sanitize bounds and reject malformed css`() {
        assertEquals(50, sanitizeFontScale("0"))
        assertEquals(300, sanitizeFontScale("999"))
        assertEquals(100, sanitizeFontScale("not-a-number"))
        assertEquals(125, sanitizeFontScale("125"))
        assertEquals("#FFF", sanitizeCanvasColor("#FFF"))
        assertEquals("#123456", sanitizeCanvasColor("#123456"))
        assertEquals("", sanitizeCanvasColor("red; }</style><script>"))
        assertEquals(DEFAULT_NIGHT_CLASSES, sanitizeNightClasses(""))
        assertEquals(DEFAULT_NIGHT_CLASSES, sanitizeNightClasses("   "))
        assertEquals("night-mode nightMode night_mode custom-1", sanitizeNightClasses("night-mode nightMode night_mode custom-1"))
        assertEquals(mapOf("a" to "1", "b" to "2=3"), parseInjectionParams("a = 1\nb=2=3\nbadline"))
    }
}
