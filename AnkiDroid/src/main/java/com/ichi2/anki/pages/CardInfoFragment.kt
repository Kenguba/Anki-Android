// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import android.webkit.WebView
import androidx.annotation.VisibleForTesting
import androidx.core.net.toUri
import com.google.android.material.appbar.MaterialToolbar
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.R
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.utils.ext.cardStatsNoCardClean
import com.ichi2.themes.Themes
import org.json.JSONArray
import org.json.JSONObject

class CardInfoFragment : PageFragment() {
    override val pagePath by lazy { "card-info/${requireArguments().getLong(ARG_CARD_ID)}" }

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): PageWebViewClient =
        requireContext().let { CardInfoWebViewClient(Themes.isNightTheme, StatisticsWebViewClient.buildThemeCssVariables(it), CardInfoWebViewClient.buildConfigJson(it)) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (requireArguments().getLong(ARG_CARD_ID) <= 0L) {
            webViewLayout = view.findViewById(R.id.webview_layout)
            showThemedToast(requireContext(), CollectionManager.TR.cardStatsNoCardClean(), true)
            requireActivity().finish()
            return
        }
        super.onViewCreated(view, savedInstanceState)
        requireArguments().getString(ARG_TITLE)?.let { view.findViewById<MaterialToolbar>(R.id.toolbar)?.setTitle(it) }
    }

    companion object {
        const val ARG_CARD_ID = "cardId"
        const val ARG_TITLE = "title"
    }
}

internal class CardInfoWebViewClient(
    night: Boolean,
    vars: String = "",
    private val cfg: String = "{}",
) : StatisticsWebViewClient(night, vars, injectUiEnhance = true) {
    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
        super.onPageStarted(view, url, favicon)
        if (view == null || url == null || !isInternalUrl(url.toUri())) return
        fun rd(p: String) = runCatching { view.context.assets.open(p).bufferedReader().use { it.readText() } }.getOrNull()
        rd(CARD_INFO_CSS_ASSET)?.let {
            val id = CARD_INFO_STYLE_ID
            view.evaluateAfterDOMContentLoaded("""(document.getElementById("$id")||(document.head||document.documentElement).appendChild(Object.assign(document.createElement("style"),{id:"$id"}))).textContent=${JSONObject.quote(it)};""")
        }
        rd(CARD_INFO_JS_ASSET)?.let { view.evaluateAfterDOMContentLoaded("window.__CI_CFG__=$cfg;\n$it") }
    }

    companion object {
        const val CARD_INFO_CSS_ASSET = "styles/card_info_theme.css"
        const val CARD_INFO_JS_ASSET = "scripts/card_info_enhance.js"
        const val CARD_INFO_STYLE_ID = "ankidroid-card-info-theme"

        @VisibleForTesting
        internal fun buildConfigJson(c: Context): String {
            val g = JSONArray(intArrayOf(R.string.ci_g_sc, R.string.ci_g_tm, R.string.ci_g_ow, R.string.ci_g_rv).map(c::getString))
            val m = JSONObject()
            runCatching {
                with(CollectionManager.TR) {
                    fun p(k: String, vararg v: String) = v.forEach { if (it.isNotEmpty()) m.put(it, k) }
                    arrayOf(statisticsDueDate() to "0a", cardStatsNewCardPosition() to "0b", cardStatsInterval() to "0c", cardStatsFsrsDifficulty() to "0d", cardStatsEase() to "0d", cardStatsReviewCount() to "0e", cardStatsLapseCount() to "0f", cardStatsFsrsStability() to "0g", cardStatsFsrsRetrievability() to "0h").forEach { (k, v) -> if (k.isNotEmpty()) m.put(k, v) }
                    p("1", cardStatsAdded(), cardStatsFirstReview(), cardStatsLatestReview(), cardStatsAverageTime(), cardStatsTotalTime())
                    p("2", cardStatsDeckName(), cardStatsNoteType(), cardStatsCardTemplate(), cardStatsPreset(), cardStatsCustomData())
                    p("2m", cardStatsCardId(), cardStatsNoteId())
                }
            }
            return JSONObject().put("g", g).put("m", m).toString()
        }
    }
}
