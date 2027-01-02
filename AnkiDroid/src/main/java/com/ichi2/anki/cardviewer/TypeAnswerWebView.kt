// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.cardviewer

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.widget.ThemeUtils
import androidx.core.content.getSystemService
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import com.ichi2.anki.AnkiDroidApp
import com.ichi2.anki.LanguageUtils
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.android.isRobolectric
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.themes.Themes
import com.ichi2.ui.applyNoSuggest

/** Applies `nosuggest` to the focused HTML answer field's keyboard connection. */
@SuppressLint("RequiresFeature")
open class TypeAnswerWebView(
    context: Context,
) : WebView(context) {
    // All keyboard state is owned by the UI thread.
    private var noSuggest = false

    internal var destroyed = false
    internal var noPool = false
    private var bn: String? = null
    private var ds: ScriptHandler? = null
    internal var bridgeDelegate: WebViewCompat.WebMessageListener? = null
    internal var retainedKey: String? = null
    internal var sx = 0
    internal var sy = 0

    init {
        addJavascriptInterface(Keyboard(), "AnkiDroidKeyboard")
    }

    private inner class Keyboard {
        @JavascriptInterface
        fun setNoSuggest(enabled: Boolean) {
            // JavaScript interfaces run on WebView's bridge thread.
            post {
                if (destroyed || noSuggest == enabled) return@post
                noSuggest = enabled
                // Chromium may reuse an input connection between HTML text fields.
                if (isAttachedToWindow) {
                    context.getSystemService<InputMethodManager>()?.restartInput(this@TypeAnswerWebView)
                }
            }
        }
    }

    internal fun bindBridge(n: String, o: Set<String>, l: WebViewCompat.WebMessageListener) {
        bridgeDelegate = l; if (bn == n) return
        bn?.let { WebViewCompat.removeWebMessageListener(this, it) }; bn = n
        WebViewCompat.addWebMessageListener(this, n, o) { v, m, r, f, p -> bridgeDelegate?.onPostMessage(v, m, r, f, p) }
    }

    internal fun bindDocScript(s: String, o: Set<String>) { if (ds == null) ds = WebViewCompat.addDocumentStartJavaScript(this, s, o) }

    internal fun restoreScroll() { scrollTo(sx, sy); post { scrollTo(sx, sy) } }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs).applyNoSuggest(outAttrs, noSuggest)

    override fun destroy() {
        destroyed = true; bridgeDelegate = null; retainedKey = null; ds?.remove(); ds = null
        bn?.let { WebViewCompat.removeWebMessageListener(this, it) }; bn = null
        super.destroy()
    }

    enum class SlotState { EMPTY, PREWARMED, ACTIVE, RETAINED, RESTORED, INVALIDATED, TIMEOUT, LOW_MEMORY }

    companion object {
        internal var idleTimeoutMs = 300_000L
        internal var trimPolicy: (Int) -> Boolean = { it in 10..15 || it >= 40 }
        internal var keyPolicy: (String?, String) -> Boolean = { a, b -> a == b }
        internal val invalidators = mutableListOf<(Context, TypeAnswerWebView, String?, String) -> Boolean>({ _, _, pe, e -> !keyPolicy(pe, e) })
        @Volatile private var epoch = 0L
        private val h by lazy { Handler(Looper.getMainLooper()) }
        private val expire = Runnable { evict(SlotState.TIMEOUT) }
        private var pooled: TypeAnswerWebView? = null
        private var pEnv: String? = null
        internal var bypassNext = false
        var slotState = SlotState.EMPTY
            internal set

        private fun arm() { h.removeCallbacks(expire); h.postDelayed(expire, idleTimeoutMs) }
        private fun evict(s: SlotState) { h.removeCallbacks(expire); pooled?.let(SafeWebViewLayout::destroyWebView); pooled = null; pEnv = null; slotState = s }
        fun envKey(c: Context): String {
            val g = c.resources.configuration; val a = AnkiDroidApp.instance; val p = Prefs
            val bg = runCatching { ThemeUtils.getThemeAttrColor(c, android.R.attr.colorBackground) }.getOrDefault(0)
            val ip = runCatching { c.sharedPrefs().getString("injectionParams", null) }.getOrNull()
            return "${p.appTheme}|${Themes.isNightTheme}|${g.uiMode and 48}|$bg|${a.profileManager?.activeProfileContext?.profileId?.value}|${g.fontScale}|${p.imageZoom}|$ip|${p.centerVertically}|${LanguageUtils.appLanguageIsRTL()}|${p.cardDebugConsoleMode}|${p.useSoftwareRendering}|${p.isHtmlTypeAnswerEnabled}|${g.orientation}|${g.screenWidthDp}|$epoch"
        }
        fun onCollectionChanged() { epoch++; evict(SlotState.INVALIDATED) }
        fun onLowMemory() = evict(SlotState.LOW_MEMORY)
        fun warmup(c: Context) { if (!isRobolectric && pooled == null) { pooled = TypeAnswerWebView(MutableContextWrapper(c.applicationContext)); pEnv = envKey(c); slotState = SlotState.PREWARMED; arm() } }
        fun acquire(c: Context): TypeAnswerWebView {
            if (bypassNext) { bypassNext = false; return TypeAnswerWebView(MutableContextWrapper(c)).apply { noPool = true } }
            h.removeCallbacks(expire)
            val e = envKey(c); val w = pooled; val pe = pEnv; pooled = null; pEnv = null
            if (w != null && !w.destroyed && invalidators.none { it(c, w, pe, e) }) { (w.context as? MutableContextWrapper)?.baseContext = c; slotState = if (w.retainedKey != null) SlotState.RESTORED else SlotState.ACTIVE; return w }
            w?.let(SafeWebViewLayout::destroyWebView); slotState = if (w != null) SlotState.INVALIDATED else SlotState.ACTIVE; return TypeAnswerWebView(MutableContextWrapper(c))
        }
        fun release(w: TypeAnswerWebView, p: ViewGroup): Boolean {
            if (w.destroyed || w.noPool || pooled != null) return false
            p.removeView(w); (w.context as? MutableContextWrapper)?.let { it.baseContext = it.baseContext.applicationContext }
            w.apply {
                setLayerType(View.LAYER_TYPE_NONE, null); webViewClient = WebViewClient(); bridgeDelegate = null; noSuggest = false; webChromeClient = null; setOnScrollChangeListener(null)
                val rk = retainedKey
                if (rk != null) { sx = scrollX; sy = scrollY; evaluateJavascript("document.querySelectorAll('audio,video').forEach(e=>e.pause())", null); pEnv = rk.substringAfter('\n'); slotState = SlotState.RETAINED }
                else { sx = 0; sy = 0; stopLoading(); scrollTo(0, 0); pEnv = envKey(context); slotState = SlotState.PREWARMED }
            }
            pooled = w; arm(); return true
        }
        fun clearPool(s: SlotState = SlotState.INVALIDATED) = evict(s)
    }
}

/** Uses the same keyboard support when the new reviewer recreates its WebView after a crash. */
class TypeAnswerWebViewLayout(
    context: Context,
    attrs: AttributeSet?,
) : SafeWebViewLayout(context, attrs) {
    override fun createWebView(): WebView = TypeAnswerWebView.acquire(context)
    override fun recycleWebView(webView: WebView) = (webView as? TypeAnswerWebView)?.let { TypeAnswerWebView.release(it, this) } ?: false
}
