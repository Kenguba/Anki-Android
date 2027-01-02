// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.windows.reviewer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.MarginLayoutParams
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.ActionMenuView
import androidx.compose.runtime.getValue
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.commit
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import anki.scheduler.CardAnswer.Rating
import com.google.android.material.shape.ShapeAppearanceModel
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.AnkiDroidJsAPI
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CommonString
import com.ichi2.anki.DispatchKeyEventListener
import com.ichi2.anki.Flag
import com.ichi2.anki.NavigationDrawerActivity.Companion.EXTRA_STARTED_WITH_SHORTCUT
import com.ichi2.anki.R
import com.ichi2.anki.android.AnkiShakeDetector
import com.ichi2.anki.cardviewer.Gesture
import com.ichi2.anki.cardviewer.TypeAnswerWebView
import com.ichi2.anki.common.annotations.NeedsTest
import com.ichi2.anki.common.destinations.DeckOptionsDestination
import com.ichi2.anki.common.destinations.navigate
import com.ichi2.anki.common.utils.android.isRobolectric
import com.ichi2.anki.common.utils.dp
import com.ichi2.anki.databinding.FragmentReviewerBinding
import com.ichi2.anki.dialogs.showDeckOptionsSelectionDialog
import com.ichi2.anki.dialogs.tags.TagsDialogFactory
import com.ichi2.anki.dialogs.tags.TagsDialogListener
import com.ichi2.anki.model.CardStateFilter
import com.ichi2.anki.preferences.reviewer.ViewerAction
import com.ichi2.anki.preferences.reviewer.WhiteboardAction
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.previewer.CardViewerFragment
import com.ichi2.anki.previewer.TemplatePreviewerArguments
import com.ichi2.anki.previewer.TemplatePreviewerFragment
import com.ichi2.anki.previewer.TypeAnswer
import com.ichi2.anki.previewer.setFrameStyle
import com.ichi2.anki.previewer.stdHtml
import com.ichi2.anki.reviewer.BindingMap
import com.ichi2.anki.reviewer.FullScreenMode
import com.ichi2.anki.reviewer.ReviewerBinding
import com.ichi2.anki.scheduling.ForgetCardsDialog
import com.ichi2.anki.scheduling.SetDueDateDialog
import com.ichi2.anki.scheduling.registerOnForgetHandler
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.FrameStyle
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.anki.snackbar.BaseSnackbarBuilderProvider
import com.ichi2.anki.snackbar.SnackbarBuilder
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.ui.windows.reviewer.audiorecord.CheckPronunciationFragment
import com.ichi2.anki.ui.windows.reviewer.whiteboard.WhiteboardFragment
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.anki.utils.ext.collectInViewLifecycle
import com.ichi2.anki.utils.ext.sharedPrefs
import com.ichi2.anki.utils.ext.showDialogFragment
import com.ichi2.anki.utils.ext.window
import com.ichi2.anki.workarounds.SafeWebViewLayout
import com.ichi2.compose.theme.AnkiDroidTheme
import com.ichi2.themes.*
import com.ichi2.ui.TypeAnswerEditText
import com.ichi2.utils.show
import com.squareup.seismic.ShakeDetector
import dev.androidbroadcast.vbpd.viewBinding
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import timber.log.Timber
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.reflect.jvm.jvmName

