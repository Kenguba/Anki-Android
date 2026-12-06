// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

class StudyScreenModeTest {
    @Test
    fun `fromDefaultFlag maps boolean accurately`() {
        assertThat(StudyScreenMode.fromDefaultFlag(false), equalTo(StudyScreenMode.LEGACY))
        assertThat(StudyScreenMode.fromDefaultFlag(true), equalTo(StudyScreenMode.NEW))
    }

    @Test
    fun `resolveEffectiveMode honors one-time override without altering default`() {
        assertThat(
            StudyScreenMode.resolveEffectiveMode(defaultNewEnabled = false, modeOverride = null),
            equalTo(StudyScreenMode.LEGACY),
        )
        assertThat(
            StudyScreenMode.resolveEffectiveMode(defaultNewEnabled = false, modeOverride = StudyScreenMode.NEW),
            equalTo(StudyScreenMode.NEW),
        )
        assertThat(
            StudyScreenMode.resolveEffectiveMode(defaultNewEnabled = true, modeOverride = StudyScreenMode.LEGACY),
            equalTo(StudyScreenMode.LEGACY),
        )
        assertThat(
            StudyScreenMode.resolveEffectiveMode(defaultNewEnabled = true, modeOverride = null),
            equalTo(StudyScreenMode.NEW),
        )
    }
}
