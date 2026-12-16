// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.ActivityNotFoundException
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.core.app.ActivityCompat
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.common.utils.android.systemIsInNightMode
import com.ichi2.anki.deckpicker.BackgroundImage
import com.ichi2.anki.deckpicker.BackgroundImage.FileSizeResult
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.themes.Themes
import com.ichi2.themes.Themes.updateCurrentTheme
import com.ichi2.utils.negativeButton
import com.ichi2.utils.positiveButton
import com.ichi2.utils.show
import com.ichi2.utils.title
import timber.log.Timber
import com.ichi2.anki.common.android.R as CommonR

class AppearanceSettingsFragment : SettingsFragment() {
    private var backgroundImage: Preference? = null
    private var removeBackgroundPref: Preference? = null
    override val preferenceResource: Int
        get() = R.xml.preferences_appearance
    override val showFragmentChevron: Boolean
        get() = true
    override val analyticsScreenNameConstant: String
        get() = "prefs.appearance"

    override fun initSubscreen() {
        preferenceScreen.title = TR.preferencesAppearance()

        // Configure background
        backgroundImage = requirePreference<Preference>("deckPickerBackground")
        backgroundImage!!.title = TR.sentenceCase.selectImage
        removeBackgroundPref = requirePreference<Preference>("removeWallPaper")
        backgroundImage!!.onPreferenceClickListener =
            Preference.OnPreferenceClickListener {
                try {
                    backgroundImageResultLauncher.launch("image/*")
                } catch (ex: ActivityNotFoundException) {
                    Timber.w(ex, "No app found to handle background preference change request")
                    activity?.showSnackbar(CommonString.activity_start_failed)
                }
                true
            }
        removeBackgroundPref?.setOnPreferenceClickListener {
            showRemoveBackgroundImageDialog()
            true
        }

        // Initially update visibility based on whether a background exists
        updateRemoveBackgroundVisibility()

        setupThemePreferences()
    }

    private fun updateRemoveBackgroundVisibility() {
        removeBackgroundPref?.isVisible = BackgroundImage.shouldBeShown(requireContext())
    }

    private fun showRemoveBackgroundImageDialog() {
        AlertDialog.Builder(requireContext()).show {
            title(CommonString.remove_background_image)
            positiveButton(CommonString.dialog_remove) {
                if (BackgroundImage.remove(requireContext())) {
                    showSnackbar(CommonString.background_image_removed)
                    updateRemoveBackgroundVisibility()
                } else {
                    showSnackbar(CommonString.error_deleting_image)
                }
            }
            negativeButton(CommonString.dialog_keep)
        }
    }

    private fun setupThemePreferences() {
        val appTheme = Prefs.appTheme
        val appThemePref = requirePreference<ListPreference>(R.string.app_theme_key)
        val dayThemePref = requirePreference<ListPreference>(R.string.day_theme_key)
        val nightThemePref = requirePreference<ListPreference>(R.string.night_theme_key)

        dayThemePref.isEnabled = appTheme != AppTheme.NIGHT
        nightThemePref.isEnabled = appTheme != AppTheme.DAY

        // Remove follow system options in android versions which do not have system dark mode
        // When minSdk reaches 29, the only necessary change is to remove this if-block
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            // Drop "Follow system" option (the first one)
            appThemePref.entries = resources.getStringArray(R.array.app_theme_labels).drop(1).toTypedArray()
            appThemePref.entryValues = resources.getStringArray(CommonR.array.app_theme_values).drop(1).toTypedArray()
            if (appTheme == AppTheme.FOLLOW_SYSTEM) {
                appThemePref.value = getString(Themes.currentTheme.entryResId)
            }
        }

        appThemePref.setOnPreferenceChangeListener { newValue ->
            if (newValue != appThemePref.value) {
                val previousTheme = Themes.currentTheme
                appThemePref.value = newValue
                updateCurrentTheme(requireContext())

                if (previousTheme != Themes.currentTheme) {
                    ActivityCompat.recreate(requireActivity())
                } else {
                    dayThemePref.isEnabled = newValue != getString(AppTheme.NIGHT.entryResId)
                    nightThemePref.isEnabled = newValue != getString(AppTheme.DAY.entryResId)
                }
            }
        }

