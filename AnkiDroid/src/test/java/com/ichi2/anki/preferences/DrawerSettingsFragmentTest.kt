// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertFalse
import org.junit.Test
import kotlin.test.assertNull
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DrawerSettingsFragmentTest : RobolectricTest() {
    private val statusField =
        DrawerSettingsFragment::class.java.getDeclaredField("statusBarWasVisible").apply {
            isAccessible = true
        }

    private fun readStatusBarWasVisible(fragment: DrawerSettingsFragment): Boolean? = statusField.get(fragment) as Boolean?

    private fun writeStatusBarWasVisible(
        fragment: DrawerSettingsFragment,
        value: Boolean?,
    ) {
        statusField.set(fragment, value)
    }

    @Test
    fun `statusBarWasVisible starts null and is omitted from savedInstanceState before sampling`() {
        val fragment = DrawerSettingsFragment()
        assertNull(readStatusBarWasVisible(fragment))

        val outState = Bundle()
        fragment.onSaveInstanceState(outState)
        assertFalse(outState.containsKey("statusBarWasVisible"))
    }

    @Test
    fun `onSaveInstanceState persists sampled false and true values under STATE_STATUS_BAR`() {
        val hiddenFragment = DrawerSettingsFragment()
        writeStatusBarWasVisible(hiddenFragment, false)
        val hiddenBundle = Bundle()
        hiddenFragment.onSaveInstanceState(hiddenBundle)
        assertThat(hiddenBundle.containsKey("statusBarWasVisible"), equalTo(true))
        assertThat(hiddenBundle.getBoolean("statusBarWasVisible"), equalTo(false))

        val visibleFragment = DrawerSettingsFragment()
        writeStatusBarWasVisible(visibleFragment, true)
        val visibleBundle = Bundle()
        visibleFragment.onSaveInstanceState(visibleBundle)
        assertThat(visibleBundle.containsKey("statusBarWasVisible"), equalTo(true))
        assertThat(visibleBundle.getBoolean("statusBarWasVisible"), equalTo(true))
    }
}