class ReviewerFragment :
    CardViewerFragment(R.layout.fragment_reviewer),
    BaseSnackbarBuilderProvider,
    ActionMenuView.OnMenuItemClickListener,
    DispatchKeyEventListener,
    TagsDialogListener,
    ShakeDetector.Listener {
    override val viewModel: ReviewerViewModel by viewModels()

    @VisibleForTesting
    internal val binding by viewBinding(FragmentReviewerBinding::bind)

    override val webViewLayout: SafeWebViewLayout get() = binding.webViewLayout
    private lateinit var bindingMap: BindingMap<ReviewerBinding, ViewerAction>
    private lateinit var reviewerWebViewClient: ReviewerWebViewClient
    private var shakeDetector: AnkiShakeDetector? = null
    private val whiteboardFragment get() = childFragmentManager.findFragmentByTag(WhiteboardFragment::class.jvmName) as? WhiteboardFragment
    private val isBigScreen: Boolean get() = resources.configuration.smallestScreenWidthDp >= 720
    private val isTemplatePreview: Boolean get() = arguments?.containsKey(ARG_TEMPLATE_PREVIEW) == true
    private val isSettingsPreview: Boolean get() = arguments?.getBoolean(ARG_PREVIEW_MODE, false) == true
    private val isPreviewMode: Boolean get() = isSettingsPreview || isTemplatePreview
    private var cardDef: Array<Any>? = null
    private var menuJob: Job? = null
    private var typeAnswerCard: View? = null
    @VisibleForTesting
    internal var typeAnswerEditText: TypeAnswerEditText? = null

    override val baseSnackbarBuilder: SnackbarBuilder = {
        anchorView =
            when {
                typeAnswerCard?.isVisible == true -> typeAnswerCard
                binding.answerArea.isVisible -> binding.answerArea
                Prefs.toolbarPosition == ToolbarPosition.BOTTOM -> binding.toolsLayout
                else -> null
            }
    }

    private lateinit var tagsDialogFactory: TagsDialogFactory

    override fun debugConsoleMode(): String? = if (isPreviewMode) null else Prefs.cardDebugConsoleMode

    override fun onLoadInitialHtml(): String =
        stdHtml(
            context = requireContext(),
            extraJsAssets = listOf("scripts/ankidroid-reviewer.js", "scripts/type-answer.js", "scripts/js-api.js"),
            nightMode = Themes.isNightTheme,
            debugConsoleMode = debugConsoleMode(),
        )

    override val deferWebView get() = !isPreviewMode
    private var firstResume = true

    override fun onStart() {
        super.onStart()
        shakeDetector?.start()
    }

    override fun onResume() {
        super.onResume()
        if (firstResume) { firstResume = false; return }
        setupMenu(true)
        if (!isSettingsPreview && Prefs.toolbarPosition == ToolbarPosition.TOP) activity?.applyRouteStatusBar()
    }

    override fun onRetainedAttached(key: String) { viewLifecycleOwner.lifecycleScope.launch { if (!viewModel.verifyRetained(key)) webViewLayout.invalidateAndRecreate(this@ReviewerFragment) } }
    override fun onDestroyView() { webViewLayout.twv?.retainedKey = if (isPreviewMode) null else viewModel.currentCacheKey(TypeAnswerWebView.envKey(requireContext())); typeAnswerCard = null; typeAnswerEditText = null; super.onDestroyView() }

    override fun onStop() {
        super.onStop()
        if (!requireActivity().isChangingConfigurations) {
            viewModel.stopAutoAdvance()
        }
        shakeDetector?.stop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TypeAnswerWebView.bypassNext = isPreviewMode
        if (!isPreviewMode) {
            tagsDialogFactory = TagsDialogFactory(this).attachToActivity<TagsDialogFactory>(requireActivity())
        }
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        if (isTemplatePreview && !TemplatePreviewerArguments.isUsable(requireArguments())) {
            Timber.w("Notetype file missing on template preview open; finishing")
            requireActivity().finish()
            return
        }
        super.onViewCreated(view, savedInstanceState)

        if (isSettingsPreview) {
            binding.backButton.isVisible = false
        } else {
            binding.backButton.setOnClickListener {
                requireActivity().finish()
            }
            setupBindings()
        }
        setupImmersiveMode()
        setupTypeAnswer()
        setupAnswerButtons()
        setupCounts()
        setupJsApi()
        setupMenu()
        setupToolbarPosition()
        setupMargins()
        if (!isPreviewMode) {
            setupAnswerTimer()
            setupResetProgress()
            setupCheckPronunciation()
            setupActions()
            setupWhiteboard()
            setupTimebox()
        }
        viewModel.actionFeedbackFlow.collectInViewLifecycle { message ->
            showSnackbar(message, duration = 500)
        }

        val viewScope = viewLifecycleOwner.lifecycleScope

        if (!isSettingsPreview) {
            viewModel.finishResultFlow
                .onEach { result ->
                    requireActivity().run {
                        setResult(result)
                        finish()
                        if (result == RESULT_NO_MORE_CARDS && intent.getBooleanExtra(EXTRA_STARTED_WITH_SHORTCUT, false)) {
                            StudyCompletionUi.displayFromShortcut(this)
                        }
                    }
                }.launchIn(viewScope)
        }

        viewModel.gestureFlow.collectInViewLifecycle { rawGesture ->
            reviewerWebViewClient.onGesture(rawGesture)
        }

        viewModel.statesMutationEvalFlow
            .onEach { eval ->
                // Completion is signaled by `statesMutated`
                webViewLayout.evaluateJavascript(eval) { result ->
                    // eval failed, usually a syntax error
                    // Note: this is `"null"`, not null
                    if ("null" == result) {
                        viewModel.onStateMutationCallback()
                    }
                    if (Prefs.toolbarPosition != ToolbarPosition.TOP) {
                        webViewLayout.evaluateJavascript(
                            "(function(){var q=document.getElementById('qa');for(var e of[q&&q.firstElementChild,document.querySelector('.card'),document.body,document.documentElement]){var c=e&&getComputedStyle(e).backgroundColor;if(c&&c!=='rgba(0, 0, 0, 0)'&&c!=='transparent')return c}return ''})()",
                        ) { raw ->
                            val c = parseCssRgb(raw) ?: return@evaluateJavascript
                            if (isSettingsPreview) (parentFragment as? com.ichi2.anki.preferences.ReviewerOptionsFragment)?.syncPreviewTopColor(c, true)
                            else activity?.applyRouteStatusBar(c, binding.root)
                        }
                    }
                }
            }.launchIn(viewScope)

        viewModel.showingAnswer
            .onEach { showingAnswer ->
                // reset zoom if flipped
                if (showingAnswer) reviewerWebViewClient.resetZoom()
                // focus on the whole layout so motion controllers can be captured
                // without navigating the other View elements
                binding.rootLayout.requestFocus()
            }.launchIn(viewScope)

        viewModel.onCardUpdatedFlow
            .onEach {
                // reset zoom if the card changes (incl. bury/suspend)
                reviewerWebViewClient.resetZoom()
                typeAnswerEditText?.text = null
                whiteboardFragment?.resetCanvas()
            }.launchIn(viewScope)

        viewModel.navigateFlow.collectInViewLifecycle { destination ->
            if (destination is DeckOptionsDestination && destination.options.size > 1) {
                val dialog =
                    requireContext().showDeckOptionsSelectionDialog(destination.options) { selectedOption ->
                        Timber.i("Deck options target selected: ${selectedOption.deckId}")
                        navigate(
                            destination.copy(
                                deckId = selectedOption.deckId,
                                isFiltered = selectedOption.isFiltered,
                            ),
                        )
                    }
                val lc = viewLifecycleOwner.lifecycle
                val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_DESTROY) dialog.dismiss() }
                lc.addObserver(obs)
                dialog.setOnDismissListener { lc.removeObserver(obs) }
                return@collectInViewLifecycle
            }
            navigate(destination)
        }

        if (isSettingsPreview) {
            val c = binding.webViewContainer
            cardDef = arrayOf((c.layoutParams as? MarginLayoutParams)?.leftMargin ?: 0, c.cardElevation, c.shapeAppearanceModel, c.strokeWidth)
        }
        binding.webViewContainer.setFrameStyle()
        viewModel.answerFeedbackFlow.collectInViewLifecycle { rating ->
            if (Prefs.showAnswerFeedback) binding.answerFeedback.show(rating)
        }

        if (Prefs.keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }

        applyWebViewLayer()
    }

    override fun onWebViewRecreated() {
        super.onWebViewRecreated()
        applyWebViewLayer()
    }

    private fun applyWebViewLayer() {
        webViewLayout.getChildAt(0)?.setLayerType(if (Prefs.useSoftwareRendering) View.LAYER_TYPE_SOFTWARE else View.LAYER_TYPE_NONE, null)
    }

    private fun ensureTypeAnswer(): TypeAnswerEditText = typeAnswerEditText ?: binding.typeAnswerStub.inflate().also { typeAnswerCard = it }.findViewById<TypeAnswerEditText>(R.id.type_answer_edit_text).apply {
        typeAnswerEditText = this
        setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { viewModel.onShowAnswer(); true } else false }
        setOnFocusChangeListener { v, f -> WindowInsetsControllerCompat(window, v).let { if (f) it.show(WindowInsetsCompat.Type.ime()) else it.hide(WindowInsetsCompat.Type.ime()) } }
    }

    private fun setupTypeAnswer() {
        val isHtmlTypeAnswerEnabled = Prefs.isHtmlTypeAnswerEnabled
        val autoFocusTypeAnswer = Prefs.autoFocusTypeAnswer

        /**
         * Sync keyboard suggestions and `imeHintLocales` on the answer field to match
         * [typeInAnswer]. Returns `true` if anything changed (caller should `restartInput()`).
         *
         * @see TypeAnswerEditText.noSuggest
         */
        fun TypeAnswerEditText.syncTypeAnswerProperties(typeInAnswer: TypeAnswer): Boolean {
            var changed = false
            if (noSuggest != typeInAnswer.noSuggest) {
                noSuggest = typeInAnswer.noSuggest
                changed = true
            }
            if (imeHintLocales != typeInAnswer.imeHintLocales) {
                imeHintLocales = typeInAnswer.imeHintLocales
                changed = true
            }
            return changed
        }

        viewModel.typeAnswerFlow.collectInViewLifecycle { typeInAnswer ->
            if (typeInAnswer == null) {
                typeAnswerCard?.isVisible = false
                return@collectInViewLifecycle
            }

            if (isHtmlTypeAnswerEnabled) {
                if (!autoFocusTypeAnswer) return@collectInViewLifecycle
                webViewLayout.focusOnWebView()
                // `evaluateJavascript()` doesn't trigger the IME unless the WebView
                // has been touched before, so ´loadUrl()` is used instead.
                webViewLayout.loadUrl("javascript:document.getElementById('typeans')?.focus();")
                return@collectInViewLifecycle
            }

            val field = ensureTypeAnswer()
            typeAnswerCard?.isVisible = true
            field.apply {
                if (syncTypeAnswerProperties(typeInAnswer)) {
                    context?.getSystemService<InputMethodManager>()?.restartInput(this)
                }
                if (autoFocusTypeAnswer) {
                    requestFocus()
                }
            }
        }

        viewModel.onTypedAnswerResultFlow.collectInViewLifecycle { request ->
            if (isHtmlTypeAnswerEnabled) {
                val script = """document.getElementById("typeans").value;"""
                webViewLayout.evaluateJavascript(script) { callback ->
                    // the retuned string comes with surrounding `"`, so remove it once
                    val typedAnswer = callback.removeSurrounding("\"")
                    request.complete(typedAnswer)
                }
            } else {
                val typedAnswer = typeAnswerEditText?.text?.toString().orEmpty()
                request.complete(typedAnswer)
            }
        }
    }

    @NeedsTest("Whiteboard takes priority on key events")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (typeAnswerEditText?.isFocused == true) return false
        return when (event.action) {
            KeyEvent.ACTION_DOWN ->
                whiteboardFragment?.dispatchKeyEvent(event) == true ||
                    (::bindingMap.isInitialized && bindingMap.onKeyDown(event)) ||
                    view?.let { webViewLayout }?.handledGamepadKeyDown(event.keyCode, event) == true
            KeyEvent.ACTION_UP ->
                (!::bindingMap.isInitialized || !bindingMap.isBound(event)) &&
                    view?.let { webViewLayout }?.handledGamepadKeyUp(event.keyCode, event) == true
            else -> false
        }
    }

    override fun onMenuItemClick(item: MenuItem): Boolean {
        Timber.v("ReviewerFragment::onMenuItemClick %s", item)
        if (item.hasSubMenu()) return false
        val action = ViewerAction.fromId(item.itemId)
        viewModel.executeAction(action)
        return true
    }

    @NeedsTest("Whiteboard takes priority on shake events")
    override fun hearShake() {
        // Sensor events still arrive while a dialog or another window covers the reviewer.
        if (view?.hasWindowFocus() != true) {
            Timber.d("Ignoring shake: reviewer window does not have focus")
            return
        }

        if (whiteboardFragment?.onScreenShake() != true) {
            bindingMap.onGesture(Gesture.SHAKE)
        }
    }

    private fun setupBindings() {
        bindingMap = BindingMap(sharedPrefs(), ViewerAction.entries, viewModel)
        binding.root.setOnGenericMotionListener { _, event ->
            bindingMap.onGenericMotionEvent(event)
        }
        if (isBound(Gesture.SHAKE)) {
            shakeDetector = AnkiShakeDetector.createInstance(requireContext(), this)
        }
    }

    private fun isBound(gesture: Gesture): Boolean =
        bindingMap.isBound(gesture) || BindingMap(sharedPrefs(), WhiteboardAction.entries).isBound(gesture)

    private fun setupAnswerButtons() {
        val pos = Prefs.answerButtonsPosition
        val visible = pos != "none" && Prefs.showAnswerButtons
        binding.answerArea.isVisible = visible
        val area = binding.answerArea
        val lp = LinearLayout.LayoutParams(-1, -2)
        if (pos == "top" && area.parent !== binding.mainLayout) {
            (area.parent as? ViewGroup)?.removeView(area)
            val m = resources.getDimensionPixelSize(R.dimen.reviewer_side_margin)
            lp.setMargins(m, 0, m, 0)
            binding.mainLayout.addView(area, binding.mainLayout.indexOfChild(binding.webViewContainer).coerceAtLeast(0), lp)
        } else if (pos != "top" && area.parent === binding.mainLayout) {
            binding.mainLayout.removeView(area); binding.bottomLayout.addView(area, lp)
        }
        if (!visible || (isSettingsPreview && pos != "top")) return

        val insetsController = WindowInsetsControllerCompat(window, binding.rootLayout)
        viewModel.showingAnswer
            .onEach { if (it) insetsController.hide(WindowInsetsCompat.Type.ime()) }
            .launchIn(viewLifecycleOwner.lifecycleScope)

        binding.answerArea.setContent {
            AnkiDroidTheme {
                val shown by viewModel.showingAnswer.collectAsStateWithLifecycle()
                val times by viewModel.answerButtonsNextTimeFlow.collectAsStateWithLifecycle()
                val en by viewModel.answerButtonsEnabledFlow.collectAsStateWithLifecycle()
                AnswerArea(shown, times, viewModel::answerCard, viewModel::onShowAnswer, showHardAndEasyButtons = !Prefs.hideHardAndEasyButtons, buttonsHeightPercentage = Prefs.newStudyScreenAnswerButtonSize, useThemeColors = Prefs.answerButtonsUseThemeColors, largeAnswerButtons = Prefs.showLargeAnswerButtons, enabled = en)
            }
        }
    }

    private fun setupCounts() {
        viewModel.countsFlow.collectInViewLifecycle { binding.studyCounts.updateCounts(it) }
        viewModel.headerMetaFlow.collectInViewLifecycle { d ->
            val t = d.orEmpty()
            binding.deckTitleEta.isVisible = t.isNotEmpty(); binding.deckTitleEta.text = t
        }

        lifecycleScope.launch {
            if (!CollectionPreferences.getShowRemainingDueCounts()) {
                binding.studyCounts.isVisible = false
            }
        }
    }

    private fun setupMenu(reload: Boolean = false) {
        binding.reviewerMenuView.apply {
            if (reload && !reloadIfChanged()) return
            if (isTemplatePreview) ViewerAction.entries.forEach { if (it !in ReviewerViewModel.PREVIEW_ALLOWED_ACTIONS) findItem(it.menuId)?.isVisible = false }
            isVisible = !isEmpty()
            menuJob?.cancel()
            menuJob = setup(lifecycle, viewModel)
            if (!reload) setOnMenuItemClickListener(this@ReviewerFragment)
        }
    }

    private fun setupImmersiveMode() {
        val hideMode = Prefs.hideSystemBars
        val minTopPadding =
            if (Prefs.frameStyle == FrameStyle.CARD && Prefs.toolbarPosition != ToolbarPosition.TOP) {
                8F.dp.toPx(requireContext())
            } else {
                0
            }
        binding.root.fitsSystemWindows = false
        binding.root.statusBarBackground = null
        val ignoreDisplayCutout = Prefs.ignoreDisplayCutout
        val hideStatus = hideMode == HideSystemBars.STATUS_BAR || hideMode == HideSystemBars.ALL
        if (isSettingsPreview) {
            binding.root.background = null
            ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
                val statusTop = if (hideStatus || ignoreDisplayCutout) 0 else insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
                val cutoutTop = if (ignoreDisplayCutout) 0 else insets.getInsets(WindowInsetsCompat.Type.displayCutout()).top
                val side = insets.getInsets(WindowInsetsCompat.Type.systemBars() or if (ignoreDisplayCutout) 0 else WindowInsetsCompat.Type.displayCutout())
                v.updatePadding(
                    left = side.left,
                    top = max(max(statusTop, cutoutTop), minTopPadding),
                    right = side.right,
                    bottom = 0,
                )
                insets
            }
            ViewCompat.requestApplyInsets(binding.root)
            return
        }
        val hideNav = hideMode == HideSystemBars.NAVIGATION_BAR || hideMode == HideSystemBars.ALL
        var lastBarMask: Int? = null
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val barMask = (if (hideStatus) 1 else 0) or (if (hideNav) 2 else 0)
            if (lastBarMask != barMask) {
                lastBarMask = barMask
                val window = requireActivity().window
                with(WindowInsetsControllerCompat(window, window.decorView)) {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    if (hideStatus) hide(WindowInsetsCompat.Type.statusBars()) else show(WindowInsetsCompat.Type.statusBars())
                    if (hideNav) hide(WindowInsetsCompat.Type.navigationBars()) else show(WindowInsetsCompat.Type.navigationBars())
                }
            }
            if (Prefs.toolbarPosition == ToolbarPosition.TOP) requireActivity().applyRouteStatusBar()
            val defaultTypes = WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime()
            val typeMask =
                if (ignoreDisplayCutout) {
                    defaultTypes
                } else {
                    defaultTypes or WindowInsetsCompat.Type.displayCutout()
                }
            val bars = insets.getInsets(typeMask)
            // don't let a 'card' frame reach the top of the screen
            val topPadding = max(bars.top, minTopPadding)
            val topBar = Prefs.toolbarPosition == ToolbarPosition.TOP
            binding.toolsLayout.updatePadding(top = if (topBar) topPadding else 0)
            v.updatePadding(left = bars.left, top = if (topBar) 0 else topPadding, right = bars.right, bottom = bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun setupToolbarPosition() {
        val pos = Prefs.toolbarPosition
        val idx = binding.mainLayout.indexOfChild(binding.toolsLayout)
        binding.toolsLayout.isVisible = pos != ToolbarPosition.NONE
        if (pos == ToolbarPosition.TOP && idx != 0) {
            binding.mainLayout.removeView(binding.toolsLayout)
            binding.mainLayout.addView(binding.toolsLayout, 0)
            if (binding.answerArea.parent === binding.toolsLayout) {
                binding.toolsLayout.removeView(binding.answerArea)
                binding.bottomLayout.addView(binding.answerArea)
            }
        } else if (pos == ToolbarPosition.BOTTOM) {
            if (idx != binding.mainLayout.childCount - 1) {
                binding.mainLayout.removeView(binding.toolsLayout)
                binding.mainLayout.addView(binding.toolsLayout)
            }
            if (!isBigScreen || Prefs.answerButtonsPosition != "bottom" || binding.answerArea.parent === binding.toolsLayout) return
            binding.bottomLayout.removeView(binding.answerArea)
            binding.toolsLayout.addView(binding.answerArea)
            binding.answerArea.updateLayoutParams<ConstraintLayout.LayoutParams> {
                width = 0
                matchConstraintPercentWidth = 0.6F
                matchConstraintMaxWidth = 480.dp.toPx(requireContext())
                topToTop = ConstraintLayout.LayoutParams.PARENT_ID
                bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
                startToStart = ConstraintLayout.LayoutParams.PARENT_ID
                endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
            }
            binding.reviewerMenuView.updateLayoutParams<ConstraintLayout.LayoutParams> {
                width = 0
                matchConstraintPercentWidth = 0.16F
                startToEnd = ConstraintLayout.LayoutParams.UNSET
            }
        }
    }

    private fun setupMargins() {
        binding.bottomLayout.showDividers =
            if (Prefs.toolbarPosition == ToolbarPosition.BOTTOM && !isBigScreen) {
                LinearLayout.SHOW_DIVIDER_MIDDLE or LinearLayout.SHOW_DIVIDER_BEGINNING
            } else {
                LinearLayout.SHOW_DIVIDER_NONE
            }
    }

    internal fun applyPreviewSettings(showProgress: Boolean) {
        if (!isSettingsPreview || view == null) return
        setupImmersiveMode()
        setupAnswerButtons()
        setupToolbarPosition()
        setupMenu(true)
        viewModel.refreshHeaderMeta()
        webViewLayout.evaluateJavascript("document.body.classList.${if (Prefs.centerVertically) "add" else "remove"}('vertically_centered');")
        setupMargins()
        if (Prefs.frameStyle == FrameStyle.BOX) {
            binding.webViewContainer.setFrameStyle()
        } else {
            cardDef?.let { d ->
                binding.webViewContainer.apply {
                    val m = d[0] as Int
                    updateLayoutParams<MarginLayoutParams> {
                        leftMargin = m
                        rightMargin = m
                    }
                    cardElevation = d[1] as Float
                    shapeAppearanceModel = d[2] as ShapeAppearanceModel
                    strokeWidth = d[3] as Int
                }
            }
        }
        binding.studyCounts.isVisible = showProgress
    }

    private fun setupJsApi() {
        if (isPreviewMode) return
        val api = AnkiDroidJsAPI(object : AnkiDroidJsAPI.Host {
            override val hostActivity get() = requireActivity() as AnkiActivity
            override val currentCard get() = viewModel.currentCard.takeIf { it.isCompleted }?.getCompleted()
            override val isDisplayingAnswer get() = viewModel.showingAnswer.value
            override val isFullscreen get() = Prefs.hideSystemBars != HideSystemBars.NONE
            override val prefShowTopbar get() = Prefs.toolbarPosition != ToolbarPosition.NONE
            override val isInNightMode get() = Themes.isNightTheme
            override fun getCardDataForJsApi() = AnkiDroidJsAPI.CardDataForJsApi().apply {
                viewModel.countsFlow.value.let { newCardCount = it.newCount; lrnCardCount = it.learnCount; revCardCount = it.reviewCount }
                eta = -1
                viewModel.answerButtonsNextTimeFlow.value?.let { nextTime1 = it.again; nextTime2 = it.hard; nextTime3 = it.good; nextTime4 = it.easy }
            }
            override fun evalJs(s: String) = webViewLayout.evaluateJavascript(s)
            override fun setScrollBar(h: Boolean, on: Boolean) { (webViewLayout.getChildAt(0) as? WebView)?.apply { if (h) isHorizontalScrollBarEnabled = on else isVerticalScrollBarEnabled = on } }
            override fun onHostAction(a: String, r: Rating?, m: FullScreenMode?) = when (a) {
                "nav" -> { requireActivity().onBackPressedDispatcher.onBackPressed(); true }
                "ans" -> { viewModel.onShowAnswer(); true }
                "flip" -> { if (!isDisplayingAnswer) viewModel.onShowAnswer() else r?.let(viewModel::answerCard); true }
                else -> ViewerAction.entries.firstOrNull { it.name == a }?.let { viewModel.executeAction(it); true } ?: false
            }
        })
        viewModel.jsApiHandler = { m, b -> api.handleJsApiRequest(m, b, false) }
    }

    private fun setupAnswerTimer() {
        lifecycle.addObserver(viewModel.answerTimer)
        viewModel.answerTimer.state
            .onEach { state ->
                binding.timer.setup(state)
            }.launchIn(viewLifecycleOwner.lifecycleScope)
    }

    private fun setupResetProgress() {
        viewModel.resetProgressFlow.collectInViewLifecycle {
            showDialogFragment(ForgetCardsDialog())
        }
        // TODO handle 'Reset progress' in the ViewModel instead of the activity, once
        //  a mechanism of showing a progress bar if the operation takes too long is implemented
        registerOnForgetHandler { listOf(viewModel.getCardId()) }
    }

    private fun setupCheckPronunciation() {
        viewModel.voiceRecorderEnabledFlow.collectInViewLifecycle { isEnabled ->
            if (isEnabled && binding.checkPronunciationContainer.getFragment<CheckPronunciationFragment?>() == null) {
                childFragmentManager.commit {
                    add(binding.checkPronunciationContainer.id, CheckPronunciationFragment())
                }
            }
            binding.checkPronunciationContainer.isVisible = isEnabled
        }
    }

    private fun setupWhiteboard() {
        childFragmentManager.registerFragmentLifecycleCallbacks(
            object : FragmentManager.FragmentLifecycleCallbacks() {
                override fun onFragmentViewCreated(
                    fm: FragmentManager,
                    f: Fragment,
                    v: View,
                    savedInstanceState: Bundle?,
                ) {
                    if (f !is WhiteboardFragment) return
                    f.gestureFallbackListener = { gesture -> bindingMap.onGesture(gesture) }
                    f.setOnScrollByListener { y ->
                        webViewLayout.scrollVerticallyBy(y)
                    }
                }
            },
            false,
        )

        viewModel.whiteboardEnabledFlow.collectInViewLifecycle { isEnabled ->
            val existingFragment = whiteboardFragment
            childFragmentManager.commit {
                if (isEnabled) {
                    if (existingFragment != null) {
                        show(existingFragment)
                    } else {
                        val newFragment = WhiteboardFragment()
                        add(R.id.web_view_container, newFragment, WhiteboardFragment::class.jvmName)
                    }
                } else {
                    existingFragment?.let { hide(it) }
                }
            }
        }
    }

    private fun setupTimebox() {
        viewModel.timeBoxReachedFlow.collectInViewLifecycle { timebox ->
            Timber.i("ReviewerFragment: Timebox reached (reps %d - secs %d)", timebox.reps, timebox.secs)

            viewModel.stopAutoAdvance()

            val minutes = (timebox.secs / 60f).roundToInt()
            val message = CollectionManager.TR.studyingCardStudiedIn(timebox.reps) + " " + CollectionManager.TR.studyingMinute(minutes)

            AlertDialog.Builder(requireContext()).show {
                setTitle(CommonString.timebox_reached_title)
                setMessage(message)
                setPositiveButton(CollectionManager.TR.studyingContinue()) { _, _ ->
                    Timber.i("ReviewerFragment: Timebox 'Continue'")
                    viewModel.onPageFinished(false)
                }
                setNegativeButton(CollectionManager.TR.studyingFinish()) { _, _ ->
                    Timber.i("ReviewerFragment: Timebox 'Finish'")
                    requireActivity().finish()
                }
                setCancelable(false)
            }
        }
    }

    private fun setupActions() {
        viewModel.editNoteTagsFlow.collectInViewLifecycle { noteId ->
            tagsDialogFactory.show(requireActivity(), noteIds = listOf(noteId))
        }

        viewModel.setDueDateFlow.collectInViewLifecycle { cardId ->
            SetDueDateDialog.show(requireActivity(), listOf(cardId))
        }

        viewModel.pageUpFlow.collectInViewLifecycle {
            webViewLayout.pageUp()
        }

        viewModel.pageDownFlow.collectInViewLifecycle {
            webViewLayout.pageDown()
        }

        val repository = StudyScreenRepository()

        viewModel.isMarkedFlow.collectInViewLifecycle { isMarked ->
            if (!repository.isMarkShownInToolbar) {
                binding.markIcon.isVisible = isMarked
            }
        }
        val flagView = binding.flagIcon
        viewModel.flagFlow.collectInViewLifecycle { flag ->
            if (!repository.isFlagShownInToolbar) {
                if (flag == Flag.NONE) {
                    flagView.isVisible = false
                } else {
                    flagView.setImageDrawable(ContextCompat.getDrawable(requireContext(), flag.drawableRes))
                    flagView.isVisible = true
                }
            }
        }
    }

    override fun onSelectedTags(
        selectedTags: List<String>,
        indeterminateTags: List<String>,
        stateFilter: CardStateFilter,
    ) = viewModel.onEditedTags(selectedTags)

    override fun onCreateWebViewClient(savedInstanceState: Bundle?): CardViewerWebViewClient =
        ReviewerWebViewClient(savedInstanceState).also { reviewerWebViewClient = it }

    override fun onCreateWebChromeClient(): CardViewerWebChromeClient = ReviewerWebChromeClient()

    private inner class ReviewerWebViewClient(
        savedInstanceState: Bundle?,
    ) : CardViewerWebViewClient(savedInstanceState) {
        // Capture the fresh WebView's scale before any pinch zoom; this includes screen density.
        private val initialScale: Float = if (!isRobolectric) webViewLayout.scale else 1F
        private var scale: Float = initialScale
        private var lastScrollAtMs: Long = 0L
        private val gestureParser by lazy {
            GestureParser(lifecycleScope, bindingMap.isBound(Gesture.DOUBLE_TAP), doubleTapTimeout = Prefs.doubleTapInterval.toLong())
        }
        private var hasShownUnsupportedFeatureWarning = false

        /** Resets pinch zoom, leaving the viewport untouched when already at the initial scale. */
        fun resetZoom() {
            val factor = initialScale / scale
            if (abs(factor - 1f) < 0.001f) return
            // zoomBy is asynchronous. Keep _showQuestion/_showAnswer queued until the renderer
            // has reset its visual viewport, otherwise zoom completion can undo answer anchoring.
            val pageScale = initialScale / resources.displayMetrics.density
            webViewLayout.evaluateJavascript("ankidroid.waitForZoomReset($pageScale);")
            webViewLayout.zoomBy(factor.coerceIn(0.01f, 100f))
        }

        init {
            webViewLayout.setOnScrollChangeListener { _, _, _, _, _ ->
                lastScrollAtMs = SystemClock.uptimeMillis()
            }
        }

        fun onGesture(rawGesture: RawGesture) {
            if (SystemClock.uptimeMillis() - lastScrollAtMs < 300L) return
            gestureParser.parse(rawGesture, scale, webViewLayout) { gesture ->
                if (gesture == null) return@parse
                Timber.v("ReviewerFragment::onGesture %s", gesture)
                // Stylus mode passes finger input through to the WebView. Whiteboard
                // bindings still take priority while the whiteboard is visible.
                if (whiteboardFragment?.takeIf { it.isVisible }?.onGesture(gesture) != true) {
                    bindingMap.onGesture(gesture)
                }
            }
        }

        override fun handleUrl(
            webView: WebView,
            url: Uri,
        ): Boolean {
            return when (url.scheme) {
                "ankidroid" -> {
                    when (url.host) {
                        "show-answer" -> viewModel.onShowAnswer()
                    }
                    true
                }
                "signal" -> {
                    if (hasShownUnsupportedFeatureWarning) return true
                    hasShownUnsupportedFeatureWarning = true
                    AlertDialog.Builder(requireContext()).show {
                        setMessage(CommonString.feature_not_supported_by_study_screen)
                        setPositiveButton(CommonString.dialog_ok) { _, _ -> }
                    }
                    true
                }
                else -> super.handleUrl(webView, url)
            }
        }

        override fun onScaleChanged(
            view: WebView?,
            oldScale: Float,
            newScale: Float,
        ) {
            super.onScaleChanged(view, oldScale, newScale)
            scale = newScale
        }

        override fun onPageFinished(
            view: WebView?,
            url: String?,
        ) {
            super.onPageFinished(view, url)
            Prefs.cardZoom.let {
                if (it == 100) return@let
                val scale = it / 100.0
                val script = """document.body.style.zoom = `$scale`;"""
                view?.evaluateJavascript(script, null)
            }
        }
    }

    private inner class ReviewerWebChromeClient : CardViewerWebChromeClient() {
        override fun onHideCustomView() {
            val barsToHide = Prefs.hideSystemBars
            if (barsToHide == HideSystemBars.NONE) {
                super.onHideCustomView()
            } else {
                val window = requireActivity().window
                (window.decorView as FrameLayout).removeView(paramView)

                val barsToShowBack =
                    when (barsToHide) {
                        HideSystemBars.STATUS_BAR -> WindowInsetsCompat.Type.navigationBars()
                        HideSystemBars.NAVIGATION_BAR -> WindowInsetsCompat.Type.statusBars()
                        HideSystemBars.ALL, HideSystemBars.NONE -> return
                    }
                with(WindowInsetsControllerCompat(window, window.decorView)) {
                    show(barsToShowBack)
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            }
        }
    }

    companion object {
        const val RESULT_DEFAULT = 50
        const val RESULT_NO_MORE_CARDS = 52
        const val ARG_PREVIEW_MODE = "preview_mode"
        const val ARG_TEMPLATE_PREVIEW = TemplatePreviewerFragment.ARG_KEY

        fun getTemplatePreviewIntent(
            context: Context,
            arguments: TemplatePreviewerArguments,
        ): Intent =
            CardViewerActivity.getIntent(
                context,
                ReviewerFragment::class,
                Bundle().apply { putParcelable(ARG_TEMPLATE_PREVIEW, arguments) },
            )

        fun newPreviewInstance(): ReviewerFragment =
            ReviewerFragment().apply {
                arguments = Bundle().apply { putBoolean(ARG_PREVIEW_MODE, true) }
            }

        fun getIntent(context: Context): Intent = CardViewerActivity.getIntent(context, ReviewerFragment::class)
    }
}
