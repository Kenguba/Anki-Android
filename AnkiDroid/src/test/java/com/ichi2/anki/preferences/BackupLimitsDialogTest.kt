// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CommonString
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.ui.preferences.screens.BackupLimitsPresenter
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class BackupLimitsDialogTest : RobolectricTest() {
    @Test
    fun `dialog renders four rows and steps interval by 1 minute`() =
        runTest {
            CollectionManager.getCollectionDirectory().mkdirs()
            val initial = col.backend.getPreferences().backups.minimumIntervalMins
        val activity = launchPreferences()
        val fragment = activity.fragment as PreferencesFragment
        val dialog = BackupLimitsPresenter(fragment).openDialog()
            advanceUntilIdle()
            advanceRobolectricLooper()
            advanceUntilIdle()
            advanceRobolectricLooper()

        assertTrue(dialog.isShowing)
        val root = dialog.window!!.decorView
        val texts = collectViews<TextView>(root).map { it.text.toString() }
        assertTrue(targetContext.getString(CommonString.pref__backups__dialog_note) in texts)
        assertTrue(targetContext.getString(CommonString.pref__minutes_between_automatic_backups__title) in texts)
        assertTrue(targetContext.getString(CommonString.pref__daily_backups_to_keep__title) in texts)
        assertTrue(targetContext.getString(CommonString.pref__weekly_backups_to_keep__title) in texts)
        assertTrue(targetContext.getString(CommonString.pref__monthly_backups_to_keep__title) in texts)

        val plusButtons = collectViews<ImageView>(root).filter { it.contentDescription == "+" }
        assertEquals(4, plusButtons.size)
        assertTrue(plusButtons[0].isEnabled)
        plusButtons[0].performClick()
            advanceUntilIdle()
            advanceRobolectricLooper()
            advanceUntilIdle()
            advanceRobolectricLooper()

        assertEquals(initial + 1, col.backend.getPreferences().backups.minimumIntervalMins)
        dialog.dismiss()
        }

    @Test
    fun `minus button disables at minimum boundary`() =
        runTest {
            CollectionManager.getCollectionDirectory().mkdirs()
            val prefs = col.backend.getPreferences()
        val updated =
            prefs.toBuilder()
                .setBackups(prefs.backups.toBuilder().setMinimumIntervalMins(5).setDaily(0).build())
                .build()
        col.backend.setPreferences(updated)

        val activity = launchPreferences()
        val fragment = activity.fragment as PreferencesFragment
        val dialog: AlertDialog = BackupLimitsPresenter(fragment).openDialog()
            advanceUntilIdle()
            advanceRobolectricLooper()
            advanceUntilIdle()
            advanceRobolectricLooper()

        val root = dialog.window!!.decorView
        val minusButtons = collectViews<ImageView>(root).filter { it.contentDescription == "-" }
        val plusButtons = collectViews<ImageView>(root).filter { it.contentDescription == "+" }
        assertEquals(4, minusButtons.size)
        assertTrue(plusButtons[0].isEnabled)
        assertFalse(minusButtons[0].isEnabled)
        assertEquals(ShareStyleTokens.OP_DIS, minusButtons[0].alpha)
        assertFalse(minusButtons[1].isEnabled)
        assertEquals(ShareStyleTokens.OP_DIS, minusButtons[1].alpha)
        dialog.dismiss()
        }

    private fun launchPreferences(): PreferencesActivity {
        val intent = PreferencesDestination.Root.toIntent(targetContext)
        val controller =
            Robolectric
                .buildActivity(PreferencesActivity::class.java, intent)
                .create()
                .start()
                .resume()
        saveControllerForCleanup(controller)
        return controller.get()
    }

    private inline fun <reified T : View> collectViews(root: View): List<T> =
        mutableListOf<T>().also { walk(root, T::class.java, it) }

    private fun <T : View> walk(
        v: View,
        cls: Class<T>,
        out: MutableList<T>,
    ) {
        if (cls.isInstance(v)) out.add(cls.cast(v)!!)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i), cls, out)
        }
    }
}
