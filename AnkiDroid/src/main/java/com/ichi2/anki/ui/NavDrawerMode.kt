// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import kotlin.math.roundToInt

/**
 * Navigation drawer presentation modes (Item 4B).
 * Default: [PUSH] with [DEFAULT_WIDTH_PERCENT] (85%).
 */
enum class NavDrawerMode(
    val prefValue: String,
) {
    FULL_PAGE("full_page"),
    OVERLAY("overlay"),
    PUSH("push"),
    ;

    companion object {
        const val PREF_KEY_MODE = "nav_drawer_mode"
        const val PREF_KEY_WIDTH_PERCENT = "nav_drawer_width_percent"
        const val MIN_WIDTH_PERCENT = 65
        const val MAX_WIDTH_PERCENT = 95
        const val DEFAULT_WIDTH_PERCENT = 85
        const val TABLET_MAX_WIDTH_DP = 420
        val DEFAULT_MODE = PUSH

        fun fromPrefValue(value: String?): NavDrawerMode =
            entries.firstOrNull { it.prefValue == value } ?: DEFAULT_MODE

        fun clampWidthPercent(percent: Int): Int =
            percent.coerceIn(MIN_WIDTH_PERCENT, MAX_WIDTH_PERCENT)

        /**
         * Resolves target drawer width in pixels for the given [mode], [widthPercent],
         * viewport [screenWidthPx], and tablet cap [tabletMaxWidthPx] (null on phones).
         */
        fun resolveWidthPx(
            mode: NavDrawerMode,
            widthPercent: Int,
            screenWidthPx: Int,
            tabletMaxWidthPx: Int?,
        ): Int {
            if (screenWidthPx <= 0) return 0
            if (mode == FULL_PAGE) return screenWidthPx
            val clamped = clampWidthPercent(widthPercent)
            val raw = (screenWidthPx * (clamped / 100f)).roundToInt()
            return if (tabletMaxWidthPx != null) raw.coerceAtMost(tabletMaxWidthPx) else raw
        }
    }
}
