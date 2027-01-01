// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.cardviewer

import android.annotation.SuppressLint
import android.content.Context
import android.content.MutableContextWrapper
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.getSystemService
import androidx.webkit.ScriptHandler
import androidx.webkit.WebViewCompat
import com.ichi2.anki.AnkiDroidApp
import com.ichi2.anki.common.utils.android.isRobolectric
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.AppTheme
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.ui.applyNoSuggest

/** Applies `nosuggest` to the focused HTML answer field's keyboard connection. */
open class TypeAnswerWebView(
    context: Context,
) : WebView(context) {
    // All keyboard state is owned by the UI thread.
    private var noSuggest = false

    private var destroyed = false
    internal var bridgeName: String? = null
    internal var docScript: ScriptHandler? = null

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

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs).applyNoSuggest(outAttrs, noSuggest)

    override fun destroy() {
        destroyed = true
        super.destroy()
    }

    companion object {
        private var pooled: TypeAnswerWebView? = null
        private var pk = 0
        private fun night(c: Context) = when (Prefs.appTheme) { AppTheme.DAY -> 0; AppTheme.NIGHT -> 1; else -> c.resources.configuration.uiMode and 48 }
        private fun key(c: Context) = night(c) * 31 + AnkiDroidApp.instance.profileManager?.activeProfileContext?.profileId?.value.hashCode() * 17 + Prefs.cardDebugConsoleMode.hashCode()
        fun warmup(c: Context) { if (!isRobolectric && pooled == null) { pooled = TypeAnswerWebView(MutableContextWrapper(c.applicationContext)); pk = key(c) } }
        fun acquire(c: Context): TypeAnswerWebView {
            val k = key(c); val w = pooled; pooled = null
            if (w != null && !w.destroyed && pk == k) return w.also { (it.context as? MutableContextWrapper)?.baseContext = c }
            w?.let(SafeWebViewLayout::destroyWebView); return TypeAnswerWebView(MutableContextWrapper(c))
        }
        @SuppressLint("RequiresFeature")
        fun release(w: TypeAnswerWebView, p: ViewGroup): Boolean {
            if (w.destroyed || pooled != null) return false
            p.removeView(w); (w.context as? MutableContextWrapper)?.let { it.baseContext = it.baseContext.applicationContext }
            w.apply { setLayerType(View.LAYER_TYPE_NONE, null); webViewClient = WebViewClient(); bridgeName?.let { WebViewCompat.removeWebMessageListener(this, it); bridgeName = null }; docScript?.remove(); docScript = null; noSuggest = false; stopLoading(); webChromeClient = null; setOnScrollChangeListener(null); scrollTo(0, 0); loadUrl("about:blank"); clearHistory() }
            pooled = w; pk = key(w.context); return true
        }
        fun clearPool() { pooled?.let(SafeWebViewLayout::destroyWebView); pooled = null }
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
