// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.appcompat.widget.ThemeUtils
import androidx.appcompat.widget.Toolbar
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
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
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
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.study.currentDeckStudyState
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.themes.Themes
import kotlin.math.hypot

class ReviewerOptionsFragment :
    SettingsFragment(),
    PreferenceXmlSource {
    override val preferenceResource: Int = R.xml.preferences_reviewer
    override val analyticsScreenNameConstant: String = "prefs.studyScreen"

    internal var previewRatio: Float = DEFAULT_PREVIEW_RATIO
    internal var classicTab: TextView? = null
    internal var modernTab: TextView? = null
    internal var studyNowButton: TextView? = null
    internal var studyOverlayHost: FrameLayout? = null
    internal var dividerBarView: FrameLayout? = null
    internal var segmentedBarView: LinearLayout? = null
    internal var segmentedHeaderView: FrameLayout? = null
    internal var classicPreviewHost: FrameLayout? = null
    private var previewContainer: FrameLayout? = null
    private var modernHost: FragmentContainerView? = null
    private var previewHostId: Int = View.NO_ID
    private var statusBarInsetPx: Int = 0
    private var navBarInsetPx: Int = 0
    private var previewDeckTitle: String = "AnkiDroid"
    private var previewCardHtml: String? = null
    private var previewCardAnswerHtml: String? = null
    private var previewCounts: Triple<Int, Int, Int> = Triple(12, 3, 24)
    private var showProgressState: Boolean = true
    private var showEstimatesState: Boolean = true
    private var savedCutoutMode: Int? = null

    override fun initSubscreen() {
        val cutout = requirePreference<SwitchPreferenceCompat>(R.string.ignore_display_cutout_key).apply {
            isEnabled = Prefs.hideSystemBars != HideSystemBars.NONE
        }
        requirePreference<ListPreference>(R.string.hide_system_bars_key).setOnPreferenceChangeListener { v ->
            cutout.isEnabled = v != getString(HideSystemBars.NONE.entryResId)
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_estimates_preference).apply {
            launchCatchingTask { showEstimatesState = CollectionPreferences.getShowIntervalOnButtons(); isChecked = showEstimatesState; refreshPreview() }
            setOnPreferenceChangeListener { v -> showEstimatesState = v; launchCatchingTask { CollectionPreferences.setShowIntervalsOnButtons(v) }; refreshPreview() }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_audio_play_buttons_key).apply {
            title = CollectionManager.TR.preferencesShowPlayButtonsOnCardsWith()
            launchCatchingTask { isChecked = !CollectionPreferences.getHidePlayAudioButtons() }
            setOnPreferenceChangeListener { v -> launchCatchingTask { CollectionPreferences.setHideAudioPlayButtons(!v) }; refreshPreview() }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_progress_preference).apply {
            title = CollectionManager.TR.preferencesShowRemainingCardCount()
            launchCatchingTask { showProgressState = CollectionPreferences.getShowRemainingDueCounts(); isChecked = showProgressState; refreshPreview() }
            setOnPreferenceChangeListener { v -> showProgressState = v; launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(v) }; refreshPreview() }
        }
        requirePreference<PreferenceCategory>(R.string.pref_review_category_key).title = CollectionManager.TR.preferencesReview()
        applyModeVisibility()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        savedInstanceState?.let {
            previewRatio = it.getFloat(STATE_PREVIEW_RATIO, DEFAULT_PREVIEW_RATIO).coerceIn(MIN_RATIO, MAX_RATIO)
            previewHostId = it.getInt(STATE_PREVIEW_HOST_ID, View.NO_ID)
        }
        if (previewHostId == View.NO_ID) previewHostId = View.generateViewId()

        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun Int.dp() = (this * d + 0.5f).toInt()
        val isDark = ColorUtils.calculateLuminance(S.clBg(ctx)) < 0.35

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
        listView.clipToPadding = true
        listView.clipChildren = true
        listView.overScrollMode = View.OVER_SCROLL_NEVER
        listView.updatePadding(top = 0)

        val root = binding.root
        val previewBox = FrameLayout(ctx).apply { clipChildren = true }
        val modernBox = FragmentContainerView(ctx).apply { id = previewHostId }
        val classicBox = FrameLayout(ctx).apply { isVisible = false }
        previewBox.addView(modernBox, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        previewBox.addView(classicBox, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // Distinct 16dp tonal divider band with top/bottom hairlines and centered drag handle pill
        val bandColor = ColorUtils.blendARGB(S.clBg(ctx), S.clLn(ctx), if (isDark) 0.28f else 0.42f)
        val idlePill = ColorUtils.setAlphaComponent(S.clTx2(ctx), 0x73)
        val activePill = S.clPri(ctx)
        val pillBg = GradientDrawable().apply { setColor(idlePill); cornerRadius = 2.dp().toFloat() }
        val dividerBar = FrameLayout(ctx).apply {
            setBackgroundColor(bandColor)
            val hairlineH = S.bd05Px(ctx)
            addView(View(ctx).apply { setBackgroundColor(S.clLn(ctx)) }, FrameLayout.LayoutParams(MATCH_PARENT, hairlineH, Gravity.TOP))
            addView(View(ctx).apply { setBackgroundColor(S.clLn(ctx)) }, FrameLayout.LayoutParams(MATCH_PARENT, hairlineH, Gravity.BOTTOM))
            addView(View(ctx).apply { background = pillBg }, FrameLayout.LayoutParams(40.dp(), 4.dp(), Gravity.CENTER))
        }

        // Bottom pane with rounded top corners and opaque fixed toggle bar so scrolled cards clip cleanly below it
        val existingListRoot = binding.listContainer.getChildAt(0)
        binding.listContainer.removeView(existingListRoot)
        (existingListRoot as? ViewGroup)?.apply {
            clipChildren = true
            clipToPadding = true
        }
        val bottomWrapper = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            clipChildren = true
            clipToPadding = true
            clipToOutline = true
            val topR = S.RD_16.dp().toFloat()
            background = GradientDrawable().apply {
                setColor(S.clBg(ctx))
                cornerRadii = floatArrayOf(topR, topR, topR, topR, 0f, 0f, 0f, 0f)
            }
        }
        val segContainer = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(4.dp(), 4.dp(), 4.dp(), 4.dp())
            background = GradientDrawable().apply {
                setColor(S.clCard2(ctx)); cornerRadius = S.RD_16.dp().toFloat(); setStroke(S.bd05Px(ctx), S.clLn(ctx))
            }
        }
        fun makeTab(titleRes: Int, useNew: Boolean) = TextView(ctx).apply {
            setText(titleRes); gravity = Gravity.CENTER; setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = S.semiboldTypeface(); setOnClickListener { selectMode(useNew) }
        }
        val classicButton = makeTab(CommonString.study_screen_classic_title, false)
        val modernButton = makeTab(CommonString.study_screen_modern_title, true)
        segContainer.addView(classicButton, LinearLayout.LayoutParams(0, 36.dp(), 1f))
        segContainer.addView(modernButton, LinearLayout.LayoutParams(0, 36.dp(), 1f))
        val segHeader = FrameLayout(ctx).apply {
            setBackgroundColor(S.clBg(ctx))
            setPadding(S.PD_16.dp(), S.SP_8.dp(), S.PD_16.dp(), SEG_HEADER_BOTTOM_DP.dp())
            elevation = 0f
            addView(segContainer, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        bottomWrapper.addView(segHeader, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        bottomWrapper.addView(View(ctx).apply { setBackgroundColor(S.clLn(ctx)) }, LinearLayout.LayoutParams(MATCH_PARENT, S.bd05Px(ctx)))
        bottomWrapper.addView(existingListRoot, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        binding.listContainer.addView(bottomWrapper, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // Full-screen overlay host inside binding.root so studyBtn drags seamlessly across upper + lower panes
        val listIndex = root.indexOfChild(binding.listContainer)
        root.removeView(binding.listContainer)
        val contentColumn = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bandColor)
        }
        contentColumn.addView(previewBox, LinearLayout.LayoutParams(MATCH_PARENT, 220.dp()))
        contentColumn.addView(dividerBar, LinearLayout.LayoutParams(MATCH_PARENT, DIVIDER_HEIGHT_DP.dp()))
        contentColumn.addView(binding.listContainer, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        val overlayHost = FrameLayout(ctx).apply { clipChildren = true }
        overlayHost.addView(contentColumn, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val pillFill = if (isDark) 0xFF3B82F6.toInt() else 0xFF2F6FED.toInt()
        val studyBtn = TextView(ctx).apply {
            setText(CommonString.study_screen_study_now)
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = S.semiboldTypeface()
            setPadding(14.dp(), 0, 14.dp(), 0)
            background = GradientDrawable().apply {
                setColor(pillFill)
                cornerRadius = S.RD_FULL.dp().toFloat()
                setStroke(1.dp().coerceAtLeast(1), 0x33FFFFFF)
            }
            elevation = 6.dp().toFloat()
            setOnClickListener { openStudyScreen(Prefs.isNewStudyScreenEnabled) }
        }
        attachDraggableStudyButton(studyBtn, overlayHost, d)
        overlayHost.addView(studyBtn, FrameLayout.LayoutParams(WRAP_CONTENT, 34.dp(), Gravity.TOP or Gravity.START))
        root.addView(overlayHost, listIndex, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        @SuppressLint("ClickableViewAccessibility")
        dividerBar.setOnTouchListener(
            object : View.OnTouchListener {
                var startY = 0f
                var startH = 0

                override fun onTouch(v: View, ev: MotionEvent): Boolean {
                    val totalH = contentColumn.height
                    if (totalH <= 0) return false
                    return when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> { startY = ev.rawY; startH = previewBox.height; pillBg.setColor(activePill); true }
                        MotionEvent.ACTION_MOVE -> {
                            val nextH = (startH + (ev.rawY - startY).toInt()).coerceIn((totalH * MIN_RATIO).toInt(), (totalH * MAX_RATIO).toInt())
                            previewRatio = nextH.toFloat() / totalH
                            previewBox.updateLayoutParams { height = nextH }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pillBg.setColor(idlePill); true }
                        else -> false
                    }
                }
            },
        )

        val touchExpandPx = DIVIDER_TOUCH_EXPAND_DP.dp()
        contentColumn.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val r = Rect().also { dividerBar.getHitRect(it) }
            r.top -= touchExpandPx; r.bottom += touchExpandPx
            contentColumn.touchDelegate = TouchDelegate(r, dividerBar)
            applySavedStudyButtonPosition(studyBtn, overlayHost, d)
        }
        overlayHost.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applySavedStudyButtonPosition(studyBtn, overlayHost, d)
        }

        previewContainer = previewBox; modernHost = modernBox; classicPreviewHost = classicBox
        dividerBarView = dividerBar; segmentedBarView = segContainer; segmentedHeaderView = segHeader
        classicTab = classicButton; modernTab = modernButton; studyNowButton = studyBtn; studyOverlayHost = overlayHost

        contentColumn.post {
            if (contentColumn.height > 0) {
                previewBox.updateLayoutParams { height = (contentColumn.height * previewRatio).toInt() }
            }
        }

        val bottomSafePx = BOTTOM_SAFE_PADDING_DP.dp()
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout() or ime())
            statusBarInsetPx = bars.top
            navBarInsetPx = bars.bottom
            view.updatePadding(left = bars.left, right = bars.right)
            listView.updatePadding(top = 0, bottom = bottomSafePx + bars.bottom)
            applySavedStudyButtonPosition(studyBtn, overlayHost, d)
            insets
        }

        updateModeToggleUi()
        applyPreviewWindowBars()
        refreshPreview()
        loadRealSampleCard()
    }

    private fun studyBtnBounds(v: View, b: FrameLayout, m: Float): FloatArray {
        val maxX = (b.width - v.width - m).coerceAtLeast(m)
        val minY = (statusBarInsetPx + m).coerceAtMost((b.height - v.height - m).coerceAtLeast(0f))
        val maxY = (b.height - navBarInsetPx - v.height - m).coerceAtLeast(minY)
        return floatArrayOf(m, maxX, minY, maxY)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDraggableStudyButton(btn: TextView, bounds: FrameLayout, density: Float) {
        val slop = ViewConfiguration.get(btn.context).scaledTouchSlop.toFloat()
        val m = STUDY_BTN_MARGIN_DP * density + 0.5f
        var downX = 0f; var downY = 0f; var startX = 0f; var startY = 0f; var dragging = false
        btn.setOnTouchListener { v, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.parent?.requestDisallowInterceptTouchEvent(true)
                    downX = ev.rawX; downY = ev.rawY; startX = v.x; startY = v.y; dragging = false; true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX; val dy = ev.rawY - downY
                    if (!dragging && hypot(dx, dy) > slop) dragging = true
                    if (dragging) {
                        val b = studyBtnBounds(v, bounds, m)
                        v.x = (startX + dx).coerceIn(b[0], b[1])
                        v.y = (startY + dy).coerceIn(b[2], b[3])
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.parent?.requestDisallowInterceptTouchEvent(false)
                    if (!dragging && ev.actionMasked == MotionEvent.ACTION_UP) {
                        v.performClick()
                    } else if (dragging) {
                        val b = studyBtnBounds(v, bounds, m)
                        PreferenceManager.getDefaultSharedPreferences(v.context).edit {
                            putFloat(PREF_STUDY_BTN_X_V2, ((v.x - b[0]) / (b[1] - b[0]).coerceAtLeast(1f)).coerceIn(0f, 1f))
                            putFloat(PREF_STUDY_BTN_Y_V2, ((v.y - b[2]) / (b[3] - b[2]).coerceAtLeast(1f)).coerceIn(0f, 1f))
                            remove(PREF_STUDY_BTN_X)
                            remove(PREF_STUDY_BTN_Y)
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    internal fun applySavedStudyButtonPosition(btn: TextView, bounds: FrameLayout, density: Float) {
        if (bounds.width <= 0 || bounds.height <= 0 || btn.width <= 0 || btn.height <= 0) return
        val prefs = PreferenceManager.getDefaultSharedPreferences(btn.context)
        val m = STUDY_BTN_MARGIN_DP * density + 0.5f
        val b = studyBtnBounds(btn, bounds, m)
        if (prefs.contains(PREF_STUDY_BTN_X_V2) && prefs.contains(PREF_STUDY_BTN_Y_V2)) {
            btn.x = b[0] + (b[1] - b[0]) * prefs.getFloat(PREF_STUDY_BTN_X_V2, 1f).coerceIn(0f, 1f)
            btn.y = b[2] + (b[3] - b[2]) * prefs.getFloat(PREF_STUDY_BTN_Y_V2, 0.5f).coerceIn(0f, 1f)
        } else {
            // Default position (including migration from legacy v1 keys): right side of divider row above toggle bar
            val divider = dividerBarView
            val targetY =
                if (divider != null && divider.height > 0) {
                    divider.y + (divider.height - btn.height) / 2f
                } else {
                    bounds.height * previewRatio
                }
            btn.x = b[1]
            btn.y = targetY.coerceIn(b[2], b[3])
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat(STATE_PREVIEW_RATIO, previewRatio)
        outState.putInt(STATE_PREVIEW_HOST_ID, previewHostId)
    }

    override fun onResume() {
        super.onResume()
        updateModeToggleUi(); applyModeVisibility(); applyPreviewWindowBars(); refreshPreview()
    }

    override fun onStop() { restoreHostWindowBars(); super.onStop() }

    override fun onDestroyView() {
        restoreHostWindowBars()
        previewContainer = null; modernHost = null; classicPreviewHost = null
        dividerBarView = null; segmentedBarView = null; segmentedHeaderView = null
        classicTab = null; modernTab = null; studyNowButton = null; studyOverlayHost = null
        super.onDestroyView()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (!isAdded || key == PREF_STUDY_BTN_X || key == PREF_STUDY_BTN_Y || key == PREF_STUDY_BTN_X_V2 || key == PREF_STUDY_BTN_Y_V2) return
        applyModeVisibility(); applyPreviewWindowBars(); refreshPreview()
    }

    private fun applyPreviewWindowBars() {
        val window = activity?.window ?: return
        val ctrl = WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val sb = WindowInsetsCompat.Type.statusBars()
        val nb = WindowInsetsCompat.Type.navigationBars()
        val all = WindowInsetsCompat.Type.systemBars()
        if (Prefs.isNewStudyScreenEnabled) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val attrs = window.attributes
                if (savedCutoutMode == null) savedCutoutMode = attrs.layoutInDisplayCutoutMode
                attrs.layoutInDisplayCutoutMode =
                    if (Prefs.hideSystemBars != HideSystemBars.NONE && Prefs.ignoreDisplayCutout) {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    } else {
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                    }
                window.attributes = attrs
            }
            when (Prefs.hideSystemBars) {
                HideSystemBars.NONE -> ctrl.show(all)
                HideSystemBars.STATUS_BAR -> { ctrl.show(nb); ctrl.hide(sb) }
                HideSystemBars.NAVIGATION_BAR -> { ctrl.show(sb); ctrl.hide(nb) }
                HideSystemBars.ALL -> ctrl.hide(all)
            }
        } else {
            val fs = PreferenceManager.getDefaultSharedPreferences(requireContext()).getString(getString(R.string.fullscreen_mode_preference), "0")
            when (fs) {
                "1" -> { ctrl.show(nb); ctrl.hide(sb) }
                "2" -> ctrl.hide(all)
                else -> ctrl.show(all)
            }
        }
        view?.let { ViewCompat.requestApplyInsets(it) }
    }

    private fun restoreHostWindowBars() {
        val window = activity?.window ?: return
        WindowInsetsControllerCompat(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            savedCutoutMode?.let { mode ->
                window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = mode }
            }
            savedCutoutMode = null
        }
    }

    internal fun selectMode(useNew: Boolean) {
        if (Prefs.isNewStudyScreenEnabled != useNew) {
            Prefs.isNewStudyScreenEnabled = useNew
            NavigationDrawerActivity.enablePostShortcut(requireContext().applicationContext)
        }
        updateModeToggleUi(); applyModeVisibility(); applyPreviewWindowBars(); refreshPreview()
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
            tab.background = if (active) GradientDrawable().apply { setColor(S.clPriSoft(ctx)); cornerRadius = 12 * d } else null
        }
        style(classicTab, !isNew, CommonString.study_screen_classic_title)
        style(modernTab, isNew, CommonString.study_screen_modern_title)
    }

    private fun applyModeVisibility() {
        val isNew = Prefs.isNewStudyScreenEnabled
        findPreference<Preference>(getString(R.string.study_screen_category_key))?.isVisible = !isNew
        findPreference<Preference>(getString(R.string.reviewer_frame_style_key))?.parent?.isVisible = isNew
        findPreference<Preference>(getString(R.string.reviewer_menu_settings_key))?.parent?.isVisible = isNew
        findPreference<Preference>(getString(R.string.show_answer_feedback_key))?.isVisible = isNew
        findPreference<Preference>(getString(R.string.answer_buttons_settings_key))?.isVisible = isNew
        val showTopbar = findPreference<SwitchPreferenceCompat>(getString(R.string.show_topbar_preference))?.isChecked ?: true
        findPreference<Preference>(getString(R.string.show_progress_preference))?.isEnabled = isNew || showTopbar
    }

    private fun loadRealSampleCard() {
        launchCatchingTask {
            val loaded = runCatching {
                withCol {
                    val card = sched.card
                        ?: findCards("deck:current").firstOrNull()?.let { getCard(it) }
                        ?: findCards("").firstOrNull()?.let { getCard(it) }
                    val c = sched.counts()
                    SamplePreviewData(decks.current().name, card?.question(this), card?.answer(this), Triple(c.new, c.lrn, c.rev))
                }
            }.getOrNull()
            if (loaded != null && isAdded) {
                previewDeckTitle = loaded.deckTitle.ifBlank { "AnkiDroid" }
                previewCardHtml = loaded.questionHtml
                previewCardAnswerHtml = loaded.answerHtml
                previewCounts = loaded.counts
                if (!Prefs.isNewStudyScreenEnabled) refreshPreview()
            }
        }
    }

    private fun refreshPreview() {
        val modernBox = modernHost ?: return
        val classicBox = classicPreviewHost ?: return
        if (!isAdded || childFragmentManager.isStateSaved) return
        if (Prefs.isNewStudyScreenEnabled) {
            classicBox.removeAllViews(); classicBox.isVisible = false; modernBox.isVisible = true
            childFragmentManager.commitNow(allowStateLoss = true) {
                replace(previewHostId, ReviewerFragment.newPreviewInstance(), TAG_PREVIEW_REVIEWER)
            }
        } else {
            childFragmentManager.findFragmentByTag(TAG_PREVIEW_REVIEWER)?.let {
                childFragmentManager.commitNow(allowStateLoss = true) { remove(it) }
            }
            modernBox.isVisible = false; classicBox.isVisible = true
            inflateRealClassicLayout(classicBox)
        }
    }

    /** Classic [Reviewer] is an Activity and cannot be embedded inside a Fragment; inflate its real XML layout directly. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun inflateRealClassicLayout(host: FrameLayout) {
        val ctx = context ?: return
        host.removeAllViews()
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val fs = prefs.getString(getString(R.string.fullscreen_mode_preference), "0") ?: "0"
        val showTopbar = prefs.getBoolean(getString(R.string.show_topbar_preference), true)
        val showDeckTitle = prefs.getBoolean(getString(R.string.show_deck_title_key), false)
        val showEta = prefs.getBoolean(getString(R.string.show_eta_preference), false)
        val btnPos = prefs.getString(getString(R.string.answer_buttons_position_preference), "bottom") ?: "bottom"
        val centerVert = prefs.getBoolean(getString(R.string.center_vertically_preference), false)

        val inflated = LayoutInflater.from(ctx).inflate(R.layout.activity_reviewer, host, false).apply {
            setBackgroundColor(ThemeUtils.getThemeAttrColor(ctx, android.R.attr.colorBackground))
        }
        host.addView(inflated, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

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
        flipLayout?.isVisible = true
        easeButtons?.isVisible = false
        listOf(R.id.nextTime1 to "<1m", R.id.nextTime2 to "6m", R.id.nextTime3 to "10m", R.id.nextTime4 to "4d").forEach { (id, txt) ->
            inflated.findViewById<TextView>(id)?.apply { isVisible = showEstimatesState; text = txt }
        }
        listOf(R.id.flashcard, R.id.touch_layer, R.id.whiteboard).forEach { layerId ->
            inflated.findViewById<View>(layerId)?.updateLayoutParams<RelativeLayout.LayoutParams> {
                addRule(RelativeLayout.BELOW, R.id.mic_tool_bar_layer)
                if (showButtons) addRule(RelativeLayout.ABOVE, R.id.bottom_area_layout)
            }
        }
        val webView =
            WebView(ctx).apply {
                isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
                settings.javaScriptEnabled = true; settings.domStorageEnabled = true
                setBackgroundColor(ThemeUtils.getThemeAttrColor(ctx, android.R.attr.colorBackground))
            }
        fun renderSide(showAnswer: Boolean) {
            val body = (if (showAnswer) previewCardAnswerHtml ?: previewCardHtml else previewCardHtml)
                ?: "<div style='padding:24px;text-align:center'>AnkiDroid</div>"
            val wrapped = if (centerVert) "<div style='display:flex;align-items:center;justify-content:center;min-height:100%'>$body</div>" else body
            val html = stdHtml(ctx, nightMode = Themes.isNightTheme).replace("<div id=\"qa\" dir=\"auto\"></div>", "<div id=\"qa\" dir=\"auto\">$wrapped</div>")
            webView.loadDataWithBaseURL("https://appassets.androidplatform.net/", html, "text/html", "utf-8", null)
        }
        inflated.findViewById<ViewGroup>(R.id.flashcard)?.addView(webView, ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        renderSide(showAnswer = false)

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

    private data class SamplePreviewData(
        val deckTitle: String,
        val questionHtml: String?,
        val answerHtml: String?,
        val counts: Triple<Int, Int, Int>,
    )

    companion object {
        private const val STATE_PREVIEW_RATIO = "previewRatio"
        private const val STATE_PREVIEW_HOST_ID = "previewHostId"
        private const val TAG_PREVIEW_REVIEWER = "preview_reviewer_fragment"
        internal const val PREF_STUDY_BTN_X = "study_now_btn_x_ratio"
        internal const val PREF_STUDY_BTN_Y = "study_now_btn_y_ratio"
        internal const val PREF_STUDY_BTN_X_V2 = "study_now_btn_x_ratio_v2"
        internal const val PREF_STUDY_BTN_Y_V2 = "study_now_btn_y_ratio_v2"
        internal const val DIVIDER_HEIGHT_DP = 16
        internal const val SEG_HEADER_BOTTOM_DP = 4
        internal const val FIRST_CAT_TOP_DP = 4
        internal const val CATEGORY_GAP_DP = 8
        internal const val CATEGORY_BOTTOM_DP = 8
        private const val DIVIDER_TOUCH_EXPAND_DP = 6
        private const val STUDY_BTN_MARGIN_DP = 12
        private const val DEFAULT_PREVIEW_RATIO = 0.42f
        private const val MIN_RATIO = 0.30f
        private const val MAX_RATIO = 0.68f
    }
}
