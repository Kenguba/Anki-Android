// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.core.content.edit
import androidx.preference.Preference
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.anki.utils.ext.sharedPrefs
import com.ichi2.testutils.dispatchInsets
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.sameInstance
import org.junit.Test
import org.junit.runner.RunWith
import android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
import android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class ReviewerOptionsDialogTest : RobolectricTest() {
    private fun launchPrefs(): Pair<PreferencesActivity, PreferencesFragment> {
        val intent = PreferencesActivity.getIntent(targetContext)
        val act = Robolectric.buildActivity(PreferencesActivity::class.java, intent).also(::saveControllerForCleanup).create().start().resume().visible().get()
        advanceRobolectricLooper()
        val pf = act.supportFragmentManager.findFragmentById(R.id.fragment_container) as PreferencesFragment
        return act to pf
    }

    private fun openPref(pf: PreferencesFragment, caller: androidx.preference.PreferenceFragmentCompat, cls: String) {
        val p = Preference(targetContext).apply { fragment = cls }
        pf.onPreferenceStartFragment(caller, p)
        pf.childFragmentManager.executePendingTransactions()
        advanceRobolectricLooper()
    }

    @Test
    fun level2ScreensAndReviewerOptionsOpenFullPageWithoutDialog() {
        val (_, pf) = launchPrefs()
        val header = pf.childFragmentManager.findFragmentById(R.id.settings_container) as HeaderFragment

        openPref(pf, header, GeneralSettingsFragment::class.java.name)
        assertThat(pf.childFragmentManager.findFragmentById(R.id.settings_container), instanceOf(GeneralSettingsFragment::class.java))
        assertThat(pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().size, equalTo(0))

        openPref(pf, header, ReviewerOptionsFragment::class.java.name)
        val rev = pf.childFragmentManager.findFragmentById(R.id.settings_container) as ReviewerOptionsFragment
        assertThat(pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().size, equalTo(0))
        assertThat(rev.requireView().findViewById<View>(R.id.my_top_app_bar).visibility, equalTo(View.GONE))
    }

    @Test
    fun reviewerSubscreensOpenInAdaptiveStackedDialogAndBackClosesOneLayer() {
        val (act, pf) = launchPrefs()
        val header = pf.childFragmentManager.findFragmentById(R.id.settings_container) as HeaderFragment
        openPref(pf, header, ReviewerOptionsFragment::class.java.name)
        val rev = pf.childFragmentManager.findFragmentById(R.id.settings_container) as ReviewerOptionsFragment

        openPref(pf, rev, AccessibilitySettingsFragment::class.java.name)
        val dlg1 = pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().single()
        assertThat(dlg1.dialog?.isShowing, equalTo(true))
        val hosted1 = dlg1.childFragmentManager.findFragmentById(R.id.settings_container) as AccessibilitySettingsFragment
        assertThat(pf.childFragmentManager.findFragmentById(R.id.settings_container), equalTo(rev))

        // Adaptive check: short content (< 80% viewport) -> centered rounded modal; full content (>= 80%) -> fullscreen
        assertThat(ShareStyleTokens.DLG_FULL_PCT, equalTo(80))
        val dm = dlg1.resources.displayMetrics
        dm.heightPixels = 400
        val v1 = hosted1.requireView()
        val rv = v1.findViewById<RecyclerView>(androidx.preference.R.id.recycler_view)
        v1.findViewById<MyTopAppBarView>(R.id.my_top_app_bar).layout(0, 0, 1000, 100)
        rv.setPadding(0, 0, 0, 40)
        rv.layout(0, 100, 1000, 400)
        // Force short non-zero measuredHeight path on non-RV or via applyMode fullscreen fallback when range==0
        dlg1.applyMode()
        assertThat(dlg1.isFullscreen, equalTo(true))
        assertThat(dlg1.dialog?.window?.decorView?.background, instanceOf(ColorDrawable::class.java))
        assertThat(dlg1.dialog?.window?.attributes?.height, equalTo(MATCH_PARENT))
        assertThat(v1.findViewById<MyTopAppBarView>(R.id.my_top_app_bar).applyStatusBarInsets, equalTo(true))

        // Nested second dialog stacks on top
        openPref(pf, hosted1, AccessibilitySettingsFragment::class.java.name)
        val dialogs = pf.childFragmentManager.fragments.filterIsInstance<OptDialog>()
        assertThat(dialogs.size, equalTo(2))
        val dlg2 = dialogs.last()
        assertThat(dlg2.childFragmentManager.findFragmentById(R.id.settings_container), instanceOf(AccessibilitySettingsFragment::class.java))

        // Back closes only top dialog first, then lower dialog, preserving ReviewerOptionsFragment
        act.onBackPressedDispatcher.onBackPressed()
        pf.childFragmentManager.executePendingTransactions()
        advanceRobolectricLooper()
        assertThat(pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().size, equalTo(1))

        act.onBackPressedDispatcher.onBackPressed()
        pf.childFragmentManager.executePendingTransactions()
        advanceRobolectricLooper()
        assertThat(pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().size, equalTo(0))
        assertThat(pf.childFragmentManager.findFragmentById(R.id.settings_container), equalTo(rev))
        assertThat(act.isFinishing, equalTo(false))
    }

    @Test
    fun centeredModeAppliesRoundedCornersAndHidesStatusBarInset() {
        val (_, pf) = launchPrefs()
        val header = pf.childFragmentManager.findFragmentById(R.id.settings_container) as HeaderFragment
        openPref(pf, header, ReviewerOptionsFragment::class.java.name)
        val rev = pf.childFragmentManager.findFragmentById(R.id.settings_container) as ReviewerOptionsFragment

        openPref(pf, rev, AccessibilitySettingsFragment::class.java.name)
        val dlg = pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().single()
        val card = dlg.dialog?.findViewById<View>(R.id.settings_container)
        assertThat(card, notNullValue())
        val hosted = dlg.childFragmentManager.findFragmentById(R.id.settings_container) as AccessibilitySettingsFragment
        // Replace RV with a short non-RV view measurement check by removing list id so v.measuredHeight is used
        val v = hosted.requireView()
        v.findViewById<View>(androidx.preference.R.id.recycler_view).id = View.NO_ID
        v.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
        dlg.resources.displayMetrics.heightPixels = 2000
        dlg.applyMode()
        assertThat(dlg.isFullscreen, equalTo(false))
        assertThat(card?.clipToOutline, equalTo(true))
        val bgDrawable = card?.background as GradientDrawable
        assertThat(bgDrawable.color?.defaultColor, equalTo(ShareStyleTokens.clBg(dlg.requireContext())))
        val padPx = (ShareStyleTokens.PD_16 * dlg.resources.displayMetrics.density).toInt()
        assertThat(card.paddingTop, equalTo(padPx))
        assertThat(card.paddingBottom, equalTo(padPx))
        assertThat(v.findViewById<MyTopAppBarView>(R.id.my_top_app_bar).applyStatusBarInsets, equalTo(false))
    }

    @Test
    @Config(sdk = [34])
    fun fullscreenModeMatchesStatusBarToDialogBg() {
        val (_, pf) = launchPrefs()
        val header = pf.childFragmentManager.findFragmentById(R.id.settings_container) as HeaderFragment
        openPref(pf, header, ReviewerOptionsFragment::class.java.name)
        val rev = pf.childFragmentManager.findFragmentById(R.id.settings_container) as ReviewerOptionsFragment

        openPref(pf, rev, AccessibilitySettingsFragment::class.java.name)
        val dlg = pf.childFragmentManager.fragments.filterIsInstance<OptDialog>().single()
        dlg.applyMode()
        assertThat(dlg.isFullscreen, equalTo(true))
        val w = dlg.dialog!!.window!!
        val expectedBg = ShareStyleTokens.clBg(dlg.requireContext())
        assertThat(w.attributes.flags and FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS != 0, equalTo(true))
        assertThat(w.attributes.flags and FLAG_DIM_BEHIND == 0, equalTo(true))
        val bar = dlg.childFragmentManager.findFragmentById(R.id.settings_container)!!.requireView().findViewById<MyTopAppBarView>(R.id.my_top_app_bar)
        assertThat((bar.background as ColorDrawable).color, equalTo(expectedBg))
        assertThat((w.decorView.background as ColorDrawable).color, equalTo(expectedBg))
        @Suppress("DEPRECATION")
        assertThat(w.statusBarColor, equalTo(android.graphics.Color.TRANSPARENT))
        val light = androidx.core.view.WindowInsetsControllerCompat(w, w.decorView).isAppearanceLightStatusBars
        assertThat(light, equalTo(androidx.core.graphics.ColorUtils.calculateLuminance(expectedBg) > 0.5))
    }

    @Test
    @Config(sdk = [29])
    @Suppress("DEPRECATION") // API 29: how WindowInsetsControllerCompat toggles status bar visibility
    fun syncHostWindowBarsHidesStatusBarOnCutoutDeviceWhenIgnoreCutoutOff() {
        targetContext.sharedPrefs().edit(commit = true) {
            putString(targetContext.getString(R.string.hide_system_bars_key), targetContext.getString(HideSystemBars.STATUS_BAR.entryResId))
            putBoolean(targetContext.getString(R.string.ignore_display_cutout_key), false)
        }
        val (act, pf) = launchPrefs()
        val header = pf.childFragmentManager.findFragmentById(R.id.settings_container) as HeaderFragment
        openPref(pf, header, ReviewerOptionsFragment::class.java.name)
        val rev = pf.childFragmentManager.findFragmentById(R.id.settings_container) as ReviewerOptionsFragment

        act.dispatchInsets(barsVisible = true, cutoutTop = 48.dp)
        rev.syncHostWindowBars()

        val flags = act.window.decorView.systemUiVisibility
        assertThat(flags and View.SYSTEM_UI_FLAG_FULLSCREEN != 0, equalTo(true))
    }

    @Test
    @Config(sdk = [29])
    @Suppress("DEPRECATION")
    fun switchingClassicAndModernReusesSingleLivePreviewAndPreservesStatusBarHide() {
        targetContext.sharedPrefs().edit(commit = true) {
            putString(targetContext.getString(R.string.hide_system_bars_key), targetContext.getString(HideSystemBars.STATUS_BAR.entryResId))
            putBoolean(targetContext.getString(R.string.ignore_display_cutout_key), false)
            putBoolean(targetContext.getString(R.string.new_reviewer_options_key), true)
        }
        val (act, pf) = launchPrefs()
        val header = pf.childFragmentManager.findFragmentById(R.id.settings_container) as HeaderFragment
        openPref(pf, header, ReviewerOptionsFragment::class.java.name)
        val rev = pf.childFragmentManager.findFragmentById(R.id.settings_container) as ReviewerOptionsFragment

        val initialPreview = rev.childFragmentManager.findFragmentByTag("preview_reviewer_fragment")
        assertThat(initialPreview, notNullValue())
        assertThat(rev.classicTab, notNullValue())
        assertThat(rev.modernTab, notNullValue())

        act.dispatchInsets(barsVisible = true, cutoutTop = 48.dp)
        rev.classicTab!!.performClick()
        assertThat(Prefs.isNewStudyScreenEnabled, equalTo(false))
        assertThat(rev.classicTab!!.isSelected, equalTo(true))
        assertThat(rev.modernTab!!.isSelected, equalTo(false))
        assertThat(rev.childFragmentManager.findFragmentByTag("preview_reviewer_fragment"), sameInstance(initialPreview))
        assertThat(act.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN != 0, equalTo(true))

        rev.modernTab!!.performClick()
        assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
        assertThat(rev.modernTab!!.isSelected, equalTo(true))
        assertThat(rev.childFragmentManager.findFragmentByTag("preview_reviewer_fragment"), sameInstance(initialPreview))
    }
}
