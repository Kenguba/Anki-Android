// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2009 Nicolas Raoul <nicolas.raoul@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2009 Edu Zamora <edu.zasu@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2010 Norbert Nagold <norbert.nagold@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2012 Kostas Spyropoulos <inigo.aldana@gmail.com>
// SPDX-FileCopyrightText: Copyright (c) 2015 Timothy Rae <perceptualchaos2@gmail.com>

package com.ichi2.anki.preferences

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND
import android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.annotation.XmlRes
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.FragmentFactory
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentTransaction
import androidx.fragment.app.commit
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.themes.applyRouteStatusBar
import androidx.recyclerview.widget.RecyclerView
import com.bytehamster.lib.preferencesearch.SearchConfiguration
import com.bytehamster.lib.preferencesearch.SearchPreferenceFragment
import com.bytehamster.lib.preferencesearch.SearchPreferenceResult
import com.bytehamster.lib.preferencesearch.SearchPreferenceResultListener
import com.ichi2.anki.R
import com.ichi2.anki.SingleFragmentActivity
import com.ichi2.anki.common.android.Animations
import com.ichi2.anki.common.annotations.LegacyNotifications
import com.ichi2.anki.dialogs.DatabaseErrorDialog.DatabaseErrorDialogType
import com.ichi2.anki.dialogs.showDatabaseErrorDialogInDeckPicker
import com.ichi2.anki.preferences.HeaderFragment.Companion.getHeaderKeyForFragment
import com.ichi2.anki.reviewreminders.ScheduleRemindersFragment
import com.ichi2.anki.ui.preferences.screens.BackupLimitsPresenter
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.anki.utils.isWindowCompact
import com.ichi2.utils.FragmentFactoryUtils
import com.ichi2.utils.createUnified
import timber.log.Timber
import kotlin.reflect.KClass
import kotlin.reflect.jvm.jvmName
import com.ichi2.anki.ankicommon.R as AnkiCommonR
import com.ichi2.anki.common.style.ShareStyleTokens as S

