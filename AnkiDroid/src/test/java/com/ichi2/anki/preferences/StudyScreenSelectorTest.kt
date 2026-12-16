// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.WebView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.Reviewer
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.preferences.RelatedSettingsPreference
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.notNullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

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
    fun `split reviewer options verifies equal gaps, clean tabs, pinned header, unified cards, classic webview and real toolbar`() {
        Prefs.isNewStudyScreenEnabled = false
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, fragment)
                }
                val d = activity.resources.displayMetrics.density
                assertThat(fragment.requireView().findViewById<View>(R.id.my_top_app_bar).isVisible, equalTo(false))
                assertThat(fragment.dividerBarView?.layoutParams?.height, equalTo((16 * d + 0.5f).toInt()))

                // 1. Equal gaps: segHeader bottom (4dp) + firstCategoryTopDp (4dp) == categoryGapDp (8dp)
                assertThat(
                    ReviewerOptionsFragment.SEG_HEADER_BOTTOM_DP + ReviewerOptionsFragment.FIRST_CAT_TOP_DP,
                    equalTo(ReviewerOptionsFragment.CATEGORY_GAP_DP),
                )
                assertThat(fragment.segmentedHeaderView?.paddingBottom, equalTo((4 * d + 0.5f).toInt()))

                // 2. Clean tabs: no "· Current default" / "· 当前默认"
                assertThat(fragment.classicTab?.text?.toString(), equalTo(activity.getString(CommonString.study_screen_classic_title)))
                assertThat(fragment.modernTab?.text?.toString(), equalTo(activity.getString(CommonString.study_screen_modern_title)))

                // 3. Pinned toggle bar above clipped RecyclerView (y unchanged when scrolling)
                val segHeader = fragment.segmentedHeaderView!!
                val listView = fragment.listView
                assertThat(listView.clipToPadding, equalTo(true))
                val yBefore = segHeader.top
                listView.scrollBy(0, 200)
                assertThat(segHeader.top, equalTo(yBefore))
                assertThat(listView.top, greaterThanOrEqualTo(segHeader.bottom))

                // 4. Unified lower cards: no RelatedSettingsPreference, no per-row icons, Related Settings is a PreferenceCategory
                fun collectPrefs(group: PreferenceGroup): List<Preference> =
                    (0 until group.preferenceCount).flatMap { i ->
                        val p = group.getPreference(i)
                        listOf(p) + if (p is PreferenceGroup) collectPrefs(p) else emptyList()
                    }
                val allPrefs = collectPrefs(fragment.preferenceScreen)
                assertThat(allPrefs.none { it is RelatedSettingsPreference }, equalTo(true))
                assertThat(allPrefs.none { it.icon != null }, equalTo(true))
                assertThat(
                    allPrefs.any { it is PreferenceCategory && it.title == activity.getString(CommonString.related_settings_title) },
                    equalTo(true),
                )

                // 5 & 6. Classic preview: real toolbar menu + card_time INVISIBLE (not GONE) + WebView loaded with qa content
                val classicHost = fragment.classicPreviewHost!!
                val toolbar = classicHost.findViewById<Toolbar>(R.id.toolbar)
                assertThat(toolbar, notNullValue())
                assertThat(toolbar.menu.size(), greaterThan(0))
                assertThat(classicHost.findViewById<View>(R.id.card_time).visibility, equalTo(View.INVISIBLE))
                val flashcardGroup = classicHost.findViewById<android.view.ViewGroup>(R.id.flashcard)
                val webView = flashcardGroup.getChildAt(0) as WebView
                val loadedData = shadowOf(webView).lastLoadDataWithBaseURL?.data ?: ""
                assertThat(loadedData, containsString("<div id=\"qa\" dir=\"auto\">"))
                assertThat(loadedData, containsString("AnkiDroid"))

                // Mode switch to Modern embeds real ReviewerFragment and keeps clean tab labels
                val classicCat = fragment.findPreference<Preference>(activity.getString(R.string.study_screen_category_key))
                val frameStyle = fragment.findPreference<Preference>(activity.getString(R.string.reviewer_frame_style_key))
                val cutout = fragment.findPreference<SwitchPreferenceCompat>(activity.getString(R.string.ignore_display_cutout_key))
                assertThat(classicCat?.isVisible, equalTo(true))
                assertThat(frameStyle?.parent?.isVisible, equalTo(false))
                assertThat(cutout?.isEnabled, equalTo(Prefs.hideSystemBars != HideSystemBars.NONE))

                fragment.modernTab?.performClick()
                assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
                assertThat(fragment.classicTab?.text?.toString(), equalTo(activity.getString(CommonString.study_screen_classic_title)))
                assertThat(fragment.modernTab?.text?.toString(), equalTo(activity.getString(CommonString.study_screen_modern_title)))
                assertThat(classicCat?.isVisible, equalTo(false))
                assertThat(frameStyle?.parent?.isVisible, equalTo(true))
                assertThat(fragment.childFragmentManager.fragments.firstOrNull(), instanceOf(ReviewerFragment::class.java))

                // Draggable Study Now button persistence
                val btn = fragment.studyNowButton!!
                val parent = btn.parent as android.widget.FrameLayout
                parent.layout(0, 0, 400, 300)
                btn.layout(0, 0, 120, 48)
                val t0 = SystemClock.uptimeMillis()
                val down = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, 200f, 200f, 0)
                val move = MotionEvent.obtain(t0, t0 + 16, MotionEvent.ACTION_MOVE, 60f, 80f, 0)
                val up = MotionEvent.obtain(t0, t0 + 32, MotionEvent.ACTION_UP, 60f, 80f, 0)
                try {
                    btn.dispatchTouchEvent(down); btn.dispatchTouchEvent(move); btn.dispatchTouchEvent(up)
                } finally {
                    down.recycle(); move.recycle(); up.recycle()
                }
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                assertThat(parent, equalTo(fragment.studyOverlayHost))
                assertThat(prefs.contains(ReviewerOptionsFragment.PREF_STUDY_BTN_X_V2), equalTo(true))
                assertThat(prefs.contains(ReviewerOptionsFragment.PREF_STUDY_BTN_Y_V2), equalTo(true))

                // Item 3: Classic preview Show Answer flips to answer buttons and tapping ease button returns to Question
                fragment.classicTab?.performClick()
                val classicPreview = fragment.classicPreviewHost!!
                val flip = classicPreview.findViewById<android.view.View>(R.id.flashcard_layout_flip)
                val ease = classicPreview.findViewById<android.view.View>(R.id.ease_buttons)
                assertThat(flip.visibility, equalTo(android.view.View.VISIBLE))
                assertThat(ease.visibility, equalTo(android.view.View.GONE))
                flip.performClick()
                assertThat(flip.visibility, equalTo(android.view.View.GONE))
                assertThat(ease.visibility, equalTo(android.view.View.VISIBLE))
                classicPreview.findViewById<android.view.View>(R.id.flashcard_layout_ease3).performClick()
                assertThat(flip.visibility, equalTo(android.view.View.VISIBLE))
                assertThat(ease.visibility, equalTo(android.view.View.GONE))
            }
        }
    }
}
