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
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.SyncWaterFillView
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.setIntroductionSlidesShown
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
    fun `item 8 and 12 - settings header uses back arrow and updated group order without top-level backup`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val header = HeaderFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, header)
                }

                val topBar = header.requireView().findViewById<MyTopAppBarView>(R.id.my_top_app_bar)
                val upDesc = activity.getString(androidx.appcompat.R.string.abc_action_bar_up_description)
                fun hasDesc(v: View, target: String): Boolean =
                    v.contentDescription?.toString() == target ||
                        (v is ViewGroup && (0 until v.childCount).any { hasDesc(v.getChildAt(it), target) })
                assertThat(hasDesc(topBar, upDesc), equalTo(true))
                assertThat(hasDesc(topBar, activity.getString(CommonString.close)), equalTo(false))

                // Round 6 Item 6: Backup removed from top card; Account + Sync + IO remain
                val topPrefs = (0 until header.preferenceScreen.preferenceCount).map { header.preferenceScreen.getPreference(it) }
                assertThat(topPrefs[1], instanceOf(AccountHeaderPreference::class.java))
                assertThat(topPrefs[2].key, equalTo(activity.getString(R.string.pref_sync_screen_key)))
                assertThat(topPrefs[3].key, equalTo(activity.getString(R.string.pref_settings_io_screen_key)))
                assertThat(header.findPreference<Preference>(activity.getString(R.string.pref_backup_limits_screen_key)), nullValue())

                val categories = topPrefs.filterIsInstance<PreferenceCategory>()
                assertThat(
                    categories.map { it.title?.toString() },
                    contains(
                        activity.getString(CommonString.pref_cat_general),
                        activity.getString(CommonString.pref_group_interface),
                        activity.getString(CommonString.pref_cat_advanced),
                    ),
                )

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
    fun `item 9 and r6 item 6 - sync settings refactored into two groups and backup dialogs omit close X`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val syncFrag = SyncSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, syncFrag)
                }

                // Exact 2 groups: Cloud Sync + Local Backup (zero Advanced category residue)
                val cats = (0 until syncFrag.preferenceScreen.preferenceCount).map { syncFrag.preferenceScreen.getPreference(it) }
                    .filterIsInstance<PreferenceCategory>()
                assertThat(cats.size, equalTo(2))
                assertThat(cats[0].title?.toString(), equalTo(activity.getString(CommonString.pref_cat_sync_cloud)))
                assertThat(cats[1].title?.toString(), equalTo(activity.getString(CommonString.pref_cat_sync_local_backup)))

                val cloudKeys = (0 until cats[0].preferenceCount).map { cats[0].getPreference(it).key }
                assertThat(
                    cloudKeys,
                    contains(
                        activity.getString(R.string.sync_account_key),
                        activity.getString(R.string.custom_sync_server_key),
                        activity.getString(R.string.sync_fetch_media_key),
                        activity.getString(R.string.automatic_sync_choice_key),
                        activity.getString(R.string.sync_status_badge_key),
                        activity.getString(R.string.sync_io_timeout_secs_key),
                        activity.getString(R.string.one_way_sync_key),
                        activity.getString(R.string.metered_sync_key),
                    ),
                )

                val backupKeys = (0 until cats[1].preferenceCount).map { cats[1].getPreference(it).key }
                assertThat(
                    backupKeys,
                    contains(
                        activity.getString(R.string.pref_backup_limits_screen_key),
                        activity.getString(R.string.pref_restore_backup_key),
                    ),
                )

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

                // Click Backup frequency preference in SyncSettingsFragment
                val backupsPref = syncFrag.findPreference<Preference>(activity.getString(R.string.pref_backup_limits_screen_key))!!
                backupsPref.onPreferenceClickListener!!.onPreferenceClick(backupsPref)
                val backupDialog = ShadowAlertDialog.getLatestDialog()
                assertThat(backupDialog, notNullValue())
                assertThat(findViewWithContentDescription(backupDialog.window?.decorView, closeDesc), nullValue())
                backupDialog.dismiss()
            }
        }
    }

    @Test
    fun `item 10 and 11 - appearance uses unified related settings category and single-layer theme card`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val themeView = LayoutInflater.from(activity).inflate(R.layout.preference_theme_segmented, null)
                assertThat(themeView, instanceOf(LinearLayout::class.java))
                fun hasMaterialCard(v: View): Boolean =
                    v is MaterialCardView || (v is ViewGroup && (0 until v.childCount).any { hasMaterialCard(v.getChildAt(it)) })
                assertThat(hasMaterialCard(themeView), equalTo(false))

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
    fun `r6 item 1 and item 13 - sync water fill tracks real progress without idle ring and deck search aligns`() {
        setIntroductionSlidesShown(true)
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())

        val menu = org.robolectric.fakes.RoboMenu(deckPicker)
        val syncActionView = LayoutInflater.from(deckPicker).inflate(R.layout.view_sync_progress_layout, null)
        menu.add(0, R.id.action_sync, 0, "Sync").actionView = syncActionView
        deckPicker.setupMediaSyncMenuItem(menu)
        val water = syncActionView.findViewById<SyncWaterFillView>(R.id.progress_indicator)
        assertThat(water, notNullValue())
        assertThat(water.isSyncing, equalTo(false))
        assertThat(water.isVisible, equalTo(false))

        deckPicker.updateSyncRing(true, 0)
        assertThat(water.isSyncing, equalTo(true))
        assertThat(water.isVisible, equalTo(true))
        assertThat(water.progress, equalTo(0))

        deckPicker.updateSyncRing(true, 33)
        assertThat(water.isSyncing, equalTo(true))
        assertThat(water.progress, equalTo(33))

        deckPicker.updateSyncRing(true, -1)
        assertThat(water.progress, equalTo(33))

        deckPicker.updateSyncRing(true, 100)
        assertThat(water.progress, equalTo(100))

        deckPicker.updateSyncRing(false)
        assertThat(water.isSyncing, equalTo(false))
        assertThat(water.isVisible, equalTo(false))
        assertThat(water.progress, equalTo(0))

        // Deck search box alignment preserved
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
