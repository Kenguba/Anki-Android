// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.pages

import android.content.Context
import android.graphics.Bitmap
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintJob
import android.print.PrintManager
import android.view.View
import android.webkit.WebView
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat.getSystemService
import androidx.core.net.toUri
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.time.TimeManager
import com.ichi2.anki.common.time.getTimestamp
import com.ichi2.anki.databinding.PageStatisticsBinding
import com.ichi2.anki.dialogs.registerDeckSelectedHandler
import com.ichi2.anki.dialogs.startDeckSelection
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.model.SelectableDeck
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.updateBottomNavOnScroll
import com.ichi2.anki.withProgress
import com.ichi2.themes.Themes
import com.ichi2.themes.applyRouteStatusBar
import dev.androidbroadcast.vbpd.viewBinding
import org.json.JSONObject
import timber.log.Timber

class Statistics : PageFragment(R.layout.page_statistics) {
    override val pagePath: String = "graphs"
    private val binding by viewBinding(PageStatisticsBinding::bind)

    /** The PrintJob launched by this Fragment */
    // After killing the app, printManager.printJobs can still list active jobs
    private var pendingPrintJob: PrintJob? = null
    private var currentDeckName: String? = null

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): PageWebViewClient =
        StatisticsWebViewClient(
            isNightTheme = Themes.isNightTheme,
            themeCssVariables = StatisticsWebViewClient.buildThemeCssVariables(requireContext()),
            injectUiEnhance = true,
        )

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        syncBar(view)

        // Hide the back arrow when requested (e.g. hosted in bottom nav)
        if (arguments?.getBoolean(ARG_HIDE_BACK_BUTTON) == true) {
            binding.toolbar.navigationIcon = null
        }

        binding.deckName.setOnClickListener {
            startDeckSelection(allowAll = false, allowFiltered = false, skipEmptyDefault = true)
        }

        binding.toolbar.apply {
            menu.findItem(R.id.action_export_stats).title = CollectionManager.TR.statisticsSavePdf()
            setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.action_export_stats) {
                    exportWebViewContentAsPDF()
                }
                true
            }
        }
        registerDeckSelectedHandler(action = ::onDeckSelected)
        savedInstanceState?.getString(STATE_DECK_NAME, null)?.let { currentDeckName = it }
        requireActivity().launchCatchingTask {
            withProgress {
                changeDeck(currentDeckName ?: withCol { decks.current().name })
            }
        }
    }

    override fun onResume() { super.onResume(); view?.let(::syncBar) }
    private fun syncBar(v: View) = activity?.applyRouteStatusBar(ShareStyleTokens.clBg(requireContext()), activity?.findViewById(R.id.root_layout) ?: v)

    override fun onWebViewCreated() {
        // Also called when the WebView is recreated after a renderer crash, so the listener is re-attached.
        webViewLayout.setOnScrollChangeListener { webView, _, scrollY, _, oldScrollY ->
            val dy = scrollY - oldScrollY
            // Hiding the bar makes the page taller, which pulls a scroll at the bottom back up.
            // That scroll comes from the resize, not the user: reacting to it would show the bar again.
            if (!webView.scrolledUpToBottom(dy)) updateBottomNavOnScroll(dy)
        }
    }

    /** Prepares and initiates a printing task for the content(stats) displayed in the WebView.
     * It uses the Android PrintManager service to create a print job, based on the content of the WebView.
     * The resulting output is a PDF document. **/
    private fun exportWebViewContentAsPDF() {
        if (pendingPrintJob?.isActive == true) {
            Timber.w("Duplicate print attempted - skipping")
            showSnackbar(CommonString.already_in_progress)
            return
        }
        Timber.i("Saving Stats to PDF")
        val printManager = getSystemService(requireContext(), PrintManager::class.java) ?: return
        val currentDateTime = getTimestamp(TimeManager.time)
        val jobName = "${getString(R.string.app_name)}-stats-$currentDateTime"
        val printAdapter =
            webViewLayout.createPrintDocumentAdapter(jobName) ?: run {
                Timber.w("Skipping stats PDF export; WebView is destroyed")
                return
            }
        pendingPrintJob =
            printManager.print(
                jobName,
                printAdapter,
                PrintAttributes.Builder().build(),
            )
    }

    private fun onDeckSelected(deck: SelectableDeck?) {
        if (deck == null) return
        require(deck is SelectableDeck.Deck)
        changeDeck(deck.name)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        currentDeckName?.let { outState.putString(STATE_DECK_NAME, it) }
    }

    /**
     * Updates the ui with the new selected deck. Doesn't change the backend.
     *
     * This method includes a workaround to change the deck in the webview by finding the text box
     * and replacing the deck name with the selected deck name from the dialog and updating the
     * stats. See issue #3394 in Anki repository.
     **/
    private fun changeDeck(selectedDeckName: String) {
        currentDeckName = selectedDeckName
        if (view == null) return
        binding.deckName.text = selectedDeckName
        val query = JSONObject.quote("deck:\"${selectedDeckName.replace("\\", "\\\\").replace("\"", "\\\"")}\"")
        val javascriptCode =
            """
            var textBox = document.getElementById("statisticsSearchText");
            if (textBox) {
                textBox.value = $query;
                textBox.dispatchEvent(new Event("input", { bubbles: true }));
                textBox.dispatchEvent(new Event("change"));
            }
            """.trimIndent()
        webViewLayout.evaluateJavascript(javascriptCode, null)
    }

    companion object {
        const val ARG_HIDE_BACK_BUTTON = "hideBackButton"
        private const val STATE_DECK_NAME = "key_deck_name"
    }
}

