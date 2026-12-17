// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2009 Nicolas Raoul <nicolas.raoul@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2009 Edu Zamora <edu.zasu@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2010 Norbert Nagold <norbert.nagold@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2012 Kostas Spyropoulos <inigo.aldana@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2015 Timothy Rae <perceptualchaos2@gmail.com>

package com.ichi2.anki.preferences

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.annotation.XmlRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.recyclerview.widget.RecyclerView
import com.bytehamster.lib.preferencesearch.SearchConfiguration
import com.bytehamster.lib.preferencesearch.SearchPreferenceFragment
import com.bytehamster.lib.preferencesearch.SearchPreferenceResult
import com.bytehamster.lib.preferencesearch.SearchPreferenceResultListener
import com.ichi2.anki.R
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.annotations.LegacyNotifications
import com.ichi2.anki.dialogs.DatabaseErrorDialog.DatabaseErrorDialogType
import com.ichi2.anki.dialogs.showDatabaseErrorDialogInDeckPicker
import com.ichi2.anki.reviewreminders.ScheduleRemindersFragment
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.preferences.screens.BackupLimitsPresenter
import timber.log.Timber
import kotlin.reflect.KClass
import kotlin.reflect.jvm.jvmName

class PreferencesFragment :
    Fragment(R.layout.fragment_preferences),
    PreferenceFragmentCompat.OnPreferenceStartFragmentCallback,
    SearchPreferenceResultListener {
    private val dialogBackPressedCallback =
        object : OnBackPressedCallback(enabled = false) {
            override fun handleOnBackPressed() {
                val top = topSettingsDialog()
                if (top != null) {
                    Timber.i("back pressed - dismissing topmost settings modal: %s", top.hostedClassName)
                    top.dismissWithAnimation()
                } else {
                    isEnabled = false
                }
            }
        }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, dialogBackPressedCallback)
        openSettingsDialogs().forEach { dialog ->
            dialog.onDismissedCallback = { syncDialogBackCallback(excluding = dialog) }
        }
        syncDialogBackCallback()

        // Load initial Level 1 HeaderFragment and optional deep-link modal
        if (savedInstanceState == null) {
            loadInitialSubscreen()
        }
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat,
        pref: Preference,
    ): Boolean {
        val className = pref.fragment ?: return false
        openSettingsDialog(className, pref.peekExtras())
        return true
    }

    override fun onSearchResultClicked(result: SearchPreferenceResult) {
        if (result.resourceFile == R.xml.preferences_review_reminders) {
            // This is a special case because the review reminders settings screen is not a
            // normal SettingsFragment, but is instead a custom fragment.
            Timber.i("Preferences:: Opening review reminders settings from search result")
            openPreferencesFragmentFromSearch(ScheduleRemindersFragment())
            return
        }

        if (result.key == getString(R.string.pref_backup_limits_screen_key)) {
            Timber.i("Preferences:: Opening backup limits dialog from search result")
            parentFragmentManager.popBackStack()
            BackupLimitsPresenter(this).openDialog()
            return
        }

        if (result.key == getString(R.string.pref_restore_backup_key)) {
            Timber.i("Preferences:: Opening restore backup dialog from search result")
            parentFragmentManager.popBackStack()
            requireActivity().showDatabaseErrorDialogInDeckPicker(DatabaseErrorDialogType.DIALOG_CONFIRM_RESTORE_BACKUP)
            return
        }

        if (result.key == getString(R.string.time_limit_preference)) {
            Timber.i("Preferences:: Opening timebox settings from search result")
            openPreferencesFragmentFromSearch(TimeboxSettingsFragment())
            return
        }
        when (result.key) {
            "s_drawer" -> DrawerSettingsFragment()
            "s_tz" -> TouchZoneSettingsFragment()
            else -> null
        }?.let { return openPreferencesFragmentFromSearch(it) }

        val answerButtonsKeys =
            listOf(
                R.string.show_answer_buttons_key,
                R.string.show_estimates_preference,
                R.string.hide_hard_and_easy_key,
                R.string.answer_buttons_theme_colors_key,
                R.string.answer_button_size_pref_key,
            ).map { getString(it) }
        if (Prefs.isNewStudyScreenEnabled && result.key in answerButtonsKeys) {
            Timber.i("Preferences:: Opening answer buttons settings from search result")
            openPreferencesFragmentFromSearch(AnswerButtonsSettingsFragment())
            return
        }

        val fragment = getFragmentFromXmlRes(result.resourceFile) ?: return
        openPreferencesFragmentFromSearch(fragment, result)
    }

    internal fun openSettingsDialog(
        fragmentClassName: String,
        fragmentArgs: Bundle? = null,
    ) {
        showSettingsDialog(SettingsDialogFragment.newInstance(fragmentClassName, fragmentArgs), fragmentClassName)
    }

    internal fun openSettingsDialog(
        fragment: Fragment,
        highlight: SearchPreferenceResult? = null,
    ) {
        showSettingsDialog(SettingsDialogFragment.newInstance(fragment, highlight), fragment.javaClass.name)
    }

    internal fun openSettingsDialogs(): List<SettingsDialogFragment> =
        childFragmentManager.fragments.filterIsInstance<SettingsDialogFragment>().filter { !it.isRemoving }

    internal fun topSettingsDialog(): SettingsDialogFragment? = openSettingsDialogs().lastOrNull()

    internal inline fun <reified F : Fragment> findHostedSettingsFragment(): F? =
        openSettingsDialogs().asReversed().firstNotNullOfOrNull { it.contentFragment as? F }
            ?: childFragmentManager.findFragmentByTag(F::class.java.name) as? F

    private fun showSettingsDialog(
        dialog: SettingsDialogFragment,
        className: String,
    ) {
        val depth = openSettingsDialogs().size
        dialog.onDismissedCallback = { syncDialogBackCallback(excluding = dialog) }
        dialog.show(childFragmentManager, "${SettingsDialogFragment.TAG_PREFIX}${depth}_$className")
        dialogBackPressedCallback.isEnabled = true
    }

    private fun syncDialogBackCallback(excluding: SettingsDialogFragment? = null) {
        dialogBackPressedCallback.isEnabled = openSettingsDialogs().any { it !== excluding }
    }

    private fun openPreferencesFragmentFromSearch(
        fragment: Fragment,
        highlight: SearchPreferenceResult? = null,
    ) {
        parentFragmentManager.popBackStack() // clear the search fragment from the backstack
        openSettingsDialog(fragment, highlight)
    }

    /**
     * Always keeps Level 1 [HeaderFragment] in [R.id.settings_container].
     * If [EXTRA_INITIAL_FRAGMENT] specifies a subscreen, opens it as a centered modal dialog
     * stacked above [HeaderFragment].
     */
    private fun loadInitialSubscreen() {
        val header = HeaderFragment()
        childFragmentManager.commit {
            replace(R.id.settings_container, header, header::class.java.name)
        }
        val fragmentClassName = arguments?.getString(EXTRA_INITIAL_FRAGMENT)
        if (!fragmentClassName.isNullOrBlank() && fragmentClassName != HeaderFragment::class.java.name) {
            openSettingsDialog(fragmentClassName)
        }
    }
}

