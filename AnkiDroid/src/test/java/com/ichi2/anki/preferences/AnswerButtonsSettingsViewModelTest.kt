// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import com.ichi2.anki.R
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.testutils.JvmPreferencesRule
import com.ichi2.testutils.JvmTest
import kotlinx.coroutines.test.advanceUntilIdle
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Rule
import org.junit.Test

class AnswerButtonsSettingsViewModelTest : JvmTest() {
    @get:Rule
    val preferences = JvmPreferencesRule()

    @Test
    fun `initial state is read from the preferences`() =
        runTest {
            Prefs.showAnswerButtons = false
            Prefs.hideHardAndEasyButtons = true
            Prefs.answerButtonsUseThemeColors = true
            Prefs.newStudyScreenAnswerButtonSize = 150
            CollectionPreferences.setShowIntervalsOnButtons(false)

            val viewModel = AnswerButtonsSettingsViewModel()
            advanceUntilIdle()

            assertThat(
                viewModel.uiState.value,
                equalTo(
                    AnswerButtonsSettingsState(
                        showAnswerButtons = false,
                        showNextTimes = false,
                        hideHardAndEasyButtons = true,
                        useThemeColors = true,
                        buttonSize = 150,
                    ),
                ),
            )
        }

    @Test
    fun `changes are saved`() =
        runTest {
            CollectionPreferences.setShowIntervalsOnButtons(false)
            val viewModel = AnswerButtonsSettingsViewModel()
            advanceUntilIdle()

            viewModel.setShowAnswerButtons(false)
            viewModel.setShowNextTimes(true)
            viewModel.setHideHardAndEasyButtons(true)
            viewModel.setUseThemeColors(true)
            viewModel.setButtonSize(170)
            advanceUntilIdle()

            assertThat(Prefs.showAnswerButtons, equalTo(false))
            assertThat(CollectionPreferences.getShowIntervalOnButtons(), equalTo(true))
            assertThat(Prefs.hideHardAndEasyButtons, equalTo(true))
            assertThat(Prefs.answerButtonsUseThemeColors, equalTo(true))
            assertThat(Prefs.newStudyScreenAnswerButtonSize, equalTo(170))
        }

    @Test
    fun `batch1 unified size migration, position and large buttons`() =
        runTest {
            preferences.preferences.edit().putInt(Prefs.key(R.string.answer_button_size_preference), 60).apply()
            val vm = AnswerButtonsSettingsViewModel()
            advanceUntilIdle()
            assertThat(vm.uiState.value.buttonSize, equalTo(60))

            vm.setButtonSize(80)
            vm.setAnswerButtonsPosition("top")
            vm.setLargeAnswerButtons(true)
            assertThat(Prefs.newStudyScreenAnswerButtonSize, equalTo(80))
            assertThat(Prefs.answerButtonsSize, equalTo(80))
            assertThat(Prefs.answerButtonsPosition, equalTo("top"))
            assertThat(Prefs.showAnswerButtons, equalTo(true))
            assertThat(Prefs.showLargeAnswerButtons, equalTo(true))

            vm.setAnswerButtonsPosition("none")
            assertThat(Prefs.showAnswerButtons, equalTo(false))
        }
}
