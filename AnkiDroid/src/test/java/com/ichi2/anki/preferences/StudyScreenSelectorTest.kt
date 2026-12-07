// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.SwitchPreferenceCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.Reviewer
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class StudyScreenSelectorTest : RobolectricTest() {
    @Test
    fun `reviewer getIntent honors explicit override without changing default pref`() {
        Prefs.isNewStudyScreenEnabled = false
        val classicIntent = Reviewer.getIntent(targetContext)
        val forcedModern = Reviewer.getIntent(targetContext, useNewStudyScreen = true)
        assertThat(classicIntent.component?.className, equalTo(Reviewer::class.java.name))
        assertThat(forcedModern.component?.className, equalTo(CardViewerActivity::class.java.name))
        assertThat(Prefs.isNewStudyScreenEnabled, equalTo(false))

        Prefs.isNewStudyScreenEnabled = true
        val forcedClassic = Reviewer.getIntent(targetContext, useNewStudyScreen = false)
        assertThat(forcedClassic.component?.className, equalTo(Reviewer::class.java.name))
        assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
    }

    @Test
    fun `reviewer options remain enabled when classic study screen is default`() {
        Prefs.isNewStudyScreenEnabled = false
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, fragment)
                }
                val selector =
                    fragment.findPreference<StudyScreenSelectorPreference>(
                        activity.getString(R.string.new_reviewer_options_key),
                    )
                val frameStyle = fragment.findPreference<Preference>(activity.getString(R.string.reviewer_frame_style_key))
                val cutout =
                    fragment.findPreference<SwitchPreferenceCompat>(
                        activity.getString(R.string.ignore_display_cutout_key),
                    )
                assertThat(selector, notNullValue())
                assertThat(frameStyle?.isEnabled, equalTo(true))
                assertThat(cutout?.isEnabled, equalTo(Prefs.hideSystemBars != HideSystemBars.NONE))

                selector?.onSetDefault?.invoke(true)
                assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
            }
        }
    }
}
