// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Intent
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.setIntroductionSlidesShown
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.preferences.RelatedSettingsPreference
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowAlertDialog

@RunWith(AndroidJUnit4::class)
class SettingsAndSyncUiPolishTest : RobolectricTest() {
    @Test
    fun `item 8 and 12 - settings header uses back arrow and updated group order with reviewing at bottom of interface`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val header = HeaderFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, header)
                }

                // Item 8: HeaderFragment top app bar uses BACK arrow (not CLOSE X)
                val topBar = header.requireView().findViewById<MyTopAppBarView>(R.id.my_top_app_bar)
                val upDesc = activity.getString(androidx.appcompat.R.string.abc_action_bar_up_description)
                fun hasDesc(v: View, target: String): Boolean =
                    v.contentDescription?.toString() == target ||
                        (v is ViewGroup && (0 until v.childCount).any { hasDesc(v.getChildAt(it), target) })
                assertThat(hasDesc(topBar, upDesc), equalTo(true))
                assertThat(hasDesc(topBar, activity.getString(CommonString.close)), equalTo(false))

                // Round 5 Item 1: AccountHeaderPreference + Sync/Backup/IO merged into one top card without Sync category title
                val topPrefs = (0 until header.preferenceScreen.preferenceCount).map { header.preferenceScreen.getPreference(it) }
                assertThat(topPrefs[1], instanceOf(AccountHeaderPreference::class.java))
                assertThat(topPrefs[2].key, equalTo(activity.getString(R.string.pref_sync_screen_key)))
                assertThat(topPrefs[3].key, equalTo(activity.getString(R.string.pref_backup_limits_screen_key)))
                assertThat(topPrefs[4].key, equalTo(activity.getString(R.string.pref_settings_io_screen_key)))

                val categories = topPrefs.filterIsInstance<PreferenceCategory>()
                assertThat(
                    categories.map { it.title?.toString() },
                    contains(
                        activity.getString(CommonString.pref_cat_general),
                        activity.getString(CommonString.pref_group_interface),
                        activity.getString(CommonString.pref_cat_advanced),
                    ),
                )

                // Round 5 Item 2: Appearance moved into General between General and Notifications
                val generalCat = categories[0]
                val generalKeys = (0 until generalCat.preferenceCount).map { generalCat.getPreference(it).key }
                assertThat(
                    generalKeys.take(3),
                    contains(
                        activity.getString(R.string.pref_general_screen_key),
                        activity.getString(R.string.pref_appearance_screen_key),
                        activity.getString(R.string.pref_notifications_screen_key),
                    ),
                )

                // Interface retains Study screen, Controls, Accessibility, Reviewing (no Appearance)
                val interfaceCat = categories[1]
                val interfaceKeys = (0 until interfaceCat.preferenceCount).map { interfaceCat.getPreference(it).key }
                assertThat(
                    interfaceKeys,
                    contains(
                        activity.getString(R.string.new_reviewer_options_key),
                        activity.getString(R.string.pref_controls_screen_key),
                        activity.getString(R.string.pref_accessibility_screen_key),
                        activity.getString(R.string.pref_reviewing_screen_key),
                    ),
                )
            }
        }
    }

    @Test
    fun `item 9 - backup and import-export dialogs omit redundant close X button`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val header = HeaderFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, header)
                }
                val closeDesc = activity.getString(CommonString.close)

                fun findViewWithContentDescription(root: View?, desc: String): View? {
                    if (root == null) return null
                    if (root.contentDescription?.toString() == desc) return root
                    if (root is ViewGroup) {
                        for (i in 0 until root.childCount) {
                            findViewWithContentDescription(root.getChildAt(i), desc)?.let { return it }
                        }
                    }
                    return null
                }

                // Click Backups preference to open BackupLimitsPresenter dialog
                val backupsPref = header.findPreference<Preference>(activity.getString(R.string.pref_backup_limits_screen_key))!!
                backupsPref.onPreferenceClickListener!!.onPreferenceClick(backupsPref)
                val backupDialog = ShadowAlertDialog.getLatestDialog()
                assertThat(backupDialog, notNullValue())
                assertThat(findViewWithContentDescription(backupDialog.window?.decorView, closeDesc), nullValue())
                backupDialog.dismiss()

                // Click Import/Export settings preference to open SettingsPortUi dialog
                val portPref = header.findPreference<Preference>(activity.getString(R.string.pref_settings_io_screen_key))!!
                portPref.onPreferenceClickListener!!.onPreferenceClick(portPref)
                val portDialog = ShadowAlertDialog.getLatestDialog()
                assertThat(portDialog, notNullValue())
                assertThat(findViewWithContentDescription(portDialog.window?.decorView, closeDesc), nullValue())
                portDialog.dismiss()
            }
        }
    }

    @Test
    fun `item 10 and 11 - appearance uses unified related settings category and single-layer theme card`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                // Item 11: Theme layout has no nested MaterialCardView
                val themeView = LayoutInflater.from(activity).inflate(R.layout.preference_theme_segmented, null)
                assertThat(themeView, instanceOf(LinearLayout::class.java))
                fun hasMaterialCard(v: View): Boolean =
                    v is MaterialCardView || (v is ViewGroup && (0 until v.childCount).any { hasMaterialCard(v.getChildAt(it)) })
                assertThat(hasMaterialCard(themeView), equalTo(false))

                // Item 10: AppearanceSettingsFragment has no RelatedSettingsPreference and uses standard PreferenceCategory
                val frag = AppearanceSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, frag)
                }
                val all =
                    (0 until frag.preferenceScreen.preferenceCount).flatMap { i ->
                        val p = frag.preferenceScreen.getPreference(i)
                        if (p is PreferenceCategory) {
                            listOf(p) + (0 until p.preferenceCount).map { j -> p.getPreference(j) }
                        } else {
                            listOf(p)
                        }
                    }
                assertThat(all.none { it is RelatedSettingsPreference }, equalTo(true))
                val relatedCat =
                    all.filterIsInstance<PreferenceCategory>().firstOrNull {
                        it.title?.toString() == activity.getString(CommonString.related_settings_title)
                    }
                assertThat(relatedCat, notNullValue())
                assertThat(relatedCat!!.preferenceCount, equalTo(1))
                assertThat(
                    relatedCat.getPreference(0).fragment,
                    equalTo(AccessibilitySettingsFragment::class.java.name),
                )
            }
        }
    }

    @Test
    fun `item 7 and 13 - sync ring stays strictly determinate and deck search aligns icon without hint-cursor overlap`() {
        setIntroductionSlidesShown(true)
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())

        // Item 7: updateSyncRing never switches to indeterminate spinning
        val menu = org.robolectric.fakes.RoboMenu(deckPicker)
        val syncActionView = LayoutInflater.from(deckPicker).inflate(R.layout.view_sync_progress_layout, null)
        menu.add(0, R.id.action_sync, 0, "Sync").actionView = syncActionView
        deckPicker.setupMediaSyncMenuItem(menu)
        val ring = syncActionView.findViewById<CircularProgressIndicator>(R.id.progress_indicator)
        assertThat(ring, notNullValue())
        deckPicker.updateSyncRing(true, 0)
        assertThat(ring.isVisible, equalTo(true))
        assertThat(ring.isIndeterminate, equalTo(false))
        assertThat(ring.progress, equalTo(0))

        deckPicker.updateSyncRing(true, 33)
        assertThat(ring.isIndeterminate, equalTo(false))
        assertThat(ring.progress, equalTo(33))

        deckPicker.updateSyncRing(true, -1)
        assertThat(ring.isIndeterminate, equalTo(false))
        assertThat(ring.progress, equalTo(33))

        deckPicker.updateSyncRing(true, 100)
        assertThat(ring.isIndeterminate, equalTo(false))
        assertThat(ring.progress, equalTo(100))

        deckPicker.updateSyncRing(false)
        assertThat(ring.isVisible, equalTo(false))
        assertThat(ring.progress, equalTo(0))

        // Item 13: Deck search box has start icon, center_vertical gravity, no font padding, and hides hint on focus
        val search = deckPicker.findViewById<EditText>(R.id.bookshelf_search_input)
        assertThat(search, notNullValue())
        assertThat(search.gravity and Gravity.VERTICAL_GRAVITY_MASK, equalTo(Gravity.CENTER_VERTICAL))
        assertThat(search.includeFontPadding, equalTo(false))
        assertThat(search.compoundDrawablePadding, greaterThan(0))
        assertThat(search.compoundDrawablesRelative[0], notNullValue())
        val initialHint = search.hint?.toString()
        assertThat(initialHint, equalTo(deckPicker.getString(CommonString.search_decks)))
        search.onFocusChangeListener?.onFocusChange(search, true)
        assertThat(search.hint?.toString(), equalTo(""))
        search.onFocusChangeListener?.onFocusChange(search, false)
        assertThat(search.hint?.toString(), equalTo(initialHint))
    }

    @Test
    fun `round 5 item 3 - general settings removes redundant full-screen nav drawer toggle`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val frag = GeneralSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, frag)
                }
                assertThat(frag.findPreference<Preference>("gestureFullScreenNavigationDrawer"), nullValue())
            }
        }
    }
}
