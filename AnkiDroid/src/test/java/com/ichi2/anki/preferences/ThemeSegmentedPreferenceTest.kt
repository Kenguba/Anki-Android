// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.preference.PreferenceViewHolder
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.ichi2.anki.common.android.R as CommonR

@RunWith(AndroidJUnit4::class)
class ThemeSegmentedPreferenceTest : RobolectricTest() {
    private val themedContext
        get() = ContextThemeWrapper(targetContext, CommonR.style.Theme_AnkiDroid)

    @Test
    fun dayModeHighlightsDaySegmentAndShowsDayVariants() {
        Prefs.appTheme = AppTheme.DAY
        Prefs.dayTheme = DayTheme.PLAIN

        val pref = ThemeSegmentedPreference(themedContext)
        var pickedAppTheme: AppTheme? = null
        var pickedDayTheme: DayTheme? = null
        pref.onAppThemeSelected = { pickedAppTheme = it }
        pref.onDayThemeSelected = { pickedDayTheme = it }

        val view = bindPreferenceView(pref)
        assertTrue(view.findViewById<View>(R.id.segment_day).isSelected)
        assertFalse(view.findViewById<View>(R.id.segment_night).isSelected)
        assertTrue(view.findViewById<TextView>(R.id.variant_pill_1).isSelected)

        view.findViewById<View>(R.id.segment_night).performClick()
        assertEquals(AppTheme.NIGHT, pickedAppTheme)

        view.findViewById<View>(R.id.variant_pill_2).performClick()
        assertEquals(DayTheme.EINK, pickedDayTheme)
    }

    @Test
    fun nightModeHighlightsNightSegmentAndShowsNightVariants() {
        Prefs.appTheme = AppTheme.NIGHT
        Prefs.nightTheme = NightTheme.DARK

        val pref = ThemeSegmentedPreference(themedContext)
        var pickedNightTheme: NightTheme? = null
        pref.onNightThemeSelected = { pickedNightTheme = it }

        val view = bindPreferenceView(pref)
        assertTrue(view.findViewById<View>(R.id.segment_night).isSelected)
        assertTrue(view.findViewById<TextView>(R.id.variant_pill_1).isSelected)

        view.findViewById<View>(R.id.variant_pill_0).performClick()
        assertEquals(NightTheme.BLACK, pickedNightTheme)
    }

    private fun bindPreferenceView(pref: ThemeSegmentedPreference): View {
        val ctx = themedContext
        val itemView =
            LayoutInflater.from(ctx).inflate(
                pref.layoutResource,
                FrameLayout(ctx),
                false,
            )
        val ctor = PreferenceViewHolder::class.java.getDeclaredConstructor(View::class.java)
        ctor.isAccessible = true
        val holder = ctor.newInstance(itemView)
        pref.onBindViewHolder(holder)
        return itemView
    }
}
