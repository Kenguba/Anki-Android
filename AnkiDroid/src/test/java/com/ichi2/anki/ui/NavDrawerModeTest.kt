// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class NavDrawerModeTest {
    @Test
    fun `defaults to PUSH and 85 percent`() {
        assertThat(NavDrawerMode.DEFAULT_MODE, equalTo(NavDrawerMode.PUSH))
        assertThat(NavDrawerMode.DEFAULT_WIDTH_PERCENT, equalTo(85))
        assertThat(NavDrawerMode.fromPrefValue(null), equalTo(NavDrawerMode.PUSH))
        assertThat(NavDrawerMode.fromPrefValue("unknown"), equalTo(NavDrawerMode.PUSH))
    }

    @Test
    fun `parses all three modes and clamps width percent`() {
        assertThat(NavDrawerMode.fromPrefValue("full_page"), equalTo(NavDrawerMode.FULL_PAGE))
        assertThat(NavDrawerMode.fromPrefValue("overlay"), equalTo(NavDrawerMode.OVERLAY))
        assertThat(NavDrawerMode.fromPrefValue("push"), equalTo(NavDrawerMode.PUSH))

        assertThat(NavDrawerMode.clampWidthPercent(40), equalTo(65))
        assertThat(NavDrawerMode.clampWidthPercent(85), equalTo(85))
        assertThat(NavDrawerMode.clampWidthPercent(120), equalTo(95))
    }

    @Test
    fun `resolveWidthPx respects full page and tablet cap`() {
        assertThat(
            NavDrawerMode.resolveWidthPx(NavDrawerMode.FULL_PAGE, 70, 1080, 420),
            equalTo(1080),
        )
        assertThat(
            NavDrawerMode.resolveWidthPx(NavDrawerMode.PUSH, 85, 1000, null),
            equalTo(850),
        )
        assertThat(
            NavDrawerMode.resolveWidthPx(NavDrawerMode.OVERLAY, 95, 1200, 840),
            equalTo(840),
        )
    }
}
