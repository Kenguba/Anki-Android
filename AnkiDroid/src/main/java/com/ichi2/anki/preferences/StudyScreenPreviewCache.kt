// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.MutableContextWrapper
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.ichi2.anki.ViewerResourceHandler
import com.ichi2.anki.pages.PostRequestBridge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import java.lang.ref.WeakReference

/**
 * Leak-safe cache for Study Screen preview [WebView] and sample card HTML inside Settings.
 *
 * - Uses [MutableContextWrapper] backed by `applicationContext` so an Activity is never leaked.
 * - Reuses the warm [WebView] and skips `loadDataWithBaseURL` when the rendered HTML is unchanged,
 *   eliminating white-screen reloads on re-entry and on non-HTML setting toggles.
 * - Automatically reclaims all cached resources on:
 *   1. Host Settings Activity exit (`onDestroy` when `!isChangingConfigurations`),
 *   2. Idle TTL ([IDLE_TTL_MS]) after detaching from [ReviewerOptionsFragment], or
 *   3. System memory pressure (`ComponentCallbacks2.onTrimMemory` / `onLowMemory`).
 */
@SuppressLint("StaticFieldLeak") // Backed by applicationContext + auto-reclaimed on Settings exit / idle TTL / onTrimMemory
internal object StudyScreenPreviewCache {
    internal const val IDLE_TTL_MS = 120_000L

    data class SamplePreviewData(
        val deckTitle: String,
        val questionHtml: String?,
        val answerHtml: String?,
        val counts: Triple<Int, Int, Int>,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContextRef: Context? = null
    private var contextWrapper: MutableContextWrapper? = null
    private var cachedWebView: WebView? = null
    private var lastLoadedHtml: String? = null
    private var lastColKey: String? = null
    private var memoryCallbackRegistered = false
    private var observedActivityRef: WeakReference<FragmentActivity>? = null

    @Volatile
    var cachedSampleData: SamplePreviewData? = null

    private val idleClearRunnable = Runnable { clear() }

    private val memoryCallbacks =
        object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
                    clear()
                }
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() {
                clear()
            }
        }

    fun bindHostActivity(activity: FragmentActivity) {
        ensureMemoryCallback(activity.applicationContext)
        if (observedActivityRef?.get() === activity) return
        observedActivityRef = WeakReference(activity)
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (!activity.isChangingConfigurations) {
                        clear()
                    }
                    if (observedActivityRef?.get() === activity) {
                        observedActivityRef = null
                    }
                }
            },
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun acquireWebView(
        hostContext: Context,
        backgroundColor: Int,
    ): WebView {
        mainHandler.removeCallbacks(idleClearRunnable)
        val appCtx = hostContext.applicationContext
        ensureMemoryCallback(appCtx)

        val wv =
            cachedWebView?.also { existing ->
                (existing.parent as? ViewGroup)?.removeView(existing)
                contextWrapper?.baseContext = hostContext
                existing.onResume()
            } ?: run {
                val wrapper = MutableContextWrapper(appCtx).also { it.baseContext = hostContext }
                contextWrapper = wrapper
                val resourceHandler = ViewerResourceHandler(appCtx)
                WebView(wrapper).apply {
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = true
                    settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    webViewClient =
                        object : WebViewClient() {
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest,
                            ): WebResourceResponse? = resourceHandler.shouldInterceptRequest(request)
                        }
                }.also { cachedWebView = it }
            }
        wv.setBackgroundColor(backgroundColor)
        return wv
    }

    /** Loads [html] into [webView] only if it differs from the currently cached DOM. Returns `true` if reloaded. */
    fun loadHtmlIfChanged(
        webView: WebView,
        html: String,
    ): Boolean {
        if (webView === cachedWebView && lastLoadedHtml == html) return false
        webView.loadDataWithBaseURL(PostRequestBridge.BASE_URL, html, "text/html", "utf-8", null)
        if (webView === cachedWebView) {
            lastLoadedHtml = html
        }
        return true
    }

    /** Detaches the cached [WebView] from the UI, drops the Activity reference, and schedules idle reclamation. */
    fun releaseToCache() {
        cachedWebView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.onPause()
        }
        appContextRef?.let { contextWrapper?.baseContext = it }
        mainHandler.removeCallbacks(idleClearRunnable)
        mainHandler.postDelayed(idleClearRunnable, IDLE_TTL_MS)
    }

    fun syncColKey(key: String) {
        if (lastColKey != null && lastColKey != key) clear()
        lastColKey = key
    }

    fun setPaused(paused: Boolean) {
        cachedWebView?.let { if (paused) it.onPause() else it.onResume() }
    }

    fun hasWarmWebView(): Boolean = cachedWebView != null

    /** Immediately destroys and reclaims the cached [WebView] and sample data. */
    fun clear() {
        mainHandler.removeCallbacks(idleClearRunnable)
        cachedWebView?.let { wv ->
            (wv.parent as? ViewGroup)?.removeView(wv)
            runCatching {
                wv.stopLoading()
                wv.clearHistory()
                wv.removeAllViews()
                wv.destroy()
            }
        }
        cachedWebView = null
        contextWrapper = null
        lastLoadedHtml = null
        cachedSampleData = null
    }

    private fun ensureMemoryCallback(appCtx: Context) {
        if (memoryCallbackRegistered) return
        appContextRef = appCtx
        appCtx.registerComponentCallbacks(memoryCallbacks)
        memoryCallbackRegistered = true
    }
}
