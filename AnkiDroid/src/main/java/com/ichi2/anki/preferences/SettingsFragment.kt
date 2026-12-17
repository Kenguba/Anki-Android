// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.XmlRes
import androidx.core.view.ViewCompat
import androidx.core.view.ViewGroupCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.updatePadding
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceManager.OnPreferenceTreeClickListener
import com.ichi2.anki.analytics.AnkiDroidUsageAnalytics
import com.ichi2.anki.common.analytics.Analytics
import com.ichi2.anki.common.analytics.AnalyticsEvent
import com.ichi2.anki.common.analytics.getPreferenceReportableValue
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.databinding.FragmentSettingsBinding
import com.ichi2.anki.ui.topbar.MyTopAppBarTokens
import com.ichi2.preferences.DialogFragmentProvider
import com.ichi2.utils.AnchoredPreferenceDropdown
import com.ichi2.utils.UnifiedListPreferenceDialogFragmentCompat
import dev.androidbroadcast.vbpd.viewBinding
import timber.log.Timber

abstract class SettingsFragment :
    PreferenceFragmentCompat(),
    OnPreferenceTreeClickListener,
    SharedPreferences.OnSharedPreferenceChangeListener,
    PreferenceXmlSource {
    /** @return The XML file which defines the preferences displayed by this PreferenceFragment
     */
    @get:XmlRes
    abstract override val preferenceResource: Int

    protected val binding by viewBinding(FragmentSettingsBinding::bind)

    abstract fun initSubscreen()

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        Analytics.send(AnalyticsEvent.SettingTapped(preference.key))
        return super.onPreferenceTreeClick(preference)
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?,
    ) {
        if (key !in AnkiDroidUsageAnalytics.reportablePreferences) {
            return
        }
        if (key != null) {
            val valueToReport = getPreferenceReportableValue(sharedPreferences.get(key))
            Analytics.send(AnalyticsEvent.SettingChanged(key, valueToReport))
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View =
        FragmentSettingsBinding
            .inflate(inflater, container, false)
            .apply {
                listContainer.addView(super.onCreateView(inflater, container, savedInstanceState))
            }.root

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val ctx = requireContext()
        val inDialog = parentFragment is SettingsDialogFragment
        view.setBackgroundColor(if (inDialog) ShareStyleTokens.clCard(ctx) else ShareStyleTokens.clBg(ctx))
        val title = preferenceManager?.preferenceScreen?.title ?: ""
        binding.myTopAppBar.apply {
            this.title = title
            if (inDialog) {
                applyStatusBarInsets = false
                setBackgroundColor(ShareStyleTokens.clCard(ctx))
            }
            setNavigationMode(MyTopAppBarTokens.NavMode.BACK)
            setOnNavigationClickListener {
                if (!SettingsDialogFragment.dismissHost(this@SettingsFragment)) {
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        }

        val bottomSafePaddingPx = (if (inDialog) ShareStyleTokens.PD_16 else BOTTOM_SAFE_PADDING_DP).dp.toPx(ctx)
        listView.apply {
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            updatePadding(bottom = bottomSafePaddingPx)
        }
        setDivider(null)
        setDividerHeight(0)
        listView.addItemDecoration(
            SettingsGroupedCardDecoration(
                ctx,
                firstCategoryTopDp = categoryGapDp,
                categoryGapDp = categoryGapDp,
                categoryBottomDp = categoryBottomDp,
                showFragmentChevron = showFragmentChevron,
                cardColorOverride = if (inDialog) ShareStyleTokens.clCard2(ctx) else null,
            ),
        )
        preferenceScreen?.let { AnchoredPreferenceDropdown.suppressDuplicateSummaries(it) }
        AnchoredPreferenceDropdown.install(listView)

        ViewGroupCompat.installCompatInsetsDispatch(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout() or ime())
            view.updatePadding(
                left = bars.left,
                right = bars.right,
            )
            listView.updatePadding(bottom = bottomSafePaddingPx + bars.bottom)
            insets
        }
    }

    override fun onCreatePreferences(
        savedInstanceState: Bundle?,
        rootKey: String?,
    ) {
        Analytics.sendAnalyticsScreenView(analyticsScreenNameConstant)
        addPreferencesFromResource(preferenceResource)
        initSubscreen()
    }

    protected open val showFragmentChevron: Boolean
        get() = false

    protected open val categoryGapDp: Int?
        get() = null

    protected open val categoryBottomDp: Int?
        get() = null

    protected abstract val analyticsScreenNameConstant: String

    @Suppress("deprecation") // setTargetFragment #9452
    // androidx.preference.PreferenceDialogFragmentCompat uses the deprecated method
    // `getTargetFragment()`, which throws if `setTargetFragment()` isn't used before.
    // While this isn't fixed on upstream, suppress the deprecation warning
    override fun onDisplayPreferenceDialog(preference: Preference) {
        if (preference is ListPreference &&
            preference !is DialogFragmentProvider &&
            AnchoredPreferenceDropdown.isShortDropdownCandidate(preference)
        ) {
            val anchor = AnchoredPreferenceDropdown.findAnchorView(listView, preference) ?: listView
            AnchoredPreferenceDropdown.show(anchor, preference, dragMode = false)
            return
        }
        val dialogFragment =
            (preference as? DialogFragmentProvider)?.makeDialogFragment()
                ?: if (preference is ListPreference) {
                    UnifiedListPreferenceDialogFragmentCompat()
                } else {
                    return super.onDisplayPreferenceDialog(preference)
                }
        Timber.d("displaying custom preference: ${dialogFragment::class.simpleName}")
        dialogFragment.arguments = Bundle().apply { putString(ARG_PREFERENCE_KEY, preference.key) }
        dialogFragment.setTargetFragment(this, 0)
        dialogFragment.show(parentFragmentManager, "androidx.preference.PreferenceFragment.DIALOG")
    }

    override fun onStart() {
        super.onStart()
        PreferenceManager
            .getDefaultSharedPreferences(requireContext())
            .registerOnSharedPreferenceChangeListener(this)
    }

    override fun onStop() {
        super.onStop()
        PreferenceManager
            .getDefaultSharedPreferences(requireContext())
            .unregisterOnSharedPreferenceChangeListener(this)
    }

    companion object {
        const val ARG_PREFERENCE_KEY = "key"
        const val BOTTOM_SAFE_PADDING_DP = ShareStyleTokens.PD_48
    }
}

interface PreferenceXmlSource {
    @get:XmlRes
    val preferenceResource: Int
}
