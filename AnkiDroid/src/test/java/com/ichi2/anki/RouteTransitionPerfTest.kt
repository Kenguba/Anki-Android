// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.app.Activity
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter
import com.ichi2.anki.preferences.EXTRA_LOCALE
import com.ichi2.anki.preferences.PreferencesActivity
import com.ichi2.testutils.mockWebResourceRequest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class RouteTransitionPerfTest : RobolectricTest() {
    @Test
    fun `preferences finish reflects dirty state`() {
        val intent = PreferencesActivity.getIntent(targetContext)
        ActivityScenario.launch<PreferencesActivity>(intent).use { sc ->
            sc.onActivity { a -> a.finish(); assertThat(shadowOf(a).resultCode, equalTo(Activity.RESULT_CANCELED)) }
        }
        ActivityScenario.launch<PreferencesActivity>(intent).use { sc ->
            sc.onActivity { a ->
                a.sharedPrefs().edit().putString(a.getString(R.string.pref_language_key), "ja").commit()
                a.finish()
                assertThat(shadowOf(a).resultCode, equalTo(Activity.RESULT_OK))
                assertThat(shadowOf(a).resultIntent.getBooleanExtra(EXTRA_LOCALE, false), equalTo(true))
            }
        }
    }

    @Test
    fun `bookshelf cache and lazy resource handler work`() {
        assertThat(BookshelfAdapter.detectDeckLanguage("JLPT N2"), equalTo("ja"))
        assertThat(BookshelfAdapter.detectDeckLanguage("JLPT N2"), equalTo("ja"))
        assertThat(BookshelfAdapter.detectDeckLanguage("[fr] Vocab"), equalTo("fr"))
        assertThat(ViewerResourceHandler(targetContext).shouldInterceptRequest(mockWebResourceRequest("https://appassets.androidplatform.net/favicon.ico")), notNullValue())
    }
}
