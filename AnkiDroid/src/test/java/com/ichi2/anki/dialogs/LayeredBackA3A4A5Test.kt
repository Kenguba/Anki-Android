// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs

import android.content.Intent
import android.widget.ListView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.NavigationDrawerActivity.Companion.EXTRA_EXPERIENCE_DRAWER
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.DeckOptionsEntry
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.setIntroductionSlidesShown
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LayeredBackA3A4A5Test : RobolectricTest() {
    @Test
    fun `a4 deck options selection dialog stays open after tapping an item`() {
        setIntroductionSlidesShown(true)
        val activity = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val entries =
            listOf(
                DeckOptionsEntry(deckId = 1L, name = "Default", isFiltered = false),
                DeckOptionsEntry(deckId = 2L, name = "Filtered", isFiltered = true),
            )
        var picked: Long? = null
        val dialog: AlertDialog = activity.showDeckOptionsSelectionDialog(entries) { picked = it.deckId }
        val list = dialog.findViewById<ListView>(R.id.deck_options_list)
        val row = list?.adapter?.getView(0, null, list)
        row?.performClick()
        assertThat(picked, equalTo(1L))
        assertThat(dialog.isShowing, equalTo(true))
        dialog.dismiss()
    }

    @Test
    fun `a5 experience drawer DeckPicker finishes directly on back despite double-tap pref`() {
        setIntroductionSlidesShown(true)
        targetContext.sharedPrefs().edit { putBoolean(targetContext.getString(R.string.exit_via_double_tap_back_key), true) }
        val intent = Intent().putExtra(EXTRA_EXPERIENCE_DRAWER, true)
        val activity = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, intent)
        // Close drawer if auto-opened, then press back once: must finish straight back to DrawerSettingsFragment.
        if (activity.isDrawerOpen) activity.onBackPressedDispatcher.onBackPressed()
        activity.onBackPressedDispatcher.onBackPressed()
        assertThat(activity.isFinishing, equalTo(true))
    }
}