/**
 * Host activity for [PreferencesFragment].
 *
 * Only necessary because [SearchConfiguration] demands an activity that implements
 * [SearchPreferenceResultListener].
 */
class PreferencesActivity :
    SingleFragmentActivity(),
    SearchPreferenceResultListener {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?,
                ) {
                    if (f !is SearchPreferenceFragment) return
                    val recyclerView = v.findViewById<RecyclerView>(com.bytehamster.lib.preferencesearch.R.id.list)
                    ViewCompat.setOnApplyWindowInsetsListener(recyclerView) { view, insets ->
                        val bars =
                            insets.getInsets(
                                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                                    WindowInsetsCompat.Type.ime(),
                            )
                        view.updatePadding(bottom = bars.bottom)
                        insets
                    }
                }
            },
            false,
        )
    }

    override fun onSearchResultClicked(result: SearchPreferenceResult) {
        val fragment = supportFragmentManager.findFragmentByTag(FRAGMENT_TAG)
        if (fragment is SearchPreferenceResultListener) {
            fragment.onSearchResultClicked(result)
        }
    }

    companion object {
        /**
         * Builds an [Intent] which opens [PreferencesFragment], optionally at [initialFragment].
         *
         * Prefer navigating via `PreferencesDestination`.
         */
        fun getIntent(
            context: Context,
            initialFragment: KClass<out Fragment>? = null,
        ): Intent {
            val arguments = Bundle().apply { putString(EXTRA_INITIAL_FRAGMENT, initialFragment?.jvmName) }
            return Intent(context, PreferencesActivity::class.java).apply {
                putExtra(EXTRA_FRAGMENT_NAME, PreferencesFragment::class.jvmName)
                putExtra(EXTRA_FRAGMENT_ARGS, arguments)
            }
        }
    }
}

// Only enable AnkiDroid notifications unrelated to due reminders
@LegacyNotifications("Magic number which is no longer needed")
const val PENDING_NOTIFICATIONS_ONLY = 1000000

const val EXTRA_INITIAL_FRAGMENT = "initial_fragment"

/**
 * @return the [SettingsFragment] which uses the given [screen] resource.
 * i.e. [SettingsFragment.preferenceResource] value is the same of [screen]
 */
fun getFragmentFromXmlRes(
    @XmlRes screen: Int,
): SettingsFragment? =
    when (screen) {
        R.xml.preferences_general -> GeneralSettingsFragment()
        R.xml.preferences_reviewing -> ReviewingSettingsFragment()
        R.xml.preferences_sync -> SyncSettingsFragment()
        R.xml.preferences_custom_sync_server -> CustomSyncServerSettingsFragment()
        R.xml.preferences_notifications -> NotificationsSettingsFragment()
        R.xml.preferences_appearance -> AppearanceSettingsFragment()
        R.xml.preferences_controls -> ControlsSettingsFragment()
        R.xml.preferences_reviewer_controls -> ControlsSettingsFragment()
        R.xml.preferences_previewer_controls -> ControlsSettingsFragment()
        R.xml.preferences_advanced -> AdvancedSettingsFragment()
        R.xml.preferences_accessibility -> AccessibilitySettingsFragment()
        R.xml.preferences_developer_options -> DeveloperOptionsFragment()
        R.xml.preferences_reviewer -> ReviewerOptionsFragment()
        R.xml.preferences_custom_buttons -> CustomButtonsSettingsFragment()
        else -> null
    }
