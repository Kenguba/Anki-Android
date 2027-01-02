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
import android.content.MutableContextWrapper
import androidx.webkit.WebViewCompat
import com.ichi2.anki.cardviewer.TypeAnswerWebView.SlotState.*
import java.lang.ref.WeakReference
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLooper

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

    private val t get() = TypeAnswerWebView
    private val c get() = targetContext
    private val app get() = RuntimeEnvironment.getApplication() as AnkiDroidApp
    private val u = "https://appassets.androidplatform.net/c"
    private fun dead(w: TypeAnswerWebView, v: Boolean = true) = assertEquals(v, shadowOf(w).wasDestroyCalled())
    private fun ml() = WebViewCompat.WebMessageListener { _, _, _, _, _ -> }
    private fun acq() = t.acquire(c)
    private fun st(s: TypeAnswerWebView.SlotState) = assertEquals(s, t.slotState)
    private fun idle(ms: Long) = ShadowLooper.idleMainLooper(ms, TimeUnit.MILLISECONDS)
    private fun rel(w: TypeAnswerWebView, p: FrameLayout) { p.addView(w); assertTrue(t.release(w, p)) }
    private fun key(id: Int = 1) = "r|$id\n${t.envKey(c)}"
    private fun park(p: FrameLayout) = acq().also { it.retainedKey = key(); rel(it, p) }

    @Test
    fun `TypeAnswerWebView 6 states scroll invalidation preview`() {
        val p = FrameLayout(c)
        val w = acq(); st(ACTIVE); rel(w, p); st(PREWARMED)
        val a = acq(); assertSame(w, a); a.loadUrl(u); a.scrollTo(12, 345)
        a.retainedKey = key(); rel(a, p); st(RETAINED); assertEquals(u, shadowOf(a).lastLoadedUrl)
        val r = acq(); assertSame(a, r); st(RESTORED); r.scrollTo(0, 0); r.restoreScroll(); assertEquals(12 to 345, r.scrollX to r.scrollY)
        rel(r, p); val sp = c.sharedPrefs(); sp.edit().putString("injectionParams", "1").apply()
        val z = acq(); assertNotSame(r, z); st(INVALIDATED); dead(r)
        sp.edit().remove("injectionParams").apply(); rel(z, p); t.onCollectionChanged(); st(INVALIDATED); dead(z)
        t.bypassNext = true; val pv = acq(); assertTrue(pv.noPool); p.addView(pv); assertFalse(t.release(pv, p))
    }

    @Test
    fun `TypeAnswerWebView lowmem timeout leak bridge`() {
        val p = FrameLayout(c)
        val kept = park(p); app.onTrimMemory(20); st(RETAINED); dead(kept, false)
        idle(t.idleTimeoutMs); st(TIMEOUT); dead(kept)
        for (l in intArrayOf(10, 15, 40)) { val x = park(p); app.onTrimMemory(l); st(LOW_MEMORY); dead(x) }
        val wl = park(p); app.onLowMemory(); st(LOW_MEMORY); dead(wl)
        val w = Robolectric.buildActivity(Activity::class.java).setup().use { ac ->
            val ref = WeakReference(ac.get())
            t.acquire(ref.get()!!).also { assertSame(ref.get(), (it.context as MutableContextWrapper).baseContext); it.bridgeDelegate = ml(); rel(it, p) }
        }
        assertSame(c.applicationContext, (w.context as MutableContextWrapper).baseContext); assertNull(w.bridgeDelegate)
        val r = acq(); assertSame(w, r); ml().let { r.bridgeDelegate = it; assertSame(it, r.bridgeDelegate) }
        r.destroy(); assertNull(r.bridgeDelegate)
    }

    @Test
    fun `TypeAnswerWebView three slots hot-plug`() {
        val p = FrameLayout(c); val (dMs, dTr, dKy) = Triple(t.idleTimeoutMs, t.trimPolicy, t.keyPolicy); val n = t.invalidators.size
        try {
            val w = park(p); t.idleTimeoutMs = 5_000L; t.trimPolicy = { it >= 80 }; t.keyPolicy = { _, _ -> true }
            app.onTrimMemory(40); st(RETAINED); dead(w, false)
            val r = acq(); assertSame(w, r); st(RESTORED)
            rel(r, p); idle(5_000L); st(TIMEOUT); dead(r)
            t.keyPolicy = dKy; val w2 = park(p); t.invalidators.add { _, _, _, _ -> true }; assertEquals(n + 1, t.invalidators.size)
            val w3 = acq(); assertNotSame(w2, w3); dead(w2); st(INVALIDATED); t.invalidators.removeAt(n)
            w3.loadUrl(u); w3.scrollTo(7, 89); w3.bridgeDelegate = ml(); w3.retainedKey = key(2)
            rel(w3, p); assertNull(w3.bridgeDelegate); val r3 = acq(); assertSame(w3, r3)
            ml().let { r3.bridgeDelegate = it; assertSame(it, r3.bridgeDelegate) }; assertEquals(u, shadowOf(r3).lastLoadedUrl)
            r3.scrollTo(0, 0); r3.restoreScroll(); assertEquals(7 to 89, r3.scrollX to r3.scrollY)
        } finally { t.idleTimeoutMs = dMs; t.trimPolicy = dTr; t.keyPolicy = dKy; while (t.invalidators.size > n) t.invalidators.removeAt(n) }
    }
}