private val PrintJob.isActive: Boolean
    get() = !isCompleted && !isFailed && !isCancelled

/**
 * Whether scrolling up by [dy] left this view at the bottom of its scrollable content.
 *
 * Scrolling up moves away from the bottom, so this only happens when the view grew and scrolled
 * itself back into range.
 */
@VisibleForTesting
internal fun View.scrolledUpToBottom(dy: Int) = dy < 0 && canScrollVertically(-1) && !canScrollVertically(1)

internal open class StatisticsWebViewClient(
    private val isNightTheme: Boolean,
    private val themeCssVariables: String = "",
    private val injectUiEnhance: Boolean = false,
) : PageWebViewClient() {
    override fun onPageStarted(
        view: WebView?,
        url: String?,
        favicon: Bitmap?,
    ) {
        super.onPageStarted(view, url, favicon)
        val webView = view ?: return
        if (url == null || !isInternalUrl(url.toUri())) return
        val baseCss = loadAsset(webView, STATS_THEME_CSS_ASSET) ?: return
        val css = if (themeCssVariables.isNotEmpty()) "$baseCss\n$themeCssVariables" else baseCss
        val script = buildInjectThemeCssScript(css, isNightTheme)
        webView.evaluateAfterDOMContentLoaded(script)
        if (injectUiEnhance) loadAsset(webView, STATS_UI_ENHANCE_JS_ASSET)?.let { webView.evaluateAfterDOMContentLoaded(it) }
    }

    private fun loadAsset(webView: WebView, path: String): String? =
        try {
            webView.context.assets.open(path).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            Timber.w(e, "Failed to read %s", path)
            null
        }

    companion object {
        const val STATS_THEME_CSS_ASSET = "styles/statistics_theme.css"
        const val STATS_UI_ENHANCE_JS_ASSET = "scripts/stats_ui_enhance.js"
        const val STYLE_ELEMENT_ID = "ankidroid-stats-theme"

        @VisibleForTesting
        internal fun buildThemeCssVariables(context: Context): String {
            fun hex(c: Int) = "#${(c and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')}"
            val s = ShareStyleTokens
            val bd = hex(s.clLn(context))
            return ":root,:root.night-mode,body.night-mode,body.nightMode,html.night-mode{" +
                "--anki-bg:${hex(s.clBg(context))};--anki-surface:${hex(s.clCard(context))};" +
                "--anki-surface-sub:${hex(s.clCard2(context))};--anki-track:${hex(s.clCard3(context))};" +
                "--anki-border:$bd;--anki-divider:$bd;--anki-fg:${hex(s.clTx(context))};" +
                "--anki-fg-muted:${hex(s.clTx2(context))};--anki-accent:${hex(s.clPri(context))};" +
                "--anki-pd:${s.PD_16}px;--anki-sp8:${s.SP_8}px;--anki-sp12:${s.SP_12}px;" +
                "--anki-sp16:${s.SP_TITLE_16}px;--anki-fs-cap:${s.FS_CAP.toInt()}px;" +
                "--anki-pri-soft:${hex(s.clPriSoft(context))};--anki-sp4:${s.SP_4}px;" +
                "--anki-du300:${s.DU_300}ms;--anki-du-fade:${s.DU_150}ms;}"
        }

        @VisibleForTesting
        internal fun buildInjectThemeCssScript(
            css: String,
            isNightTheme: Boolean,
        ): String {
            val quotedCss = JSONObject.quote(css)
            val nightToggle =
                if (isNightTheme) {
                    """document.documentElement.classList.add("night-mode");"""
                } else {
                    """document.documentElement.classList.remove("night-mode");"""
                }
            return """
                $nightToggle
                var existing = document.getElementById("$STYLE_ELEMENT_ID");
                if (!existing) {
                    existing = document.createElement("style");
                    existing.id = "$STYLE_ELEMENT_ID";
                    (document.head || document.documentElement).appendChild(existing);
                }
                existing.textContent = $quotedCss;
                """.trimIndent()
        }
    }
}
