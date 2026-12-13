// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.commitNow
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.common.utils.dp
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class SettingsFragmentScrollbarAndPaddingTest : RobolectricTest() {
    @Test
    fun headerAndAppearanceHideScrollbarsAndApplyIdempotentBottomSafePadding() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val expectedBase = SettingsFragment.BOTTOM_SAFE_PADDING_DP.dp.toPx(activity)
                val navBarBottom = 24.dp.toPx(activity)
                val imeBottom = 200.dp.toPx(activity)

                listOf(HeaderFragment(), AppearanceSettingsFragment()).forEach { fragment ->
                    activity.supportFragmentManager.commitNow {
                        replace(R.id.settings_container, fragment)
                    }
                    val listView = fragment.listView
                    assertFalse(listView.isVerticalScrollBarEnabled)
                    assertFalse(listView.isHorizontalScrollBarEnabled)
                    assertFalse(listView.clipToPadding)
                    assertTrue(listView.layoutManager?.canScrollVertically() == true)
                    assertEquals(expectedBase, listView.paddingBottom)
                    assertEquals(1, (0 until listView.itemDecorationCount).count { listView.getItemDecorationAt(it) is SettingsGroupedCardDecoration })

                    val navInsets =
                        WindowInsetsCompat
                            .Builder()
                            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 0, 0, navBarBottom))
                            .build()
                    ViewCompat.dispatchApplyWindowInsets(fragment.requireView(), navInsets)
                    assertEquals(expectedBase + navBarBottom, listView.paddingBottom)

                    val imeInsets =
                        WindowInsetsCompat
                            .Builder()
                            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.of(0, 0, 0, navBarBottom))
                            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, imeBottom))
                            .build()
                    ViewCompat.dispatchApplyWindowInsets(fragment.requireView(), imeInsets)
                    assertEquals(expectedBase + imeBottom, listView.paddingBottom)

                    val zeroInsets =
                        WindowInsetsCompat
                            .Builder()
                            .setInsets(WindowInsetsCompat.Type.systemBars(), Insets.NONE)
                            .build()
                    ViewCompat.dispatchApplyWindowInsets(fragment.requireView(), zeroInsets)
                    assertEquals(expectedBase, listView.paddingBottom)
                }
                SettingsGroupedCardDecoration(activity).let { assertEquals(56.dp.toPx(activity) to 16.dp.toPx(activity), it.dividerInset(true) to it.dividerInset(false)) }
            }
        }
    }
}
