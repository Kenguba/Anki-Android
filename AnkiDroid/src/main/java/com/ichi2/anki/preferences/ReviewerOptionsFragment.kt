// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.appcompat.widget.ThemeUtils
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.lifecycle.lifecycleScope
import com.ichi2.anki.common.utils.android.isRobolectric
import com.ichi2.anki.pages.PostRequestBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.R as MaterialR
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.previewer.DEFAULT_NIGHT_CLASSES
import com.ichi2.anki.previewer.parseInjectionParams
import com.ichi2.anki.previewer.sanitizeCanvasColor
import com.ichi2.anki.previewer.sanitizeFontScale
import com.ichi2.anki.previewer.sanitizeNightClasses
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.study.currentDeckStudyState
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.utils.CollectionPreferences as CP
import com.ichi2.themes.*
import com.ichi2.utils.createUnified

class ReviewerOptionsFragment :
    SettingsFragment(),
    PreferenceXmlSource {
    override val preferenceResource: Int = R.xml.preferences_reviewer
    override val analyticsScreenNameConstant: String = "prefs.studyScreen"
    override val firstCategoryTopDp: Int get() = FIRST_CAT_TOP_DP
    override val categoryGapDp: Int get() = CATEGORY_GAP_DP
    override val categoryBottomDp: Int get() = CATEGORY_BOTTOM_DP
    override val showFragmentChevron: Boolean get() = true

    internal var previewRatio: Float = DEFAULT_PREVIEW_RATIO
    internal var studyNowButton: TextView? = null
    internal var dividerBarView: FrameLayout? = null
    internal var segmentedHeaderView: LinearLayout? = null
    private var previewContainer: FrameLayout? = null
    private var modernHost: FragmentContainerView? = null
    private var previewHostId: Int = View.NO_ID
    private var showProgressState = true
    private var showAudioState = true
    private var showTimerState = false
    private var lastNight: Boolean? = null
    private var savedLightBars: Boolean? = null
    private var modernTopBg: Int? = null
    private var skipNextResumeRefresh = false
    private var batchApplyingKv = false

    private fun sw(id: Int) = findPreference<SwitchPreferenceCompat>(getString(id))

    override fun initSubscreen() {
        requirePreference<SwitchPreferenceCompat>(R.string.show_audio_play_buttons_key).apply {
            title = CollectionManager.TR.preferencesShowPlayButtonsOnCardsWith()
            setOnPreferenceChangeListener { v -> showAudioState = v; launchCatchingTask { CP.setHideAudioPlayButtons(!v) }; refreshPreview() }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_progress_preference).apply {
            title = CollectionManager.TR.preferencesShowRemainingCardCount()
            setOnPreferenceChangeListener { v -> showProgressState = v; launchCatchingTask { CP.setShowRemainingDueCounts(v) }; refreshPreview() }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_answer_timer_key).setOnPreferenceChangeListener { v ->
            showTimerState = v; launchCatchingTask { CP.timer(v) }; refreshPreview()
        }
        findPreference<Preference>(getString(R.string.reviewer_frame_style_key))?.isVisible = false
        findPreference<Preference>(getString(R.string.injection_params_key))?.setOnPreferenceClickListener { showInjectionParams(); true }
        launchCatchingTask {
            showProgressState = CP.getShowRemainingDueCounts(); showAudioState = !CP.getHidePlayAudioButtons(); showTimerState = CP.timer()
            if (isAdded) {
                sw(R.string.show_progress_preference)?.isChecked = showProgressState
                sw(R.string.show_audio_play_buttons_key)?.isChecked = showAudioState
                sw(R.string.show_answer_timer_key)?.isChecked = showTimerState
            }
        }
    }

    private fun showInjectionParams() {
        val ctx = requireContext()
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val saved = parseInjectionParams(prefs.getString("injectionParams", null))
        val boolPrefs = listOf(
            Triple(R.string.ignore_display_cutout_key, "ignoreDisplayCutout", false),
            Triple(R.string.show_answer_feedback_key, "showAnswerFeedback", true),
            Triple(R.string.center_vertically_preference, "centerVertically", false),
            Triple(R.string.show_deck_title_key, "showDeckTitle", false),
        )
        val snapshot = (
            listOf(
                "nightClasses=${sanitizeNightClasses(saved["nightClasses"])}",
                "cardZoom=${Prefs.cardZoom.coerceIn(50, 300)}",
                "imageZoom=${Prefs.imageZoom.coerceIn(50, 300)}",
                "fontScale=${sanitizeFontScale(saved["fontScale"])}",
                "canvasColor=${sanitizeCanvasColor(saved["canvasColor"])}",
                "hideSystemBars=${Prefs.hideSystemBars.name}",
                "showProgress=$showProgressState",
                "showAudioPlayButtons=$showAudioState",
                "showTimer=$showTimerState",
                "toolbarPosition=${Prefs.toolbarPosition.name}",
            ) + boolPrefs.map { (r, k, def) -> "$k=${prefs.getBoolean(getString(r), def)}" }
        ).joinToString("\n")
        val d = resources.displayMetrics.density; fun Int.dp() = (this * d + 0.5f).toInt()
        val input = EditText(ctx).apply {
            setText(snapshot)
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = S.FS_CAP
            minLines = 8
            gravity = Gravity.TOP
            isVerticalScrollBarEnabled = false
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            setTextColor(S.clTx(ctx))
            setPadding(S.PD_16.dp(), S.PD_16.dp(), S.PD_16.dp(), S.PD_16.dp())
            background = GradientDrawable().apply { setColor(S.clBg(ctx)); cornerRadius = S.RD_16.dp().toFloat(); setStroke(S.bd05Px(ctx), S.clLn(ctx)) }
        }
        val wrap = FrameLayout(ctx).apply { setPadding(S.PD_16.dp(), S.SP_8.dp(), S.PD_16.dp(), S.SP_8.dp()); addView(input) }
        fun applyKv(kv: Map<String, String>, reset: Boolean = false) {
            val night = if (reset) DEFAULT_NIGHT_CLASSES else sanitizeNightClasses(kv["nightClasses"])
            val cardZoom = if (reset) 100 else (kv["cardZoom"]?.toIntOrNull()?.coerceIn(50, 300) ?: Prefs.cardZoom.coerceIn(50, 300))
            val imgZoom = if (reset) 100 else (kv["imageZoom"]?.toIntOrNull()?.coerceIn(50, 300) ?: Prefs.imageZoom.coerceIn(50, 300))
            val fontScale = if (reset) 100 else sanitizeFontScale(kv["fontScale"])
            val canvasColor = if (reset) "" else sanitizeCanvasColor(kv["canvasColor"])
            val hideBars = if (reset) HideSystemBars.NONE else kv["hideSystemBars"]?.let { v -> HideSystemBars.entries.firstOrNull { it.name.equals(v, true) || getString(it.entryResId) == v } } ?: Prefs.hideSystemBars
            val toolbar = if (reset) ToolbarPosition.TOP else kv["toolbarPosition"]?.let { v -> ToolbarPosition.entries.firstOrNull { it.name.equals(v, true) || getString(it.entryResId) == v } } ?: Prefs.toolbarPosition
            val progress = if (reset) true else kv["showProgress"]?.toBooleanStrictOrNull() ?: showProgressState
            val audio = if (reset) true else kv["showAudioPlayButtons"]?.toBooleanStrictOrNull() ?: showAudioState
            val timer = if (reset) false else (kv["showTimer"] ?: kv["showEta"])?.toBooleanStrictOrNull() ?: showTimerState
            val hideVal = getString(hideBars.entryResId)
            val tbVal = getString(toolbar.entryResId)
            val resolvedBools = boolPrefs.map { (r, k, def) ->
                val key = getString(r)
                key to (if (reset) def else kv[k]?.toBooleanStrictOrNull() ?: prefs.getBoolean(key, def))
            }
            batchApplyingKv = true
            try {
                prefs.edit {
                    if (reset) remove("injectionParams") else putString("injectionParams", "nightClasses=$night\nfontScale=$fontScale\ncanvasColor=$canvasColor")
                    putInt(getString(R.string.card_zoom_preference), cardZoom)
                    putInt(getString(R.string.image_zoom_preference), imgZoom)
                    putString(getString(R.string.hide_system_bars_key), hideVal)
                    putString(getString(R.string.reviewer_toolbar_position_key), tbVal)
                    resolvedBools.forEach { (key, v) -> putBoolean(key, v) }
                }
                showProgressState = progress; showAudioState = audio; showTimerState = timer
                launchCatchingTask { CP.setShowRemainingDueCounts(progress); CP.setHideAudioPlayButtons(!audio); CP.timer(timer) }
                findPreference<ListPreference>(getString(R.string.hide_system_bars_key))?.value = hideVal
                findPreference<ListPreference>(getString(R.string.reviewer_toolbar_position_key))?.value = tbVal
                sw(R.string.show_progress_preference)?.isChecked = progress
                sw(R.string.show_audio_play_buttons_key)?.isChecked = audio
                sw(R.string.show_answer_timer_key)?.isChecked = timer
                resolvedBools.forEach { (key, v) -> findPreference<SwitchPreferenceCompat>(key)?.isChecked = v }
            } finally {
                batchApplyingKv = false
            }
            refreshPreview(forceReload = true)
        }
        androidx.appcompat.app.AlertDialog.Builder(ctx)
            .setTitle(CommonString.injection_params_title)
            .setView(wrap)
            .setPositiveButton(android.R.string.ok) { _, _ -> applyKv(parseInjectionParams(input.text.toString())) }
            .setNeutralButton("恢复默认") { _, _ -> applyKv(emptyMap(), reset = true) }
            .setNegativeButton(android.R.string.cancel, null)
            .createUnified(ctx)
            .show()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val defaultPrefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        previewRatio = defaultPrefs.getFloat(PREF_PREVIEW_RATIO, DEFAULT_PREVIEW_RATIO).coerceIn(MIN_RATIO, MAX_RATIO)
        savedInstanceState?.let {
            previewRatio = it.getFloat(STATE_PREVIEW_RATIO, previewRatio).coerceIn(MIN_RATIO, MAX_RATIO)
            previewHostId = it.getInt(STATE_PREVIEW_HOST_ID, View.NO_ID)
        }
        if (previewHostId == View.NO_ID) previewHostId = View.generateViewId()

        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun Int.dp() = (this * d + 0.5f).toInt()
        binding.myTopAppBar.isVisible = false
        listView.clipToPadding = false
        listView.overScrollMode = View.OVER_SCROLL_NEVER
        listView.updatePadding(top = 0)

        val root = binding.root
        val previewBox = FrameLayout(ctx)
        val modernBox = FragmentContainerView(ctx).apply { id = previewHostId }
        previewBox.addView(modernBox, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val idlePill = ColorUtils.setAlphaComponent(S.clTx2(ctx), 0x73)
        val activePill = S.clPri(ctx)
        val pillBg = GradientDrawable().apply { setColor(idlePill); cornerRadius = S.SP_2.dp().toFloat() }

        val existingListRoot = binding.listContainer.getChildAt(0)
        binding.listContainer.removeView(existingListRoot)
        (existingListRoot as? ViewGroup)?.apply {
            clipChildren = true
            clipToPadding = false
        }
        val bottomWrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipToOutline = true
            val topR = S.RD_16.dp().toFloat()
            outlineProvider=object:ViewOutlineProvider(){override fun getOutline(v:View,o:Outline)=o.setRoundRect(0,0,v.width,v.height+topR.toInt(),topR)}
            background = GradientDrawable().apply {
                setColor(S.clBg(ctx))
                cornerRadii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
            }
        }

        val dividerBar = FrameLayout(ctx).apply {
            addView(
                View(ctx).apply { background = pillBg },
                FrameLayout.LayoutParams(DIVIDER_PILL_WIDTH_DP.dp(), DIVIDER_PILL_HEIGHT_DP.dp(), Gravity.CENTER),
            )
        }

        val playIcon = ContextCompat.getDrawable(ctx, R.drawable.round_play_arrow_24)?.mutate()?.apply {
            val sz = 18.dp()
            setBounds(0, 0, sz, sz)
            setTint(Color.WHITE)
        }
        val studyBtn = TextView(ctx).apply {
            setText(CommonString.study_screen_study_now)
            gravity = Gravity.CENTER_VERTICAL
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = S.semiboldTypeface()
            compoundDrawablePadding = S.SP_4.dp()
            setCompoundDrawablesRelative(playIcon, null, null, null)
            setPadding(S.SP_12.dp(), 0, S.PD_16.dp(), 0)
            background = GradientDrawable().apply {
                setColor(S.clPri(ctx))
                cornerRadius = S.RD_FULL.dp().toFloat()
            }
            setOnClickListener { openStudyScreen() }
        }

        val titleView = TextView(ctx).apply {
            setText(CommonString.pref_cat_reviewer)
            setTextColor(S.clTx(ctx))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, S.FS_16)
            typeface = S.semiboldTypeface()
        }

        val controlRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(S.clBg(ctx))
            setPadding(S.PD_16.dp(), S.SP_4.dp(), S.PD_16.dp(), SEG_HEADER_BOTTOM_DP.dp())
            addView(titleView, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(Space(ctx), LinearLayout.LayoutParams(0, 1, 1f))
            addView(studyBtn, LinearLayout.LayoutParams(WRAP_CONTENT, 36.dp()))
        }
        bottomWrapper.addView(dividerBar, LinearLayout.LayoutParams(MATCH_PARENT, DIVIDER_BAND_HEIGHT_DP.dp()))
        bottomWrapper.addView(controlRow, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        bottomWrapper.addView(View(ctx).apply { setBackgroundColor(S.clLn(ctx)) }, LinearLayout.LayoutParams(MATCH_PARENT, S.bd05Px(ctx)))
        bottomWrapper.addView(existingListRoot, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        binding.listContainer.addView(bottomWrapper, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val listIndex = root.indexOfChild(binding.listContainer)
        root.removeView(binding.listContainer)
        val contentColumn = FrameLayout(ctx)
        contentColumn.addView(previewBox, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        binding.listContainer.setBackgroundColor(Color.TRANSPARENT)
        binding.listContainer.translationY = 220.dp().toFloat()
        contentColumn.addView(binding.listContainer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(contentColumn, listIndex, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val bottomSafePx = BOTTOM_SAFE_PADDING_DP.dp()
        var barsBottomPx = 0
        fun syncBottomPad(topPx: Int) = listView.updatePadding(top = 0, bottom = bottomSafePx + barsBottomPx + topPx)

        @SuppressLint("ClickableViewAccessibility")
        dividerBar.setOnTouchListener(
            object : View.OnTouchListener {
                var startY = 0f
                var startH = 0
                var pendingH = 0

                override fun onTouch(v: View, ev: MotionEvent): Boolean {
                    val totalH = contentColumn.height
                    if (totalH <= 0) return false
                    return when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            startY = ev.rawY
                            startH = binding.listContainer.translationY.toInt()
                            pendingH = startH
                            pillBg.setColor(activePill)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val nextH = (startH + (ev.rawY - startY).toInt()).coerceIn((totalH * MIN_RATIO).toInt(), (totalH * MAX_RATIO).toInt())
                            pendingH = nextH
                            previewRatio = nextH.toFloat() / totalH
                            binding.listContainer.translationY = nextH.toFloat()
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            pillBg.setColor(idlePill)
                            if (pendingH != startH) syncBottomPad(pendingH)
                            defaultPrefs.edit { putFloat(PREF_PREVIEW_RATIO, previewRatio) }
                            true
                        }
                        else -> false
                    }
                }
            },
        )

        val touchExpandPx = DIVIDER_TOUCH_EXPAND_DP.dp()
        bottomWrapper.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val r = Rect().also { dividerBar.getHitRect(it) }
            r.top -= touchExpandPx; r.bottom += touchExpandPx
            bottomWrapper.touchDelegate = TouchDelegate(r, dividerBar)
        }

        previewContainer = previewBox; modernHost = modernBox
        dividerBarView = dividerBar; segmentedHeaderView = controlRow; studyNowButton = studyBtn

        contentColumn.post {
            if (contentColumn.height > 0) {
                val topPx = (contentColumn.height * previewRatio).toInt()
                binding.listContainer.translationY = topPx.toFloat()
                syncBottomPad(topPx)
            }
        }

        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout() or ime())
            barsBottomPx = bars.bottom
            view.updatePadding(left = bars.left, right = bars.right)
            syncBottomPad(binding.listContainer.translationY.toInt())
            insets
        }

        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) { PostRequestBridge.preload(ctx.applicationContext) }
        val top = Prefs.toolbarPosition == ToolbarPosition.TOP
        syncPreviewTopColor(modernTopBg.takeIf { !top } ?: ThemeUtils.getThemeAttrColor(ctx, if (top) com.ichi2.anki.common.android.R.attr.appBarColor else MaterialR.attr.colorSurfaceDim))
        syncHostWindowBars()
        skipNextResumeRefresh = true
        if (isRobolectric) refreshPreview() else view.postOnAnimation { if (isAdded && this.view != null) refreshPreview() }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat(STATE_PREVIEW_RATIO, previewRatio)
        outState.putInt(STATE_PREVIEW_HOST_ID, previewHostId)
    }

    override fun onResume() {
        super.onResume()
        if (skipNextResumeRefresh) skipNextResumeRefresh = false else refreshPreview()
    }

    override fun onStop() { restoreHostWindowBars(true); super.onStop() }

    override fun onDestroyView() {
        restoreHostWindowBars(true)
        lastNight = null
        modernTopBg = null
        previewContainer = null; modernHost = null
        dividerBarView = null; segmentedHeaderView = null; studyNowButton = null
        super.onDestroyView()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (!isAdded || key == null || key == PREF_PREVIEW_RATIO || batchApplyingKv) return
        refreshPreview()
    }

    /** Sync host window system bars with active preview's hideSystemBars setting. */
    internal fun syncHostWindowBars() {
        val w = activity?.window ?: return
        val mode = Prefs.hideSystemBars
        val hideStatus = mode == HideSystemBars.STATUS_BAR || mode == HideSystemBars.ALL
        val hideNav = mode == HideSystemBars.NAVIGATION_BAR || mode == HideSystemBars.ALL
        WindowInsetsControllerCompat(w, w.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (hideStatus) hide(WindowInsetsCompat.Type.statusBars()) else show(WindowInsetsCompat.Type.statusBars())
            if (hideNav) hide(WindowInsetsCompat.Type.navigationBars()) else show(WindowInsetsCompat.Type.navigationBars())
        }
    }

    /** Keep host system bars visible and restore status bar icon polarity on exit. */
    private fun restoreHostWindowBars(restoreLight: Boolean = false) {
        val w = activity?.window ?: return
        WindowInsetsControllerCompat(w, w.decorView).apply {
            show(WindowInsetsCompat.Type.systemBars())
            if (restoreLight) savedLightBars?.let { isAppearanceLightStatusBars = it; savedLightBars = null }
        }
    }

    internal fun syncPreviewTopColor(color: Int, fromModern: Boolean = false) {
        if (fromModern) modernTopBg = color
        val a = activity ?: run { previewContainer?.setBackgroundColor(color); return }
        if (savedLightBars == null) savedLightBars = WindowInsetsControllerCompat(a.window, a.window.decorView).isAppearanceLightStatusBars
        a.applyRouteStatusBar(color, previewContainer)
    }

    private fun refreshPreview(forceReload: Boolean = false) {
        if (modernHost == null || !isAdded || childFragmentManager.isStateSaved) return
        val cur = childFragmentManager.findFragmentByTag(TAG_PREVIEW_REVIEWER) as? ReviewerFragment
        if (cur == null || forceReload || lastNight != Themes.isNightTheme) {
            lastNight = Themes.isNightTheme
            modernTopBg = null
            childFragmentManager.commitNow(allowStateLoss = true) {
                replace(previewHostId, ReviewerFragment.newPreviewInstance(), TAG_PREVIEW_REVIEWER)
            }
        } else {
            cur.applyPreviewSettings(showProgressState)
        }
        val top = Prefs.toolbarPosition == ToolbarPosition.TOP
        syncPreviewTopColor(modernTopBg.takeIf { !top } ?: ThemeUtils.getThemeAttrColor(requireContext(), if (top) com.ichi2.anki.common.android.R.attr.appBarColor else MaterialR.attr.colorSurfaceDim))
        syncHostWindowBars()
    }

    private fun openStudyScreen() {
        launchCatchingTask {
            val state = withCol { currentDeckStudyState() }
            val act = requireActivity()
            when {
                state.availability == StudyAvailability.CardsAvailable -> startActivity(ReviewerFragment.getIntent(act))
                state.isEmptyRegularDeck -> showSnackbar(CommonString.empty_deck)
                else -> StudyCompletionUi.onReviewsCompleted(act, state)
            }
        }
    }

    companion object {
        private const val STATE_PREVIEW_RATIO = "previewRatio"
        private const val STATE_PREVIEW_HOST_ID = "previewHostId"
        internal const val PREF_PREVIEW_RATIO = "study_screen_preview_ratio"
        private const val TAG_PREVIEW_REVIEWER = "preview_reviewer_fragment"
        internal const val SEG_HEADER_BOTTOM_DP = S.SP_8
        internal const val FIRST_CAT_TOP_DP = S.SP_8
        internal const val CATEGORY_GAP_DP = S.SP_TITLE_16
        internal const val CATEGORY_BOTTOM_DP = S.SP_8
        internal const val DIVIDER_BAND_HEIGHT_DP = S.PD_16
        internal const val DIVIDER_PILL_WIDTH_DP = 40
        internal const val DIVIDER_PILL_HEIGHT_DP = S.SP_4
        private const val DIVIDER_TOUCH_EXPAND_DP = 16
        private const val DEFAULT_PREVIEW_RATIO = 0.42f
        private const val MIN_RATIO = 0.30f
        private const val MAX_RATIO = 0.68f
    }
}
