// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.preference.ListPreference
import androidx.preference.PreferenceCategory
import androidx.preference.SwitchPreferenceCompat
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.NavigationDrawerActivity
import com.ichi2.anki.R
import com.ichi2.anki.Reviewer
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.study.currentDeckStudyState
import com.ichi2.anki.utils.CollectionPreferences

class ReviewerOptionsFragment :
    SettingsFragment(),
    PreferenceXmlSource {
    override val preferenceResource: Int = R.xml.preferences_reviewer
    override val analyticsScreenNameConstant: String = "prefs.studyScreen"

    override fun initSubscreen() {
        val ignoreDisplayCutout =
            requirePreference<SwitchPreferenceCompat>(R.string.ignore_display_cutout_key).apply {
                isEnabled = Prefs.hideSystemBars != HideSystemBars.NONE
            }
        requirePreference<ListPreference>(R.string.hide_system_bars_key).setOnPreferenceChangeListener { value ->
            ignoreDisplayCutout.isEnabled = value != getString(HideSystemBars.NONE.entryResId)
        }
        requirePreference<StudyScreenSelectorPreference>(R.string.new_reviewer_options_key).apply {
            setNewDefault(Prefs.isNewStudyScreenEnabled)
            onSetDefault = { useNew ->
                if (Prefs.isNewStudyScreenEnabled != useNew) {
                    Prefs.isNewStudyScreenEnabled = useNew
                    NavigationDrawerActivity.enablePostShortcut(requireContext().applicationContext)
                    setNewDefault(useNew)
                }
            }
            onEnterNow = ::openStudyScreen
        }

        // Show play buttons on cards with audio
        // Note: Stored inverted in the collection as HIDE_AUDIO_PLAY_BUTTONS
        requirePreference<SwitchPreferenceCompat>(R.string.show_audio_play_buttons_key).apply {
            title = CollectionManager.TR.preferencesShowPlayButtonsOnCardsWith()
            launchCatchingTask { isChecked = !CollectionPreferences.getHidePlayAudioButtons() }
            setOnPreferenceChangeListener { newValue ->
                launchCatchingTask { CollectionPreferences.setHideAudioPlayButtons(!newValue) }
            }
        }

        // Show remaining card count
        requirePreference<SwitchPreferenceCompat>(R.string.show_progress_preference).apply {
            title = CollectionManager.TR.preferencesShowRemainingCardCount()
            launchCatchingTask { isChecked = CollectionPreferences.getShowRemainingDueCounts() }
            setOnPreferenceChangeListener { newValue ->
                launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(newValue) }
            }
        }

        requirePreference<PreferenceCategory>(R.string.pref_review_category_key).title =
            CollectionManager.TR.preferencesReview()
    }

    override fun onResume() {
        super.onResume()
        findPreference<StudyScreenSelectorPreference>(getString(R.string.new_reviewer_options_key))
            ?.setNewDefault(Prefs.isNewStudyScreenEnabled)
    }

    private fun openStudyScreen(useNew: Boolean) {
        launchCatchingTask {
            val state = withCol { currentDeckStudyState() }
            val act = requireActivity()
            when {
                state.availability == StudyAvailability.CardsAvailable -> startActivity(Reviewer.getIntent(act, useNew))
                state.isEmptyRegularDeck -> showSnackbar(CommonString.empty_deck)
                else -> StudyCompletionUi.onReviewsCompleted(act, state)
            }
        }
    }
}
