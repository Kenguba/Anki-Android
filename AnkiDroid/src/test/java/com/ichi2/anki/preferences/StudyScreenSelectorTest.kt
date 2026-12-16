// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceManager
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
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.instanceOf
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
    fun `split reviewer options embeds real ReviewerFragment, uses 16dp divider, and persists draggable study button`() {
        Prefs.isNewStudyScreenEnabled = false
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, fragment)
                }
                val d = activity.resources.displayMetrics.density
                assertThat(fragment.requireView().findViewById<android.view.View>(R.id.my_top_app_bar).isVisible, equalTo(false))
                assertThat(fragment.classicTab, notNullValue())
                assertThat(fragment.modernTab, notNullValue())
                assertThat(fragment.studyNowButton, notNullValue())
                assertThat(fragment.dividerBarView?.layoutParams?.height, equalTo((16 * d + 0.5f).toInt()))
                val segLp = fragment.segmentedBarView?.layoutParams as ViewGroup.MarginLayoutParams
                assertThat(segLp.topMargin, equalTo((4 * d + 0.5f).toInt()))
                assertThat(segLp.marginStart, equalTo((16 * d + 0.5f).toInt()))
                assertThat(segLp.marginEnd, equalTo((16 * d + 0.5f).toInt()))

                val classicCat = fragment.findPreference<Preference>(activity.getString(R.string.study_screen_category_key))
                val frameStyle = fragment.findPreference<Preference>(activity.getString(R.string.reviewer_frame_style_key))
                val cutout = fragment.findPreference<SwitchPreferenceCompat>(activity.getString(R.string.ignore_display_cutout_key))
                assertThat(classicCat?.isVisible, equalTo(true))
                assertThat(frameStyle?.parent?.isVisible, equalTo(false))
                assertThat(cutout?.isEnabled, equalTo(Prefs.hideSystemBars != HideSystemBars.NONE))

                fragment.modernTab?.performClick()
                assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
                assertThat(classicCat?.isVisible, equalTo(false))
                assertThat(frameStyle?.parent?.isVisible, equalTo(true))
                val embedded = fragment.childFragmentManager.fragments.firstOrNull()
                assertThat(embedded, instanceOf(ReviewerFragment::class.java))

                val btn = fragment.studyNowButton!!
                val parent = btn.parent as android.widget.FrameLayout
                parent.layout(0, 0, 400, 300)
                btn.layout(0, 0, 120, 48)
                val t0 = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 200f, 200f, 0)
                val move = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_MOVE, 60f, 80f, 0)
                val up = MotionEvent.obtain(t0, t0 + 32, MotionEvent.ACTION_UP, 60f, 80f, 0)
                try {
                    btn.dispatchTouchEvent(down)
                    btn.dispatchTouchEvent(move)
                    btn.dispatchTouchEvent(up)
                } finally {
                    down.recycle()
                    move.recycle()
                    up.recycle()
                }
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                assertThat(prefs.contains(ReviewerOptionsFragment.PREF_STUDY_BTN_X), equalTo(true))
                assertThat(prefs.contains(ReviewerOptionsFragment.PREF_STUDY_BTN_Y), equalTo(true))
            }
        }
    }
}
