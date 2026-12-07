// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.settings.enums

import com.ichi2.anki.R

enum class DrawerMode(
    override val entryResId: Int,
) : PrefEnum {
    PUSH(R.string.drawer_mode_value_push),
    OVERLAY(R.string.drawer_mode_value_overlay),
    FULL_PAGE(R.string.drawer_mode_value_full_page),
    ;

    companion object {
        const val MIN_PCT = 65
        const val MAX_PCT = 95
        const val DEFAULT_PCT = 85
        const val STEP_PCT = 5
    }
}
