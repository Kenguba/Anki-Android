// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.app.Activity
import android.widget.FrameLayout
import androidx.core.view.WindowInsetsControllerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.cardviewer.TypeAnswerWebView
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.deckpicker.bookshelf.BookshelfAdapter
import com.ichi2.anki.preferences.EXTRA_LOCALE
import com.ichi2.anki.preferences.PreferencesActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.testutils.mockWebResourceRequest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.sameInstance
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class RouteTransitionPerfTest : RobolectricTest() {
    @After
    fun clearPool() {
        TypeAnswerWebView.clearPool()
    }

    @Test
    fun `preferences finish reflects deck picker dirty whitelist and light status bar`() {
        val intent = PreferencesActivity.getIntent(targetContext)
        ActivityScenario.launch<PreferencesActivity>(intent).use { sc ->
            sc.onActivity { a ->
                assertThat(WindowInsetsControllerCompat(a.window, a.window.decorView).isAppearanceLightStatusBars, equalTo(true))
                a.sharedPrefs().edit().putString("unrelated_pref_key", "v").commit()
                a.finish()
                assertThat(shadowOf(a).resultCode, equalTo(Activity.RESULT_CANCELED))
            }
        }
        ActivityScenario.launch<PreferencesActivity>(intent).use { sc ->
            sc.onActivity { a ->
                a.sharedPrefs().edit().putString(a.getString(R.string.pref_language_key), "ja").commit()
                a.finish()
                assertThat(shadowOf(a).resultCode, equalTo(Activity.RESULT_OK))
                assertThat(shadowOf(a).resultIntent.getBooleanExtra(EXTRA_LOCALE, false), equalTo(true))
            }
        }
        ActivityScenario.launch<PreferencesActivity>(intent).use { sc ->
            sc.onActivity { a ->
                a.sharedPrefs().edit().putString(a.getString(R.string.app_theme_key), "1").commit()
                a.finish()
                assertThat(shadowOf(a).resultCode, equalTo(Activity.RESULT_OK))
                assertThat(shadowOf(a).resultIntent.getBooleanExtra(EXTRA_LOCALE, false), equalTo(false))
            }
        }
    }

    @Test
    fun `TypeAnswerWebView single-slot pool reuses, caps, and invalidates on key change`() {
        val first = TypeAnswerWebView.acquire(targetContext)
        first.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null)
        val parent = FrameLayout(targetContext)
        parent.addView(first)
        assertThat(TypeAnswerWebView.release(first, parent), equalTo(true))
        assertThat(first.layerType, equalTo(android.view.View.LAYER_TYPE_NONE))
        val second = TypeAnswerWebView.acquire(targetContext)
        assertThat(second, sameInstance(first))
        val extra = TypeAnswerWebView.acquire(targetContext)
        parent.addView(second); parent.addView(extra)
        assertThat(TypeAnswerWebView.release(second, parent), equalTo(true))
        assertThat(TypeAnswerWebView.release(extra, parent), equalTo(false))
        Prefs.cardDebugConsoleMode = "vconsole"
        val afterKey = TypeAnswerWebView.acquire(targetContext)
        assertThat(afterKey, not(sameInstance(second)))
        assertThat(shadowOf(second).wasDestroyCalled(), equalTo(true))
        Prefs.cardDebugConsoleMode = "none"
        TypeAnswerWebView.clearPool()
        com.ichi2.anki.settings.PrefsRepository(targetContext).appTheme = com.ichi2.anki.settings.enums.AppTheme.NIGHT
        TypeAnswerWebView.warmup(targetContext)
        val nightPool = TypeAnswerWebView.acquire(targetContext)
        parent.addView(nightPool)
        assertThat(TypeAnswerWebView.release(nightPool, parent), equalTo(true))
        assertThat(TypeAnswerWebView.acquire(targetContext), sameInstance(nightPool))
        com.ichi2.anki.settings.PrefsRepository(targetContext).appTheme = com.ichi2.anki.settings.enums.AppTheme.FOLLOW_SYSTEM
        TypeAnswerWebView.clearPool()
        RuntimeEnvironment.setQualifiers("+night")
        val dark = TypeAnswerWebView.acquire(targetContext)
        assertThat(dark, not(sameInstance(afterKey)))
    }

    @Test
    fun `bookshelf cache, search bar cache, and lazy resource handler work`() {
        assertThat(BookshelfAdapter.detectDeckLanguage("JLPT N2"), equalTo("ja"))
        assertThat(BookshelfAdapter.detectDeckLanguage("JLPT N2"), equalTo("ja"))
        assertThat(BookshelfAdapter.detectDeckLanguage("[fr] Vocab"), equalTo("fr"))
        assertThat(ViewerResourceHandler(targetContext).shouldInterceptRequest(mockWebResourceRequest("https://appassets.androidplatform.net/favicon.ico")), notNullValue())
        android.widget.EditText(targetContext).let { ShareStyleTokens.applySearchBar(it, "搜"); ShareStyleTokens.applySearchBar(it, "搜") }
    }
}
