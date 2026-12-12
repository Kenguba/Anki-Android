// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.res.Configuration
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.DrawerMode
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale
import kotlin.test.assertNull
import com.ichi2.anki.common.android.R as CommonR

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

    @Test
    fun `CF-PAGE-01 locked constants and green dot single ASCII space prefix`() {
        assertThat(DrawerSettingsFragment.AUTOSAVE_PREFIX, equalTo("● "))
        assertThat(DrawerSettingsFragment.AUTOSAVE_PREFIX.length, equalTo(2))
        assertThat(DrawerSettingsFragment.AUTOSAVE_PREFIX[0].code, equalTo(0x25CF))
        assertThat(DrawerSettingsFragment.AUTOSAVE_PREFIX[1].code, equalTo(0x20))
        assertThat(DrawerSettingsFragment.ACCENT_BLUE, equalTo(0xFF006BFF.toInt()))
        assertThat(DrawerSettingsFragment.CTA_GRADIENT_START, equalTo(0xFF408FFF.toInt()))
        assertThat(DrawerSettingsFragment.CTA_HEIGHT_DP, equalTo(52))
        assertThat(DrawerSettingsFragment.CTA_RADIUS_DP, equalTo(20))
        assertThat(DrawerSettingsFragment.CARD_RADIUS_DP, equalTo(22))
        assertThat(DrawerSettingsFragment.LONG_PRESS_MS, equalTo(700L))
    }

    @Test
    fun `CF-PAGE-01 drawer modes defaults English captions and clamping`() {
        assertThat(DrawerMode.defaultRatio(DrawerMode.FULL_PAGE), equalTo(100))
        assertThat(DrawerMode.defaultRatio(DrawerMode.OVERLAY), equalTo(90))
        assertThat(DrawerMode.defaultRatio(DrawerMode.PUSH), equalTo(90))
        assertThat(DrawerSettingsFragment.englishName(DrawerMode.FULL_PAGE), equalTo("Full Page"))
        assertThat(DrawerSettingsFragment.englishName(DrawerMode.OVERLAY), equalTo("Overlay"))
        assertThat(DrawerSettingsFragment.englishName(DrawerMode.PUSH), equalTo("Push"))

        Prefs.setDrawerRatio(DrawerMode.OVERLAY, -15)
        assertThat(Prefs.drawerRatio(DrawerMode.OVERLAY), equalTo(0))
        Prefs.setDrawerRatio(DrawerMode.OVERLAY, 150)
        assertThat(Prefs.drawerRatio(DrawerMode.OVERLAY), equalTo(100))
    }

    @Test
    fun `CF-PAGE-01 locked zh-rCN strings match specification`() {
        val zhConfig = Configuration(targetContext.resources.configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
        val zhRes = targetContext.createConfigurationContext(zhConfig).resources
        assertThat(zhRes.getString(CommonR.string.drawer_page_title), equalTo("侧边栏模式"))
        assertThat(zhRes.getString(CommonR.string.drawer_live_preview_title), equalTo("动态交互预览"))
        assertThat(zhRes.getString(CommonR.string.drawer_mode_full_page_title), equalTo("整页展开"))
        assertThat(zhRes.getString(CommonR.string.drawer_mode_overlay_title), equalTo("覆盖展开"))
        assertThat(zhRes.getString(CommonR.string.drawer_mode_push_title), equalTo("推动展开"))
        assertThat(zhRes.getString(CommonR.string.drawer_mode_push_summary), equalTo("菜单推动主页右移，右侧在前且无遮罩"))
        assertThat(zhRes.getString(CommonR.string.drawer_experience_title), equalTo("立即体验当前方式"))
        assertThat(zhRes.getString(CommonR.string.drawer_autosave_note), equalTo("展开方式与侧栏宽度自动保存 · 重启后仍然有效"))
    }
}
