// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.Space
import android.widget.TextView
import androidx.appcompat.widget.ThemeUtils
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.FragmentContainerView
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import com.ichi2.anki.common.storage.CollectionHelper
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.Flag
import com.ichi2.anki.NavigationDrawerActivity
import com.ichi2.anki.R
import com.ichi2.anki.Reviewer
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.previewer.stdHtml
import com.ichi2.anki.reviewer.ActionButtons
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import com.google.android.material.R as MaterialR
import com.ichi2.anki.common.android.R as CommonR
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.study.currentDeckStudyState
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.themes.Themes

class ReviewerOptionsFragment :
    SettingsFragment(),
    PreferenceXmlSource {
    override val preferenceResource: Int = R.xml.preferences_reviewer
    override val analyticsScreenNameConstant: String = "prefs.studyScreen"

    internal var previewRatio: Float = DEFAULT_PREVIEW_RATIO
    internal var classicTab: TextView? = null
    internal var modernTab: TextView? = null
    internal var studyNowButton: TextView? = null
    internal var dividerBarView: FrameLayout? = null
    internal var segmentedBarView: LinearLayout? = null
    internal var segmentedHeaderView: LinearLayout? = null
    internal var classicPreviewHost: FrameLayout? = null
    private var previewContainer: FrameLayout? = null
    private var modernHost: FragmentContainerView? = null
    private var previewHostId: Int = View.NO_ID
    private var statusBarInsetPx: Int = 0
    private var cutoutTopPx: Int = 0
    private var previewDeckTitle: String = "AnkiDroid"
    private var previewCardHtml: String? = null
    private var previewCardAnswerHtml: String? = null
    private var previewCounts: Triple<Int, Int, Int> = Triple(12, 3, 24)
    private var showProgressState: Boolean = true
    private var showEstimatesState: Boolean = true
    private var lastNight: Boolean? = null
    private var savedLightBars: Boolean? = null
    private var modernTopBg: Int? = null
    private var classicRootView: View? = null
    private var classicShowingAnswer: Boolean = false

    private fun modeKey(base: String, isNew: Boolean): String = if (isNew) "modern_$base" else "classic_$base"

    private fun loadAndApplyModeSettings(isNew: Boolean) {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        launchCatchingTask {
            val colProgress = CollectionPreferences.getShowRemainingDueCounts()
            val colAudio = !CollectionPreferences.getHidePlayAudioButtons()
            val colEstimates = CollectionPreferences.getShowIntervalOnButtons()
            val kProg = modeKey(MODE_SHOW_PROGRESS, isNew)
            val kAudio = modeKey(MODE_SHOW_AUDIO, isNew)
            val kEst = modeKey(MODE_SHOW_ESTIMATES, isNew)
            val prog = if (prefs.contains(kProg)) prefs.getBoolean(kProg, colProgress) else colProgress
            val audio = if (prefs.contains(kAudio)) prefs.getBoolean(kAudio, colAudio) else colAudio
            val est = if (prefs.contains(kEst)) prefs.getBoolean(kEst, colEstimates) else colEstimates
            if (!prefs.contains(kProg) || !prefs.contains(kAudio) || !prefs.contains(kEst)) {
                prefs.edit {
                    if (!prefs.contains(kProg)) putBoolean(kProg, prog)
                    if (!prefs.contains(kAudio)) putBoolean(kAudio, audio)
                    if (!prefs.contains(kEst)) putBoolean(kEst, est)
                }
            }
            val changed = prog != colProgress || audio != colAudio || est != colEstimates
            if (prog != colProgress) CollectionPreferences.setShowRemainingDueCounts(prog)
            if (audio != colAudio) CollectionPreferences.setHideAudioPlayButtons(!audio)
            if (est != colEstimates) CollectionPreferences.setShowIntervalsOnButtons(est)
            showProgressState = prog
            showEstimatesState = est
            if (isAdded) {
                findPreference<SwitchPreferenceCompat>(getString(R.string.show_progress_preference))?.isChecked = prog
                findPreference<SwitchPreferenceCompat>(getString(R.string.show_audio_play_buttons_key))?.isChecked = audio
                findPreference<SwitchPreferenceCompat>(getString(R.string.show_estimates_preference))?.isChecked = est
                if (changed && Prefs.isNewStudyScreenEnabled == isNew) refreshPreview()
            }
        }
    }

    override fun initSubscreen() {
        requirePreference<SwitchPreferenceCompat>(R.string.show_estimates_preference).apply {
            setOnPreferenceChangeListener { v ->
                showEstimatesState = v
                PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                    putBoolean(modeKey(MODE_SHOW_ESTIMATES, Prefs.isNewStudyScreenEnabled), v)
                }
                launchCatchingTask { CollectionPreferences.setShowIntervalsOnButtons(v) }
                refreshPreview()
            }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_audio_play_buttons_key).apply {
            title = CollectionManager.TR.preferencesShowPlayButtonsOnCardsWith()
            setOnPreferenceChangeListener { v ->
                PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                    putBoolean(modeKey(MODE_SHOW_AUDIO, Prefs.isNewStudyScreenEnabled), v)
                }
                launchCatchingTask { CollectionPreferences.setHideAudioPlayButtons(!v) }
                refreshPreview()
            }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_progress_preference).apply {
            title = CollectionManager.TR.preferencesShowRemainingCardCount()
            setOnPreferenceChangeListener { v ->
                showProgressState = v
                PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
                    putBoolean(modeKey(MODE_SHOW_PROGRESS, Prefs.isNewStudyScreenEnabled), v)
                }
                launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(v) }
                refreshPreview()
            }
        }
        requirePreference<PreferenceCategory>(R.string.pref_review_category_key).title = CollectionManager.TR.preferencesReview()
        applyModeVisibility()
        loadAndApplyModeSettings(Prefs.isNewStudyScreenEnabled)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val defaultPrefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        previewRatio = defaultPrefs.getFloat(PREF_PREVIEW_RATIO, DEFAULT_PREVIEW_RATIO).coerceIn(MIN_RATIO, MAX_RATIO)
        savedInstanceState?.let {
            previewRatio = it.getFloat(STATE_PREVIEW_RATIO, previewRatio).coerceIn(MIN_RATIO, MAX_RATIO)
            previewHostId = it.getInt(STATE_PREVIEW_HOST_ID, View.NO_ID)
        }
        StudyScreenPreviewCache.bindHostActivity(requireActivity())
        StudyScreenPreviewCache.cachedSampleData?.let { cached ->
            previewDeckTitle = cached.deckTitle.ifBlank { "AnkiDroid" }
            previewCardHtml = cached.questionHtml
            previewCardAnswerHtml = cached.answerHtml
            previewCounts = cached.counts
        }
        if (previewHostId == View.NO_ID) previewHostId = View.generateViewId()

        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun Int.dp() = (this * d + 0.5f).toInt()
        binding.myTopAppBar.isVisible = false
        for (i in listView.itemDecorationCount - 1 downTo 0) {
            if (listView.getItemDecorationAt(i) is SettingsGroupedCardDecoration) listView.removeItemDecorationAt(i)
        }
        listView.addItemDecoration(
            SettingsGroupedCardDecoration(
                ctx,
                firstCategoryTopDp = FIRST_CAT_TOP_DP,
                categoryGapDp = CATEGORY_GAP_DP,
                categoryBottomDp = CATEGORY_BOTTOM_DP,
                showFragmentChevron = true,
            ),
        )
        listView.clipToPadding = false
        listView.clipChildren = true
        listView.overScrollMode = View.OVER_SCROLL_NEVER
        listView.updatePadding(top = 0)

        val root = binding.root
        val previewBox = FrameLayout(ctx).apply { clipChildren = true }
        val modernBox = FragmentContainerView(ctx).apply { id = previewHostId }
        val classicBox = FrameLayout(ctx).apply { visibility = View.INVISIBLE }
        previewBox.addView(modernBox, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        previewBox.addView(classicBox, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val idlePill = ColorUtils.setAlphaComponent(S.clTx2(ctx), 0x73)
        val activePill = S.clPri(ctx)
        val pillBg = GradientDrawable().apply { setColor(idlePill); cornerRadius = S.SP_2.dp().toFloat() }

        // Single-row control bar: left classic/modern toggle, center vertical drag handle, right Study Now pill with icon
        val existingListRoot = binding.listContainer.getChildAt(0)
        binding.listContainer.removeView(existingListRoot)
        (existingListRoot as? ViewGroup)?.apply {
            clipChildren = true
            clipToPadding = false
        }
        val bottomWrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = true
            clipToPadding = false
            clipToOutline = true
            val topR = S.RD_16.dp().toFloat()
            background = GradientDrawable().apply {
                setColor(S.clBg(ctx))
                cornerRadii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
            }
        }
        val segContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(S.SP_4.dp(), S.SP_4.dp(), S.SP_4.dp(), S.SP_4.dp())
            background = GradientDrawable().apply {
                setColor(S.clCard2(ctx))
                cornerRadius = S.RD_16.dp().toFloat()
                setStroke(S.bd05Px(ctx), S.clLn(ctx))
            }
        }
        fun makeTab(titleRes: Int, useNew: Boolean) = TextView(ctx).apply {
            setText(titleRes)
            gravity = Gravity.CENTER
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = S.semiboldTypeface()
            setPadding(S.SP_12.dp(), 0, S.SP_12.dp(), 0)
            setOnClickListener { selectMode(useNew) }
        }
        val classicButton = makeTab(CommonString.study_screen_classic_title, false)
        val modernButton = makeTab(CommonString.study_screen_modern_title, true)
        segContainer.addView(classicButton, LinearLayout.LayoutParams(WRAP_CONTENT, 32.dp()))
        segContainer.addView(modernButton, LinearLayout.LayoutParams(WRAP_CONTENT, 32.dp()))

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
            setOnClickListener { openStudyScreen(Prefs.isNewStudyScreenEnabled) }
        }

        val controlRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(S.clBg(ctx))
            setPadding(S.PD_16.dp(), S.SP_4.dp(), S.PD_16.dp(), SEG_HEADER_BOTTOM_DP.dp())
            addView(segContainer, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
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
        val contentColumn = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        contentColumn.addView(previewBox, LinearLayout.LayoutParams(MATCH_PARENT, 220.dp()))
        contentColumn.addView(binding.listContainer, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        root.addView(contentColumn, listIndex, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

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
                            startH = previewBox.height
                            pendingH = startH
                            pillBg.setColor(activePill)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val nextH = (startH + (ev.rawY - startY).toInt()).coerceIn((totalH * MIN_RATIO).toInt(), (totalH * MAX_RATIO).toInt())
                            pendingH = nextH
                            previewRatio = nextH.toFloat() / totalH
                            binding.listContainer.translationY = (nextH - startH).toFloat()
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            pillBg.setColor(idlePill)
                            binding.listContainer.translationY = 0f
                            if (pendingH != startH) {
                                previewBox.updateLayoutParams { height = pendingH }
                            }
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

        previewContainer = previewBox; modernHost = modernBox; classicPreviewHost = classicBox
        dividerBarView = dividerBar; segmentedBarView = segContainer; segmentedHeaderView = controlRow
        classicTab = classicButton; modernTab = modernButton; studyNowButton = studyBtn

        contentColumn.post {
            if (contentColumn.height > 0) {
                previewBox.updateLayoutParams { height = (contentColumn.height * previewRatio).toInt() }
            }
        }

        val bottomSafePx = BOTTOM_SAFE_PADDING_DP.dp()
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout() or ime())
            statusBarInsetPx = bars.top
            val cutoutTop = insets.getInsets(displayCutout()).top
            if (cutoutTop != cutoutTopPx) {
                cutoutTopPx = cutoutTop
                syncHostWindowBars()
            }
            view.updatePadding(left = bars.left, right = bars.right)
            listView.updatePadding(top = 0, bottom = bottomSafePx + bars.bottom)
            insets
        }

        updateModeToggleUi()
        refreshPreview()
        loadRealSampleCard()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat(STATE_PREVIEW_RATIO, previewRatio)
        outState.putInt(STATE_PREVIEW_HOST_ID, previewHostId)
    }

    override fun onResume() {
        super.onResume()
        updateModeToggleUi()
        applyModeVisibility()
        refreshPreview()
    }

    override fun onStop() { restoreHostWindowBars(true); super.onStop() }

    override fun onDestroyView() {
        restoreHostWindowBars(true)
        StudyScreenPreviewCache.releaseToCache()
        classicRootView = null
        lastNight = null
        modernTopBg = null
        previewContainer = null; modernHost = null; classicPreviewHost = null
        dividerBarView = null; segmentedBarView = null; segmentedHeaderView = null
        classicTab = null; modernTab = null; studyNowButton = null
        super.onDestroyView()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (!isAdded || key == null) return
        if (key.startsWith("classic_study_") || key.startsWith("modern_study_")) return
        applyModeVisibility(); refreshPreview()
    }

    /** Sync host window system bars with active preview's hideSystemBars/cutout setting. */
    internal fun syncHostWindowBars() {
        val w = activity?.window ?: return
        val cutoutTop = ViewCompat.getRootWindowInsets(w.decorView)?.getInsets(displayCutout())?.top ?: cutoutTopPx
        val (hideStatus, hideNav) =
            if (Prefs.isNewStudyScreenEnabled) {
                val mode = Prefs.hideSystemBars
                val wantStatus = mode == HideSystemBars.STATUS_BAR || mode == HideSystemBars.ALL
                (wantStatus && (Prefs.ignoreDisplayCutout || cutoutTop == 0)) to
                    (mode == HideSystemBars.NAVIGATION_BAR || mode == HideSystemBars.ALL)
            } else {
                false to false
            }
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
        if (fromModern && !Prefs.isNewStudyScreenEnabled) return
        previewContainer?.setBackgroundColor(color)
        val w = activity?.window ?: return
        WindowInsetsControllerCompat(w, w.decorView).let {
            if (savedLightBars == null) savedLightBars = it.isAppearanceLightStatusBars
            it.isAppearanceLightStatusBars = ColorUtils.calculateLuminance(color) > 0.5
        }
    }

    internal fun selectMode(useNew: Boolean) {
        if (Prefs.isNewStudyScreenEnabled == useNew) return
        Prefs.isNewStudyScreenEnabled = useNew
        NavigationDrawerActivity.enablePostShortcut(requireContext().applicationContext)
        updateModeToggleUi()
        applyModeVisibility()
        refreshPreview(modeSwitchOnly = true)
        loadAndApplyModeSettings(useNew)
    }

    private fun updateModeToggleUi() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val isNew = Prefs.isNewStudyScreenEnabled
        fun style(tab: TextView?, active: Boolean, titleRes: Int) {
            tab ?: return
            tab.isSelected = active
            tab.setText(titleRes)
            tab.setTextColor(if (active) S.clOnPriContainer(ctx) else S.clTx2(ctx))
            tab.background = if (active) GradientDrawable().apply { setColor(S.clPriSoft(ctx)); cornerRadius = (S.RD_16 - S.SP_4) * d } else null
        }
        style(classicTab, !isNew, CommonString.study_screen_classic_title)
        style(modernTab, isNew, CommonString.study_screen_modern_title)
    }

    private fun applyModeVisibility() {
        val isNew = Prefs.isNewStudyScreenEnabled
        findPreference<Preference>(getString(R.string.study_screen_category_key))?.isVisible = !isNew
        findPreference<Preference>(getString(R.string.reviewer_frame_style_key))?.let {
            it.parent?.isVisible = isNew
            it.isVisible = false
        }
        findPreference<Preference>(getString(R.string.reviewer_menu_settings_key))?.parent?.isVisible = isNew
        findPreference<Preference>(getString(R.string.show_answer_feedback_key))?.isVisible = isNew
        findPreference<Preference>(getString(R.string.answer_buttons_settings_key))?.isVisible = isNew
        val showTopbar = findPreference<SwitchPreferenceCompat>(getString(R.string.show_topbar_preference))?.isChecked ?: true
        findPreference<Preference>(getString(R.string.show_progress_preference))?.isEnabled = isNew || showTopbar
    }

    private fun loadRealSampleCard() {
        StudyScreenPreviewCache.syncColKey(CollectionHelper.getCollectionPath(requireContext()).absolutePath)
        launchCatchingTask {
            val loaded = runCatching {
                withCol {
                    val card = sched.card
                        ?: findCards("deck:current").firstOrNull()?.let { getCard(it) }
                        ?: findCards("").firstOrNull()?.let { getCard(it) }
                    val c = sched.counts()
                    StudyScreenPreviewCache.SamplePreviewData(
                        decks.current().name,
                        card?.question(this),
                        card?.answer(this),
                        Triple(c.new, c.lrn, c.rev),
                    )
                }
            }.getOrNull()
            if (loaded != null && isAdded) {
                val changed = loaded != StudyScreenPreviewCache.cachedSampleData
                StudyScreenPreviewCache.cachedSampleData = loaded
                previewDeckTitle = loaded.deckTitle.ifBlank { "AnkiDroid" }
                previewCardHtml = loaded.questionHtml
                previewCardAnswerHtml = loaded.answerHtml
                previewCounts = loaded.counts
                if (changed && !Prefs.isNewStudyScreenEnabled) refreshPreview()
            }
        }
    }

    private fun setHost(
        host: ViewGroup,
        active: Boolean,
    ) {
        host.visibility = if (active) View.VISIBLE else View.INVISIBLE
        host.importantForAccessibility =
            if (active) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        host.isEnabled = active
        host.isClickable = active
        host.isFocusable = active
        if (active) host.bringToFront()
    }

    private fun refreshPreview(modeSwitchOnly: Boolean = false) {
        val modernBox = modernHost ?: return
        val classicBox = classicPreviewHost ?: return
        if (!isAdded || childFragmentManager.isStateSaved) return
        val isNew = Prefs.isNewStudyScreenEnabled
        setHost(modernBox, isNew)
        setHost(classicBox, !isNew)
        StudyScreenPreviewCache.setPaused(isNew)
        if (isNew) {
            val cur = childFragmentManager.findFragmentByTag(TAG_PREVIEW_REVIEWER) as? ReviewerFragment
            if (cur == null || lastNight != Themes.isNightTheme) {
                lastNight = Themes.isNightTheme
                modernTopBg = null
                childFragmentManager.commitNow(allowStateLoss = true) {
                    replace(previewHostId, ReviewerFragment.newPreviewInstance(), TAG_PREVIEW_REVIEWER)
                }
            } else if (!modeSwitchOnly) {
                cur.applyPreviewSettings(showProgressState)
            }
            syncPreviewTopColor(modernTopBg ?: ThemeUtils.getThemeAttrColor(requireContext(), MaterialR.attr.colorSurfaceDim))
        } else {
            if (!modeSwitchOnly || classicRootView?.parent !== classicBox || lastNight != Themes.isNightTheme) {
                lastNight = Themes.isNightTheme
                inflateRealClassicLayout(classicBox)
            }
            val ctx = requireContext()
            val fs = PreferenceManager.getDefaultSharedPreferences(ctx).getString(getString(R.string.fullscreen_mode_preference), "0") ?: "0"
            syncPreviewTopColor(ThemeUtils.getThemeAttrColor(ctx, if (fs != "2") CommonR.attr.appBarColor else android.R.attr.colorBackground))
        }
        syncHostWindowBars()
    }

    /** Classic [Reviewer] is an Activity and cannot be embedded inside a Fragment; inflate its real XML layout directly. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun inflateRealClassicLayout(host: FrameLayout) {
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val fs = prefs.getString(getString(R.string.fullscreen_mode_preference), "0") ?: "0"
        val showTopbar = prefs.getBoolean(getString(R.string.show_topbar_preference), true)
        val showDeckTitle = prefs.getBoolean(getString(R.string.show_deck_title_key), false)
        val showEta = prefs.getBoolean(getString(R.string.show_eta_preference), false)
        val btnPos = prefs.getString(getString(R.string.answer_buttons_position_preference), "bottom") ?: "bottom"
        val centerVert = prefs.getBoolean(getString(R.string.center_vertically_preference), false)
        val bgColor = ThemeUtils.getThemeAttrColor(ctx, android.R.attr.colorBackground)

        val inflated =
            classicRootView?.takeIf { it.parent === host } ?: run {
                host.removeAllViews()
                classicShowingAnswer = false
                LayoutInflater.from(ctx).inflate(R.layout.activity_reviewer, host, false).apply {
                    setBackgroundColor(bgColor)
                    host.addView(this, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                }.also { classicRootView = it }
            }

        inflated.findViewById<View>(R.id.toolbar_container)?.apply {
            isVisible = fs != "2"
            updatePadding(top = if (fs == "0") statusBarInsetPx else 0)
        }
        inflated.findViewById<Toolbar>(R.id.toolbar)?.apply {
            navigationIcon = null
            title = if (showDeckTitle) previewDeckTitle else ""
            menu.clear()
            inflateMenu(R.menu.reviewer)
            ActionButtons().apply { setup(prefs); setCustomButtonsStatus(menu) }
            menu.findItem(R.id.action_mark_card)?.setIcon(R.drawable.ic_star_border_white)
            menu.findItem(R.id.action_flag)?.setIcon(Flag.NONE.drawableRes)
            menu.findItem(R.id.action_undo)?.setIcon(R.drawable.ic_undo_white)
        }
        inflated.findViewById<View>(R.id.top_bar)?.isVisible = showTopbar && fs != "2"
        listOf(
            R.id.new_number to previewCounts.first.toString(),
            R.id.learn_number to previewCounts.second.toString(),
            R.id.review_number to previewCounts.third.toString(),
        ).forEach { (id, txt) ->
            inflated.findViewById<TextView>(id)?.apply { isVisible = showProgressState; text = txt }
        }
        // Keep INVISIBLE (never GONE) so top_bar's match_parent icon bar stays anchored to card_time height
        inflated.findViewById<TextView>(R.id.card_time)?.apply {
            visibility = if (showEta) View.VISIBLE else View.INVISIBLE
            text = "00:18"
        }
        val showButtons = btnPos != "none" && fs != "2"
        val flipLayout = inflated.findViewById<View>(R.id.flashcard_layout_flip)
        val easeButtons = inflated.findViewById<View>(R.id.ease_buttons)
        inflated.findViewById<View>(R.id.bottom_area_layout)?.isVisible = showButtons
        flipLayout?.isVisible = !classicShowingAnswer
        easeButtons?.isVisible = classicShowingAnswer
        listOf(R.id.nextTime1 to "<1m", R.id.nextTime2 to "6m", R.id.nextTime3 to "10m", R.id.nextTime4 to "4d").forEach { (id, txt) ->
            inflated.findViewById<TextView>(id)?.apply { isVisible = showEstimatesState; text = txt }
        }
        listOf(R.id.flashcard, R.id.touch_layer, R.id.whiteboard).forEach { layerId ->
            inflated.findViewById<View>(layerId)?.updateLayoutParams<RelativeLayout.LayoutParams> {
                addRule(RelativeLayout.BELOW, R.id.mic_tool_bar_layer)
                if (showButtons) addRule(RelativeLayout.ABOVE, R.id.bottom_area_layout)
            }
        }
        val flashcardGroup = inflated.findViewById<ViewGroup>(R.id.flashcard)
        val webView =
            (flashcardGroup?.getChildAt(0) as? WebView)
                ?: StudyScreenPreviewCache.acquireWebView(ctx, bgColor).also { wv ->
                    flashcardGroup?.removeAllViews()
                    flashcardGroup?.addView(wv, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                }
        fun renderSide(showAnswer: Boolean) {
            classicShowingAnswer = showAnswer
            val body = (if (showAnswer) previewCardAnswerHtml ?: previewCardHtml else previewCardHtml)
                ?: "<div style='padding:24px;text-align:center'>AnkiDroid</div>"
            val wrapped = if (centerVert) "<div style='display:flex;align-items:center;justify-content:center;min-height:100%'>$body</div>" else body
            val html = stdHtml(ctx, nightMode = Themes.isNightTheme).replace("<div id=\"qa\" dir=\"auto\"></div>", "<div id=\"qa\" dir=\"auto\">$wrapped</div>")
            StudyScreenPreviewCache.loadHtmlIfChanged(webView, html)
        }
        renderSide(showAnswer = classicShowingAnswer)

        // Interactive preview toggle: Show Answer -> Answer buttons -> tap any button returns to Question without recording progress
        flipLayout?.setOnClickListener {
            flipLayout.isVisible = false
            easeButtons?.isVisible = true
            renderSide(showAnswer = true)
        }
        listOf(
            R.id.flashcard_layout_ease1,
            R.id.flashcard_layout_ease2,
            R.id.flashcard_layout_ease3,
            R.id.flashcard_layout_ease4,
        ).forEach { easeId ->
            inflated.findViewById<View>(easeId)?.setOnClickListener {
                easeButtons?.isVisible = false
                flipLayout?.isVisible = true
                renderSide(showAnswer = false)
            }
        }
    }

    private fun openStudyScreen(useNew: Boolean) {
        launchCatchingTask {
            val state = withCol { currentDeckStudyState() }
            val act = requireActivity()
            when {
                state.availability == StudyAvailability.CardsAvailable -> startActivity(Reviewer.getIntent(act, useNew))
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
        internal const val MODE_SHOW_PROGRESS = "study_show_progress"
        internal const val MODE_SHOW_AUDIO = "study_show_audio_play_buttons"
        internal const val MODE_SHOW_ESTIMATES = "study_show_estimates"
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
