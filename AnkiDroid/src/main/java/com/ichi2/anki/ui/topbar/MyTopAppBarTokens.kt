// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.topbar

import androidx.annotation.ColorInt
import com.ichi2.themes.Themes

/**
 * Single source of truth for Emerald Sage visual tokens shared by both
 * View ([MyTopAppBarView]) and Compose ([MyTopAppBar]) settings headers
 * and grouped settings cards.
 */
object MyTopAppBarTokens {
    enum class NavMode {
        CLOSE,
        BACK,
        NONE,
    }

    const val CONTENT_HEIGHT_DP = 56
    const val TITLE_TEXT_SIZE_SP = 20f
    const val SUBTITLE_TEXT_SIZE_SP = 12f

    @ColorInt fun pageBg(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0xFF111514.toInt() else 0xFFEEF3F1.toInt()

    @ColorInt fun cardSurface(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0xFF1A201E.toInt() else 0xFFFFFFFF.toInt()

    @ColorInt fun inkPrimary(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0xFFE8F0ED.toInt() else 0xFF151D1B.toInt()

    @ColorInt fun inkSecondary(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0xFF99AAA5.toInt() else 0xFF52605C.toInt()

    @ColorInt fun accent(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0xFF8CD5BF.toInt() else 0xFF0B6B53.toInt()

    @ColorInt fun accentContainer(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0x248CD5BF else 0x1A0B6B53

    @ColorInt fun divider(isDark: Boolean = Themes.isNightTheme): Int = if (isDark) 0x1FFFFFFF else 0x140B6B53
}