class PreferencesFragment :
    Fragment(R.layout.fragment_preferences),
    PreferenceFragmentCompat.OnPreferenceStartFragmentCallback,
    SearchPreferenceResultListener {
    /**
     * Whether the Settings view is split in two.
     * If so, the left side contains the list of all preference categories, and the right side contains the category currently opened.
     * Otherwise, the same view is used to show the list of categories first, and then one specific category.
     */
    private val settingsIsSplit get() = !resources.isWindowCompact()

    private val childFragmentOnBackPressedCallback =
        object : OnBackPressedCallback(enabled = false) {
            override fun handleOnBackPressed() {
                Timber.i("back pressed - popping child backstack")
                childFragmentManager.popBackStack()
            }
        }

    private val childBackStackListener =
        FragmentManager.OnBackStackChangedListener {
            childFragmentOnBackPressedCallback.isEnabled = childFragmentManager.backStackEntryCount > 0
        }

    private var bigScreenCallbacks: FragmentManager.FragmentLifecycleCallbacks? = null
    private var bigScreenBackStackListener: FragmentManager.OnBackStackChangedListener? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        setupBackCallbacks()

        // Load initial subscreen if activity is being first created
        if (savedInstanceState == null) {
            loadInitialSubscreen()
        }

        setupBigScreenLayout()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        childFragmentManager.removeOnBackStackChangedListener(childBackStackListener)
        bigScreenCallbacks?.let(childFragmentManager::unregisterFragmentLifecycleCallbacks)
        bigScreenCallbacks = null
        bigScreenBackStackListener?.let(childFragmentManager::removeOnBackStackChangedListener)
        bigScreenBackStackListener = null
    }

    override fun onPreferenceStartFragment(
        caller: PreferenceFragmentCompat,
        pref: Preference,
    ): Boolean {
        val className = pref.fragment ?: return false
        if (caller is ReviewerOptionsFragment || caller.parentFragment is OptDialog) {
            OptDialog().apply { arguments = Bundle().apply { putString("c", className) } }.show(childFragmentManager, null)
            return true
        }
        val fragmentClass = FragmentFactory.loadFragmentClass(requireActivity().classLoader, className)

        // #18963: Remove any subscreens after opening a new primary screen
        if (settingsIsSplit && caller is HeaderFragment) {
            childFragmentManager.popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }

        childFragmentManager.commit {
            setReorderingAllowed(true)
            replace(R.id.settings_container, fragmentClass, null)
            setFadeTransition(this)
            if (!settingsIsSplit || caller !is HeaderFragment) {
                addToBackStack(null)
            }
        }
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
            requireActivity().showDatabaseErrorDialogInDeckPicker(DatabaseErrorDialogType.DIALOG_RESTORE_BACKUP)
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
        if (result.key in answerButtonsKeys) {
            Timber.i("Preferences:: Opening answer buttons settings from search result")
            openPreferencesFragmentFromSearch(AnswerButtonsSettingsFragment())
            return
        }

        val fragment = getFragmentFromXmlRes(result.resourceFile) ?: return
        openPreferencesFragmentFromSearch(fragment)

        if (fragment is ControlsSettingsFragment) {
            fragment.highlightPreference(result)
        } else {
            result.highlight(fragment as PreferenceFragmentCompat)
        }
    }

    private fun openPreferencesFragmentFromSearch(fragment: Fragment) {
        parentFragmentManager.popBackStack() // clear the search fragment from the backstack
        childFragmentManager.commit {
            replace(R.id.settings_container, fragment, fragment.javaClass.name)
            setFadeTransition(this)
            addToBackStack(fragment.javaClass.name)
        }
    }

    private fun setupBackCallbacks() {
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, childFragmentOnBackPressedCallback)
        childFragmentManager.addOnBackStackChangedListener(childBackStackListener)
        childFragmentOnBackPressedCallback.isEnabled = childFragmentManager.backStackEntryCount > 0
    }

    private fun setupBigScreenLayout() {
        if (!settingsIsSplit) return

        // Configure the toolbars
        val callbacks =
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    fragment: Fragment,
                    view: View,
                    savedInstanceState: Bundle?,
                ) {
                    // In split-screen mode, keep Back on nested subscreens and NONE on top-level detail pane
                    if (fragment !is HeaderFragment && fragment !is OptDialog) {
                        val navMode =
                            if (childFragmentManager.backStackEntryCount > 0) {
                                MyTopAppBarTokens.NavMode.BACK
                            } else {
                                MyTopAppBarTokens.NavMode.NONE
                            }
                        view.findViewById<MyTopAppBarView>(R.id.my_top_app_bar)?.setNavigationMode(navMode)
                    }
                }

                override fun onFragmentCreated(
                    fm: FragmentManager,
                    fragment: Fragment,
                    savedInstanceState: Bundle?,
                ) {
                    if (fragment is HeaderFragment) return
                    val headerFragment = childFragmentManager.findFragmentById(R.id.lateral_nav_container)
                    val key = getHeaderKeyForFragment(fragment) ?: return
                    (headerFragment as? HeaderFragment)?.highlightPreference(key)
                }
            }
        bigScreenCallbacks = callbacks
        childFragmentManager.registerFragmentLifecycleCallbacks(callbacks, false)

        // Configure headers highlight
        val listener =
            FragmentManager.OnBackStackChangedListener {
                val headerFragment = childFragmentManager.findFragmentById(R.id.lateral_nav_container)
                if (headerFragment !is HeaderFragment) return@OnBackStackChangedListener
                val fragment = childFragmentManager.findFragmentById(R.id.settings_container) ?: return@OnBackStackChangedListener
                val key = getHeaderKeyForFragment(fragment) ?: return@OnBackStackChangedListener
                headerFragment.highlightPreference(key)
            }
        bigScreenBackStackListener = listener
        childFragmentManager.addOnBackStackChangedListener(listener)
    }

    private fun setFadeTransition(fragmentTransaction: FragmentTransaction) {
        if (Animations.areAnimationsEnabled(requireContext())) {
            fragmentTransaction.setCustomAnimations(
                AnkiCommonR.anim.slide_left_in,
                AnkiCommonR.anim.slide_left_out,
                AnkiCommonR.anim.slide_right_in,
                AnkiCommonR.anim.slide_right_out,
            )
        }
    }

    /**
     * Starts the first settings fragment, which by default is [HeaderFragment].
     * The initial fragment may be overridden by putting the java class name
     * of the fragment on an intent extra with the key [EXTRA_INITIAL_FRAGMENT]
     */
    private fun loadInitialSubscreen() {
        val fragmentClassName = arguments?.getString(EXTRA_INITIAL_FRAGMENT)
        val initialFragment =
            if (fragmentClassName == null) {
                if (!settingsIsSplit) HeaderFragment() else GeneralSettingsFragment()
            } else {
                FragmentFactoryUtils.instantiate<Fragment>(requireActivity(), fragmentClassName)
            }
        childFragmentManager.commit {
            replace(R.id.settings_container, initialFragment, initialFragment::class.java.name)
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
    private var dirty = 0
    private val pl = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k != null && DECK_KEYS.any { k == getString(it) }) dirty = dirty or if (k == getString(R.string.pref_language_key)) 3 else 1 }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyRouteStatusBar(ShareStyleTokens.clBg(this), findViewById(R.id.root_layout))
        sharedPrefs().registerOnSharedPreferenceChangeListener(pl)

        supportFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?,
                ) {
                    if (f !is SearchPreferenceFragment) return
                    MyTopAppBarView.alignSearchField(v, com.bytehamster.lib.preferencesearch.R.id.search)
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

    override fun onDestroy() { sharedPrefs().unregisterOnSharedPreferenceChangeListener(pl); super.onDestroy() }
    override fun finish() { if (dirty != 0) setResult(RESULT_OK, Intent().putExtra(EXTRA_LOCALE, (dirty and 2) != 0)); super.finish() }

    override fun onSearchResultClicked(result: SearchPreferenceResult) {
        val fragment = supportFragmentManager.findFragmentByTag(FRAGMENT_TAG)
        if (fragment is SearchPreferenceResultListener) {
            fragment.onSearchResultClicked(result)
        }
    }

    companion object {
        private val DECK_KEYS = intArrayOf(R.string.pref_language_key, R.string.app_theme_key, R.string.day_theme_key, R.string.night_theme_key, R.string.pref_deck_picker_background_key, R.string.dev_bottom_nav_key, R.string.deck_picker_view_mode_key, R.string.drawer_mode_key)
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
const val EXTRA_LOCALE = "locale_changed"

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
        else -> null
    }

class OptDialog : DialogFragment() {
    internal var isFullscreen = false
    private var card: FragmentContainerView? = null

    override fun onCreateDialog(s: Bundle?) =
        requireContext().let { c ->
            requireActivity().onBackPressedDispatcher.addCallback(this) { dismissAllowingStateLoss() }
            val box = FragmentContainerView(c).apply { id = R.id.settings_container }.also { card = it }
            AlertDialog
                .Builder(c, R.style.ThemeOverlay_AnkiDroid_AlertDialog_FullScreen)
                .setView(box)
                .createUnified(c)
                .apply {
                    window?.setWindowAnimations(0)
                    window?.setFormat(PixelFormat.TRANSLUCENT)
                }
        }

    override fun onStart() {
        super.onStart()
        val box = card ?: return
        if (box.childCount == 0) {
            val f = FragmentFactoryUtils.instantiate<Fragment>(requireActivity(), arguments?.getString("c") ?: return)
            childFragmentManager.commitNow { replace(box.id, f) }
        }
        box.doOnPreDraw { applyMode() }
    }

    internal fun applyMode() {
        val box = card ?: return
        val v = box.getChildAt(0) ?: return
        val w = dialog?.window ?: return
        val dm = resources.displayMetrics
        val maxH = dm.heightPixels * S.DLG_FULL_PCT / 100
        val bar = v.findViewById<MyTopAppBarView>(R.id.my_top_app_bar)
        val rv: RecyclerView? = v.findViewById(androidx.preference.R.id.recycler_view) ?: v.findViewById(R.id.recycler_view)
        val h =
            if (rv != null) {
                (bar?.height ?: 0) + rv.computeVerticalScrollRange() + rv.paddingTop + rv.paddingBottom
            } else {
                v.measuredHeight
            }
        val full = h == 0 || h >= maxH
        isFullscreen = full
        bar?.applyStatusBarInsets = full
        val bg = S.clBg(requireContext())
        val padV = if (full) 0 else (S.PD_16 * dm.density).toInt()
        box.updatePadding(top = padV, bottom = padV)
        box.clipToOutline = !full
        box.background = if (full) null else GradientDrawable().apply { setColor(bg); cornerRadius = S.RD_DLG * dm.density }
        if (full) {
            WindowCompat.setDecorFitsSystemWindows(w, false)
            w.clearFlags(FLAG_DIM_BEHIND)
            w.addFlags(FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            w.setBackgroundDrawable(ColorDrawable(bg))
            bar?.setBackgroundColor(bg)
            @Suppress("DEPRECATION")
            w.statusBarColor = Color.TRANSPARENT
            WindowInsetsControllerCompat(w, w.decorView).isAppearanceLightStatusBars = ColorUtils.calculateLuminance(bg) > 0.5
        } else {
            S.applyWindowMask(w)
            w.setGravity(Gravity.CENTER)
        }
        w.setLayout(MATCH_PARENT, if (full) MATCH_PARENT else (h + (S.PD_16 * 2 * dm.density).toInt()).coerceAtMost(maxH))
    }
}
