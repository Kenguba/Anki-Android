// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.settings.enums

import com.ichi2.anki.R

/**
 * Drawer opening styles, ported 1:1 from jpdict's DrawerStyleSettings.Mode:
 * entry order matches jpdict's card order (full page, overlay, push), and each
 * mode owns an independent width ratio in [MIN_PCT]..[MAX_PCT].
 */
enum class DrawerMode(
    override val entryResId: Int,
    val key: String,
) : PrefEnum {
    FULL_PAGE(R.string.drawer_mode_value_full_page, "full_page"),
    OVERLAY(R.string.drawer_mode_value_overlay, "overlay"),
    PUSH(R.string.drawer_mode_value_push, "push"),
    ;

    companion object {
        const val MIN_PCT = 0
        const val MAX_PCT = 100

        fun fromKeyOrLegacy(raw: String?): DrawerMode =
            when (raw) {
                "overlay", "1" -> OVERLAY
                "push", "0" -> PUSH
                else -> FULL_PAGE
            }

        /** jpdict defaults: full page 100, overlay 90, push 90. */
        fun defaultRatio(mode: DrawerMode): Int =
            when (mode) {
                FULL_PAGE -> 100
                OVERLAY, PUSH -> 90
            }
    }
}
