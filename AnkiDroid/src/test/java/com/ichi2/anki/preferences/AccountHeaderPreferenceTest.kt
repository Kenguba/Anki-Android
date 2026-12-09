// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.preference.PreferenceViewHolder
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.Prefs
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class AccountHeaderPreferenceTest : RobolectricTest() {
    @Test
    fun loggedOutBindAppliesCardBackgroundToItemViewWithoutCrash() {
        Prefs.username = null

        val pref = AccountHeaderPreference(targetContext)
        val itemView = bindPreferenceView(pref)

        assertTrue(itemView.background is GradientDrawable)
        assertTrue(itemView.findViewById<TextView>(R.id.account_card_title).text.isNotEmpty())
        assertTrue(itemView.findViewById<TextView>(R.id.account_card_subtitle).text.isNotEmpty())
        assertTrue(itemView.findViewById<TextView>(R.id.account_card_badge).isVisible)
    }

    @Test
    fun loggedInBindShowsUsernameAndHidesLoginBadge() {
        Prefs.username = "alice@example.com"

        val pref = AccountHeaderPreference(targetContext)
        val itemView = bindPreferenceView(pref)

        assertTrue(itemView.background is GradientDrawable)
        assertEquals("alice@example.com", itemView.findViewById<TextView>(R.id.account_card_title).text.toString())
        assertFalse(itemView.findViewById<TextView>(R.id.account_card_badge).isVisible)
    }

    private fun bindPreferenceView(pref: AccountHeaderPreference): View {
        val itemView =
            LayoutInflater.from(targetContext).inflate(
                pref.layoutResource,
                FrameLayout(targetContext),
                false,
            )
        val ctor = PreferenceViewHolder::class.java.getDeclaredConstructor(View::class.java)
        ctor.isAccessible = true
        val holder = ctor.newInstance(itemView)
        pref.onBindViewHolder(holder)
        return itemView
    }
}