        dayThemePref.setOnPreferenceChangeListener { newValue ->
            if (
                newValue != dayThemePref.value &&
                (appTheme == AppTheme.DAY || (appTheme == AppTheme.FOLLOW_SYSTEM && !systemIsInNightMode(requireContext())))
            ) {
                ActivityCompat.recreate(requireActivity())
            }
        }

        nightThemePref.setOnPreferenceChangeListener { newValue ->
            if (
                newValue != nightThemePref.value &&
                (appTheme == AppTheme.NIGHT || (appTheme == AppTheme.FOLLOW_SYSTEM && systemIsInNightMode(requireContext())))
            ) {
                ActivityCompat.recreate(requireActivity())
            }
        }

        findThemeSegmentedPreference()?.apply {
            onAppThemeSelected = { selected ->
                val newValue = getString(selected.entryResId)
                if (newValue != appThemePref.value) {
                    val previousTheme = Themes.currentTheme
                    appThemePref.value = newValue
                    updateCurrentTheme(requireContext())
                    if (previousTheme != Themes.currentTheme) {
                        ActivityCompat.recreate(requireActivity())
                    } else {
                        dayThemePref.isEnabled = selected != AppTheme.NIGHT
                        nightThemePref.isEnabled = selected != AppTheme.DAY
                        refresh()
                    }
                }
            }
            onDayThemeSelected = { selected ->
                val newValue = getString(selected.entryResId)
                if (newValue != dayThemePref.value) {
                    dayThemePref.value = newValue
                    updateCurrentTheme(requireContext())
                    val curAppTheme = Prefs.appTheme
                    if (curAppTheme == AppTheme.DAY || (curAppTheme == AppTheme.FOLLOW_SYSTEM && !systemIsInNightMode(requireContext()))) {
                        ActivityCompat.recreate(requireActivity())
                    } else {
                        refresh()
                    }
                }
            }
            onNightThemeSelected = { selected ->
                val newValue = getString(selected.entryResId)
                if (newValue != nightThemePref.value) {
                    nightThemePref.value = newValue
                    updateCurrentTheme(requireContext())
                    val curAppTheme = Prefs.appTheme
                    if (curAppTheme == AppTheme.NIGHT || (curAppTheme == AppTheme.FOLLOW_SYSTEM && systemIsInNightMode(requireContext()))) {
                        ActivityCompat.recreate(requireActivity())
                    } else {
                        refresh()
                    }
                }
            }
        }
    }

    private fun findThemeSegmentedPreference(): ThemeSegmentedPreference? {
        for (i in 0 until preferenceScreen.preferenceCount) {
            val top = preferenceScreen.getPreference(i)
            if (top is ThemeSegmentedPreference) return top
            if (top is androidx.preference.PreferenceGroup) {
                for (j in 0 until top.preferenceCount) {
                    val child = top.getPreference(j)
                    if (child is ThemeSegmentedPreference) return child
                }
            }
        }
        return null
    }

    private val backgroundImageResultLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { selectedImage ->
            if (selectedImage == null) {
                if (BackgroundImage.shouldBeShown(requireContext())) {
                    showRemoveBackgroundImageDialog()
                } else {
                    showSnackbar(CommonString.no_image_selected)
                }
                return@registerForActivityResult
            }
            // handling file may result in exception
            try {
                when (val sizeResult = BackgroundImage.validateBackgroundImageFileSize(this, selectedImage)) {
                    is FileSizeResult.FileTooLarge -> {
                        showThemedToast(requireContext(), getString(CommonString.image_max_size_allowed, sizeResult.maxMB), false)
                    }
                    is FileSizeResult.UncompressedBitmapTooLarge -> {
                        showThemedToast(
                            requireContext(),
                            getString(CommonString.image_dimensions_too_large, sizeResult.width, sizeResult.height),
                            false,
                        )
                    }
                    is FileSizeResult.OK -> {
                        BackgroundImage.import(this, selectedImage)
                        updateRemoveBackgroundVisibility()
                    }
                }
            } catch (e: OutOfMemoryError) {
                Timber.w(e)
                showSnackbar(getString(CommonString.error_selecting_image, e.localizedMessage))
            } catch (e: Exception) {
                Timber.w(e)
                showSnackbar(getString(CommonString.error_selecting_image, e.localizedMessage))
            }
        }

    companion object {
        val legacyStudyScreenSettings: List<Int> = emptyList()
    }
}
