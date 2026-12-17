// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.graphics.drawable.GradientDrawable
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.preference.Preference
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bytehamster.lib.preferencesearch.SearchPreferenceResult
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.preferences.reviewer.ReviewerMenuSettingsFragment
import com.ichi2.anki.reviewreminders.ScheduleRemindersFragment
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.utils.showUnified
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.closeTo
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.notNullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.shadows.ShadowDialog
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SettingsModalDialogTest : RobolectricTest() {
    private fun launchPreferences(): PreferencesActivity {
        val controller =
            Robolectric
                .buildActivity(PreferencesActivity::class.java, PreferencesActivity.getIntent(targetContext))
                .create()
                .start()
                .resume()
        saveControllerForCleanup(controller)
        advanceRobolectricLooper()
        return controller.get()
    }

    @Test
    fun `level 2 opens as centered modal with mgH16 mgV24 rd28 clCard dim scrim and no FLAG_SECURE`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment
        val header = assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))

        val pref = Preference(targetContext).apply { fragment = SyncSettingsFragment::class.java.name }
        assertTrue(prefs.onPreferenceStartFragment(header, pref))
        advanceRobolectricLooper()

        // Level 1 HeaderFragment remains hosted behind modal
        assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))

        val modal = prefs.topSettingsDialog()
        assertThat(modal, notNullValue())
        assertIs<SyncSettingsFragment>(modal!!.contentFragment)

        val d = targetContext.resources.displayMetrics.density
        val scrim = modal.scrimRoot!!
        assertEquals((S.MG_H_16 * d + 0.5f).toInt(), scrim.paddingLeft)
        assertEquals((S.MG_H_16 * d + 0.5f).toInt(), scrim.paddingRight)
        assertEquals((S.MG_V_24 * d + 0.5f).toInt(), scrim.paddingTop)
        assertEquals((S.MG_V_24 * d + 0.5f).toInt(), scrim.paddingBottom)

        val card = modal.cardContainer!!
        assertTrue(card.clipToOutline)
        val bg = assertIs<GradientDrawable>(card.background)
        assertThat(bg.cornerRadius.toDouble(), closeTo((S.RD_DLG * d).toDouble(), 0.5))

        val win = modal.dialog!!.window!!
        assertEquals(0, win.attributes.windowAnimations)
        assertEquals(0, win.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
        assertTrue((win.attributes.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND) != 0)

        val topBar = modal.contentFragment!!.requireView().findViewById<MyTopAppBarView>(R.id.my_top_app_bar)
        assertFalse(topBar.applyStatusBarInsets)
        assertTrue(topBar.isVisible)
    }

    @Test
    fun `layered back closes level 3 then level 2 without closing preferences activity`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment
        val header = assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))

        // Open Level 2 (Sync)
        prefs.onPreferenceStartFragment(header, Preference(targetContext).apply { fragment = SyncSettingsFragment::class.java.name })
        advanceRobolectricLooper()
        val level2 = prefs.topSettingsDialog()!!
        val syncFrag = assertIs<SyncSettingsFragment>(level2.contentFragment)

        // Stack Level 3 (CustomSyncServer) on top of Level 2
        prefs.onPreferenceStartFragment(syncFrag, Preference(targetContext).apply { fragment = CustomSyncServerSettingsFragment::class.java.name })
        advanceRobolectricLooper()
        assertEquals(2, prefs.openSettingsDialogs().size)
        val level3 = prefs.topSettingsDialog()!!
        assertIs<CustomSyncServerSettingsFragment>(level3.contentFragment)

        // Back #1 via dialog OnBackPressedDispatcher closes ONLY Level 3
        (level3.dialog as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        advanceRobolectricLooper()
        assertEquals(1, prefs.openSettingsDialogs().size)
        assertIs<SyncSettingsFragment>(prefs.topSettingsDialog()?.contentFragment)
        assertFalse(activity.isFinishing)

        // Back #2 via Activity OnBackPressedDispatcher closes Level 2 and returns to Level 1
        activity.onBackPressedDispatcher.onBackPressed()
        advanceRobolectricLooper()
        assertEquals(0, prefs.openSettingsDialogs().size)
        assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))
        assertFalse(activity.isFinishing)
    }

    @Test
    fun `scrim tap closes only topmost modal layer`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment
        val header = assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))

        prefs.onPreferenceStartFragment(header, Preference(targetContext).apply { fragment = AppearanceSettingsFragment::class.java.name })
        advanceRobolectricLooper()
        val level2 = prefs.topSettingsDialog()!!
        val appearance = assertIs<AppearanceSettingsFragment>(level2.contentFragment)

        prefs.onPreferenceStartFragment(appearance, Preference(targetContext).apply { fragment = CustomButtonsSettingsFragment::class.java.name })
        advanceRobolectricLooper()
        assertEquals(2, prefs.openSettingsDialogs().size)

        // Tap scrim on Level 3 -> closes only Level 3
        prefs.topSettingsDialog()!!.scrimRoot!!.performClick()
        advanceRobolectricLooper()
        assertEquals(1, prefs.openSettingsDialogs().size)
        assertIs<AppearanceSettingsFragment>(prefs.topSettingsDialog()?.contentFragment)

        // Tap scrim on Level 2 -> closes Level 2
        prefs.topSettingsDialog()!!.scrimRoot!!.performClick()
        advanceRobolectricLooper()
        assertEquals(0, prefs.openSettingsDialogs().size)
    }

    @Test
    fun `nested small AlertDialog dismisses first while level 2 modal stays open`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment
        val header = assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))

        prefs.onPreferenceStartFragment(header, Preference(targetContext).apply { fragment = GeneralSettingsFragment::class.java.name })
        advanceRobolectricLooper()
        assertEquals(1, prefs.openSettingsDialogs().size)

        val smallDialog = AlertDialog.Builder(activity).setTitle("Choice").setMessage("Pick one").showUnified(activity) {}
        advanceRobolectricLooper()
        assertTrue(smallDialog.isShowing)
        assertThat(ShadowDialog.getLatestDialog(), equalTo(smallDialog))

        smallDialog.dismiss()
        advanceRobolectricLooper()
        assertFalse(smallDialog.isShowing)
        assertEquals(1, prefs.openSettingsDialogs().size)
        assertIs<GeneralSettingsFragment>(prefs.topSettingsDialog()?.contentFragment)
    }

    @Test
    fun `reviewer options modal preserves top bar drag capsule and no FLAG_SECURE`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment
        val header = assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))

        prefs.onPreferenceStartFragment(header, Preference(targetContext).apply { fragment = ReviewerOptionsFragment::class.java.name })
        advanceRobolectricLooper()

        val modal = prefs.topSettingsDialog()!!
        val rev = assertIs<ReviewerOptionsFragment>(modal.contentFragment)
        assertTrue(rev.requireView().findViewById<MyTopAppBarView>(R.id.my_top_app_bar).isVisible)
        assertThat(rev.dividerBarView, notNullValue())
        assertThat(rev.classicTab, notNullValue())
        assertThat(rev.modernTab, notNullValue())
        assertThat(rev.studyNowButton, notNullValue())
        assertEquals(0, modal.dialog!!.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
    }

    @Test
    fun `search result click opens level 2 modal and closing returns to header`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment

        val result =
            mock<SearchPreferenceResult> {
                on { resourceFile } doReturn R.xml.preferences_general
                on { key } doReturn targetContext.getString(R.string.pref_language_key)
            }
        activity.onSearchResultClicked(result)
        advanceRobolectricLooper()

        assertEquals(1, prefs.openSettingsDialogs().size)
        assertThat(prefs.topSettingsDialog()?.contentFragment, instanceOf(GeneralSettingsFragment::class.java))

        prefs.topSettingsDialog()!!.dismissWithAnimation()
        advanceRobolectricLooper()
        assertEquals(0, prefs.openSettingsDialogs().size)
        assertIs<HeaderFragment>(prefs.childFragmentManager.findFragmentById(R.id.settings_container))
    }

    @Test
    fun `all key level 2 and level 3 settings fragments open cleanly without FLAG_SECURE`() {
        val activity = launchPreferences()
        val prefs = activity.fragment as PreferencesFragment
        val classes =
            listOf(
                SyncSettingsFragment::class.java.name,
                GeneralSettingsFragment::class.java.name,
                AppearanceSettingsFragment::class.java.name,
                NotificationsSettingsFragment::class.java.name,
                ScheduleRemindersFragment::class.java.name,
                ControlsSettingsFragment::class.java.name,
                AccessibilitySettingsFragment::class.java.name,
                ReviewingSettingsFragment::class.java.name,
                AdvancedSettingsFragment::class.java.name,
                DeveloperOptionsFragment::class.java.name,
                AboutFragment::class.java.name,
                CustomSyncServerSettingsFragment::class.java.name,
                CustomButtonsSettingsFragment::class.java.name,
                AnswerButtonsSettingsFragment::class.java.name,
                ReviewerMenuSettingsFragment::class.java.name,
                TimeboxSettingsFragment::class.java.name,
                DrawerSettingsFragment::class.java.name,
                TouchZoneSettingsFragment::class.java.name,
            )
        for (cls in classes) {
            prefs.openSettingsDialog(cls)
            advanceRobolectricLooper()
            val modal = prefs.topSettingsDialog()!!
            assertEquals(cls, modal.contentFragment!!.javaClass.name)
            assertEquals(0, modal.dialog!!.window!!.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE)
            modal.dismissWithAnimation()
            advanceRobolectricLooper()
        }
        assertEquals(0, prefs.openSettingsDialogs().size)
    }
}
