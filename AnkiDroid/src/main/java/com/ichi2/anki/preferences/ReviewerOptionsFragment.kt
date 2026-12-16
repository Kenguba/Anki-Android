// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat.Type.displayCutout
import androidx.core.view.WindowInsetsCompat.Type.ime
import androidx.core.view.WindowInsetsCompat.Type.systemBars
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import com.google.android.material.card.MaterialCardView
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.NavigationDrawerActivity
import com.ichi2.anki.R
import com.ichi2.anki.Reviewer
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.libanki.sched.Counts
import com.ichi2.anki.previewer.setFrameStyle
import com.ichi2.anki.previewer.stdHtml
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.FrameStyle
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.settings.enums.ToolbarPosition
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.study.currentDeckStudyState
import com.ichi2.anki.ui.windows.reviewer.StudyCounts
import com.ichi2.anki.ui.windows.reviewer.StudyCountsView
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
    internal var backButton: ImageButton? = null
    private var previewContainer: FrameLayout? = null
    private var previewStage: LinearLayout? = null
    private var dividerPill: View? = null
    private var statusBarInsetPx: Int = 0
    private var previewDeckTitle: String = "AnkiDroid"
    private var previewCardHtml: String? = null
    private var showProgressState: Boolean = true
    private var showEstimatesState: Boolean = true
    private var showAudioButtonsState: Boolean = true

    override fun initSubscreen() {
        val ignoreDisplayCutout =
            requirePreference<SwitchPreferenceCompat>(R.string.ignore_display_cutout_key).apply {
                isEnabled = Prefs.hideSystemBars != HideSystemBars.NONE
            }
        requirePreference<ListPreference>(R.string.hide_system_bars_key).setOnPreferenceChangeListener { value ->
            ignoreDisplayCutout.isEnabled = value != getString(HideSystemBars.NONE.entryResId)
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_estimates_preference).apply {
            launchCatchingTask {
                showEstimatesState = CollectionPreferences.getShowIntervalOnButtons()
                isChecked = showEstimatesState
                refreshPreview()
            }
            setOnPreferenceChangeListener { newValue ->
                showEstimatesState = newValue
                launchCatchingTask { CollectionPreferences.setShowIntervalsOnButtons(newValue) }
                refreshPreview()
            }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_audio_play_buttons_key).apply {
            title = CollectionManager.TR.preferencesShowPlayButtonsOnCardsWith()
            launchCatchingTask {
                showAudioButtonsState = !CollectionPreferences.getHidePlayAudioButtons()
                isChecked = showAudioButtonsState
                refreshPreview()
            }
            setOnPreferenceChangeListener { newValue ->
                showAudioButtonsState = newValue
                launchCatchingTask { CollectionPreferences.setHideAudioPlayButtons(!newValue) }
                refreshPreview()
            }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_progress_preference).apply {
            title = CollectionManager.TR.preferencesShowRemainingCardCount()
            launchCatchingTask {
                showProgressState = CollectionPreferences.getShowRemainingDueCounts()
                isChecked = showProgressState
                refreshPreview()
            }
            setOnPreferenceChangeListener { newValue ->
                showProgressState = newValue
                launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(newValue) }
                refreshPreview()
            }
        }
        requirePreference<PreferenceCategory>(R.string.pref_review_category_key).title =
            CollectionManager.TR.preferencesReview()
        applyModeVisibility()
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        if (savedInstanceState != null) {
            previewRatio = savedInstanceState.getFloat(STATE_PREVIEW_RATIO, DEFAULT_PREVIEW_RATIO).coerceIn(MIN_RATIO, MAX_RATIO)
        }
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun Int.dp() = (this * d + 0.5f).toInt()

        // 1. Remove top title bar (0 height)
        binding.myTopAppBar.isVisible = false

        val root = binding.root
        val previewBox =
            FrameLayout(ctx).apply {
                setBackgroundColor(ShareStyleTokens.clBg(ctx))
                clipChildren = true
            }
        val stage =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
        previewBox.addView(stage, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // Floating top-left circular back button
        val backBtn =
            ImageButton(ctx).apply {
                val tv = TypedValue()
                ctx.theme.resolveAttribute(androidx.appcompat.R.attr.homeAsUpIndicator, tv, true)
                if (tv.resourceId != 0) setImageResource(tv.resourceId)
                imageTintList = ColorStateList.valueOf(ShareStyleTokens.clTx(ctx))
                contentDescription = getString(androidx.appcompat.R.string.abc_action_bar_up_description)
                background =
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(ShareStyleTokens.clCard(ctx))
                        setStroke(ShareStyleTokens.bd05Px(ctx), ShareStyleTokens.clLn(ctx))
                    }
                elevation = 3.dp().toFloat()
                setOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
            }
        previewBox.addView(
            backBtn,
            FrameLayout.LayoutParams(40.dp(), 40.dp(), Gravity.TOP or Gravity.START).apply {
                marginStart = 12.dp()
                topMargin = 8.dp()
            },
        )

        // Floating bottom-right "立即学习" pill button
        val studyBtn =
            TextView(ctx).apply {
                setText(CommonString.study_screen_study_now)
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = ShareStyleTokens.semiboldTypeface()
                setPadding(14.dp(), 0, 14.dp(), 0)
                background =
                    GradientDrawable().apply {
                        setColor(ShareStyleTokens.clPri(ctx))
                        cornerRadius = ShareStyleTokens.RD_FULL.dp().toFloat()
                    }
                elevation = 4.dp().toFloat()
                setOnClickListener { openStudyScreen(Prefs.isNewStudyScreenEnabled) }
            }
        previewBox.addView(
            studyBtn,
            FrameLayout.LayoutParams(WRAP_CONTENT, 36.dp(), Gravity.BOTTOM or Gravity.END).apply {
                marginEnd = 12.dp()
                bottomMargin = 10.dp()
            },
        )

        // 2. Draggable divider bar (30% - 68%, pill changes color while dragging)
        val idlePillColor = ShareStyleTokens.clLn(ctx)
        val activePillColor = ShareStyleTokens.clPri(ctx)
        val pillDrawable =
            GradientDrawable().apply {
                setColor(idlePillColor)
                cornerRadius = 2.dp().toFloat()
            }
        val pill = View(ctx).apply { background = pillDrawable }
        val dividerBar =
            FrameLayout(ctx).apply {
                setBackgroundColor(ShareStyleTokens.clBg(ctx))
                addView(pill, FrameLayout.LayoutParams(40.dp(), 4.dp(), Gravity.CENTER))
                var startY = 0f
                var startH = 0
                @SuppressLint("ClickableViewAccessibility")
                setOnTouchListener { _, event ->
                    val totalH = root.height
                    if (totalH <= 0) return@setOnTouchListener false
                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            startY = event.rawY
                            startH = previewBox.height
                            pillDrawable.setColor(activePillColor)
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            val minH = (totalH * MIN_RATIO).toInt()
                            val maxH = (totalH * MAX_RATIO).toInt()
                            val nextH = (startH + (event.rawY - startY).toInt()).coerceIn(minH, maxH)
                            previewRatio = nextH.toFloat() / totalH.toFloat()
                            previewBox.updateLayoutParams { height = nextH }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            pillDrawable.setColor(idlePillColor)
                            true
                        }
                        else -> false
                    }
                }
            }

        // Insert preview + divider above listContainer
        val listIndex = root.indexOfChild(binding.listContainer)
        root.addView(previewBox, listIndex, LinearLayout.LayoutParams(MATCH_PARENT, 220.dp()))
        root.addView(dividerBar, listIndex + 1, LinearLayout.LayoutParams(MATCH_PARENT, 22.dp()))

        // 3. Direct Classic / Modern toggle pinned at top of bottom pane
        val existingListRoot = binding.listContainer.getChildAt(0)
        binding.listContainer.removeView(existingListRoot)
        val bottomWrapper =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
            }
        val segContainer =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(4.dp(), 4.dp(), 4.dp(), 4.dp())
                background =
                    GradientDrawable().apply {
                        setColor(ShareStyleTokens.clCard2(ctx))
                        cornerRadius = ShareStyleTokens.RD_16.dp().toFloat()
                        setStroke(ShareStyleTokens.bd05Px(ctx), ShareStyleTokens.clLn(ctx))
                    }
            }
        fun makeTab(titleRes: Int, useNew: Boolean) =
            TextView(ctx).apply {
                setText(titleRes)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = ShareStyleTokens.semiboldTypeface()
                setOnClickListener { selectMode(useNew) }
            }
        val classicButton = makeTab(CommonString.study_screen_classic_title, false)
        val modernButton = makeTab(CommonString.study_screen_modern_title, true)
        segContainer.addView(classicButton, LinearLayout.LayoutParams(0, 36.dp(), 1f))
        segContainer.addView(modernButton, LinearLayout.LayoutParams(0, 36.dp(), 1f))
        bottomWrapper.addView(
            segContainer,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                marginStart = ShareStyleTokens.PD_16.dp()
                marginEnd = ShareStyleTokens.PD_16.dp()
                topMargin = ShareStyleTokens.SP_4.dp()
                bottomMargin = ShareStyleTokens.SP_8.dp()
            },
        )
        bottomWrapper.addView(existingListRoot, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        binding.listContainer.addView(bottomWrapper, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        previewContainer = previewBox
        previewStage = stage
        dividerPill = pill
        classicTab = classicButton
        modernTab = modernButton
        studyNowButton = studyBtn
        backButton = backBtn

        root.post {
            if (root.height > 0) {
                previewBox.updateLayoutParams { height = (root.height * previewRatio).toInt() }
            }
        }

        val bottomSafePaddingPx = BOTTOM_SAFE_PADDING_DP.dp()
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout() or ime())
            statusBarInsetPx = bars.top
            view.updatePadding(left = bars.left, right = bars.right)
            backBtn.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = bars.top + 8.dp() }
            stage.updatePadding(top = bars.top + 4.dp())
            listView.updatePadding(bottom = bottomSafePaddingPx + bars.bottom)
            insets
        }

        updateModeToggleUi()
        refreshPreview()
        loadRealSampleCard()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat(STATE_PREVIEW_RATIO, previewRatio)
    }

    override fun onResume() {
        super.onResume()
        updateModeToggleUi()
        applyModeVisibility()
        refreshPreview()
    }

    override fun onDestroyView() {
        previewContainer = null
        previewStage = null
        dividerPill = null
        classicTab = null
        modernTab = null
        studyNowButton = null
        backButton = null
        super.onDestroyView()
    }

    override fun onSharedPreferenceChanged(
        sharedPreferences: SharedPreferences,
        key: String?,
    ) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (!isAdded) return
        applyModeVisibility()
        refreshPreview()
    }

    internal fun selectMode(useNew: Boolean) {
        if (Prefs.isNewStudyScreenEnabled != useNew) {
            Prefs.isNewStudyScreenEnabled = useNew
            NavigationDrawerActivity.enablePostShortcut(requireContext().applicationContext)
        }
        updateModeToggleUi()
        applyModeVisibility()
        refreshPreview()
    }

    private fun updateModeToggleUi() {
        val ctx = context ?: return
        val d = resources.displayMetrics.density
        val isNew = Prefs.isNewStudyScreenEnabled
        val badge = getString(CommonString.study_screen_current_default)
        fun style(tab: TextView?, active: Boolean, titleRes: Int) {
            tab ?: return
            tab.isSelected = active
            tab.text = if (active) "${getString(titleRes)} · $badge" else getString(titleRes)
            tab.setTextColor(if (active) ShareStyleTokens.clOnPriContainer(ctx) else ShareStyleTokens.clTx2(ctx))
            tab.background =
                if (active) {
                    GradientDrawable().apply {
                        setColor(ShareStyleTokens.clPriSoft(ctx))
                        cornerRadius = (12 * d)
                    }
                } else {
                    null
                }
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
            val loaded =
                runCatching {
                    withCol {
                        val deckName = decks.current().name
                        val card =
                            sched.card
                                ?: findCards("deck:current").firstOrNull()?.let { getCard(it) }
                                ?: findCards("").firstOrNull()?.let { getCard(it) }
                        val html = card?.question(this)
                        deckName to html
                    }
                }.getOrNull()
            if (loaded != null && isAdded) {
                previewDeckTitle = loaded.first
                previewCardHtml = loaded.second
                refreshPreview()
            }
        }
    }

    private fun refreshPreview() {
        val stage = previewStage ?: return
        val ctx = context ?: return
        val prefs = PreferenceManager.getDefaultSharedPreferences(ctx)
        val isNew = Prefs.isNewStudyScreenEnabled
        stage.removeAllViews()
        stage.updatePadding(top = statusBarInsetPx + (4 * resources.displayMetrics.density).toInt())

        val rawCardBody =
            previewCardHtml
                ?: """<div style="text-align:center;font-size:20px;font-weight:600;margin-top:8px;">AnkiDroid</div>
                    <div style="text-align:center;opacity:0.72;font-size:14px;margin-top:6px;">${getString(CommonString.pref_cat_reviewer)}</div>"""
        val audioTag = if (showAudioButtonsState) """<div style="text-align:center;margin-top:10px;"><span style="display:inline-block;padding:4px 10px;border-radius:999px;border:1px solid currentColor;font-size:12px;">▶ Audio</span></div>""" else ""
        val centerCss =
            if (!isNew && prefs.getBoolean(getString(R.string.center_vertically_preference), false)) {
                "html,body{height:100%;margin:0;display:flex;align-items:center;justify-content:center;}"
            } else {
                "body{margin:12px;}"
            }
        val fullHtml =
            stdHtml(ctx, nightMode = Themes.isNightTheme).replace(
                "<div id=\"qa\" dir=\"auto\"></div>",
                "<style>$centerCss</style><div id=\"qa\" dir=\"auto\">$rawCardBody$audioTag</div>",
            )

        val cardWebView: View =
            runCatching {
                WebView(ctx).apply {
                    setBackgroundColor(Color.TRANSPARENT)
                    isVerticalScrollBarEnabled = false
                    isHorizontalScrollBarEnabled = false
                    loadDataWithBaseURL("file:///android_asset/", fullHtml, "text/html", "utf-8", null)
                }
            }.getOrElse {
                TextView(ctx).apply {
                    gravity = Gravity.CENTER
                    text = previewDeckTitle
                    setTextColor(ShareStyleTokens.clTx(ctx))
                }
            }

        if (!isNew) {
            renderClassicPreview(stage, cardWebView, prefs)
        } else {
            renderModernPreview(stage, cardWebView)
        }
    }

    private fun renderClassicPreview(
        stage: LinearLayout,
        cardView: View,
        prefs: SharedPreferences,
    ) {
        val ctx = requireContext()
        val inflater = LayoutInflater.from(ctx)
        val showTopbar = prefs.getBoolean(getString(R.string.show_topbar_preference), true)
        val showDeckTitle = prefs.getBoolean(getString(R.string.show_deck_title_key), false)
        val showEta = prefs.getBoolean(getString(R.string.show_eta_preference), false)
        val btnPos = prefs.getString(getString(R.string.answer_buttons_position_preference), "bottom") ?: "bottom"

        if (showDeckTitle) {
            stage.addView(
                TextView(ctx).apply {
                    text = previewDeckTitle
                    gravity = Gravity.CENTER
                    setTextColor(ShareStyleTokens.clTx(ctx))
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    typeface = ShareStyleTokens.semiboldTypeface()
                    setPadding(48, 4, 48, 4)
                },
                LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT),
            )
        }
        if (showTopbar) {
            val topBar = inflater.inflate(R.layout.include_reviewer_topbar, stage, false)
            topBar.findViewById<TextView>(R.id.new_number)?.apply {
                text = "12"
                isVisible = showProgressState
            }
            topBar.findViewById<TextView>(R.id.learn_number)?.apply {
                text = "3"
                isVisible = showProgressState
            }
            topBar.findViewById<TextView>(R.id.review_number)?.apply {
                text = "8"
                isVisible = showProgressState
            }
            topBar.findViewById<TextView>(R.id.chosen_answer)?.apply {
                text = if (showEta) "5m" else ""
                isVisible = showEta
            }
            // Leave start space so floating back button doesn't overlap counts
            topBar.updatePadding(left = (56 * resources.displayMetrics.density).toInt())
            stage.addView(topBar)
        }

        val answerArea =
            if (btnPos != "none") {
                inflater.inflate(R.layout.include_reviewer_answer_buttons, stage, false).apply {
                    findViewById<View>(R.id.answer_field)?.isVisible = false
                    findViewById<View>(R.id.ease_buttons)?.isVisible = true
                    listOf(
                        R.id.nextTime1 to "<1m",
                        R.id.nextTime2 to "6m",
                        R.id.nextTime3 to "10m",
                        R.id.nextTime4 to "4d",
                    ).forEach { (id, label) ->
                        findViewById<TextView>(id)?.apply {
                            text = label
                            isVisible = showEstimatesState
                        }
                    }
                }
            } else {
                null
            }

        if (btnPos == "top" && answerArea != null) stage.addView(answerArea)
        stage.addView(cardView, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        if (btnPos == "bottom" && answerArea != null) stage.addView(answerArea)
    }

    private fun renderModernPreview(
        stage: LinearLayout,
        cardView: View,
    ) {
        val ctx = requireContext()
        val d = resources.displayMetrics.density
        fun Int.dp() = (this * d + 0.5f).toInt()
        val toolbarPos = Prefs.toolbarPosition

        val toolbar =
            if (toolbarPos != ToolbarPosition.NONE) {
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(56.dp(), 4.dp(), 12.dp(), 4.dp())
                    val counts =
                        StudyCountsView(ctx).apply {
                            updateCounts(StudyCounts(12, 3, 8, Counts.Queue.NEW))
                            isVisible = showProgressState
                        }
                    addView(counts, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                    addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
                    addView(
                        ImageView(ctx).apply {
                            setImageResource(R.drawable.ic_undo_white)
                            imageTintList = ColorStateList.valueOf(ShareStyleTokens.clTx2(ctx))
                        },
                        LinearLayout.LayoutParams(20.dp(), 20.dp()).apply { marginEnd = 10.dp() },
                    )
                    addView(
                        ImageView(ctx).apply {
                            setImageResource(R.drawable.ic_more_vertical)
                            imageTintList = ColorStateList.valueOf(ShareStyleTokens.clTx2(ctx))
                        },
                        LinearLayout.LayoutParams(20.dp(), 20.dp()),
                    )
                }
            } else {
                null
            }

        val card =
            MaterialCardView(ctx).apply {
                setCardBackgroundColor(ShareStyleTokens.clCard(ctx))
                val isBox = Prefs.frameStyle == FrameStyle.BOX
                radius = if (isBox) 0f else ShareStyleTokens.RD_16.dp().toFloat()
                strokeWidth = if (isBox) 0 else ShareStyleTokens.bd05Px(ctx)
                strokeColor = ShareStyleTokens.clLn(ctx)
                val inner = FrameLayout(ctx)
                inner.addView(cardView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                if (Prefs.showAnswerFeedback) {
                    inner.addView(
                        ImageView(ctx).apply {
                            setImageResource(R.drawable.ic_ease_good)
                        },
                        FrameLayout.LayoutParams(18.dp(), 18.dp(), Gravity.TOP or Gravity.END).apply {
                            topMargin = 8.dp()
                            marginEnd = 8.dp()
                        },
                    )
                }
                addView(inner, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            }
        val sideMargin = if (Prefs.frameStyle == FrameStyle.BOX) 0 else resources.getDimensionPixelSize(R.dimen.reviewer_side_margin)
        val cardLp =
            LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply {
                marginStart = sideMargin
                marginEnd = sideMargin
                topMargin = 4.dp()
                bottomMargin = 6.dp()
            }

        val modernButtons =
            if (Prefs.showAnswerButtons) {
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(sideMargin.coerceAtLeast(8.dp()), 0, sideMargin.coerceAtLeast(8.dp()), 6.dp())
                    val labels =
                        listOf(
                            CommonString.ease_button_again to "<1m",
                            CommonString.ease_button_hard to "6m",
                            CommonString.ease_button_good to "10m",
                            CommonString.ease_button_easy to "4d",
                        )
                    labels.forEachIndexed { idx, (res, time) ->
                        addView(
                            TextView(ctx).apply {
                                text = if (showEstimatesState) "$time\n${getString(res)}" else getString(res)
                                gravity = Gravity.CENTER
                                setTextColor(ShareStyleTokens.clTx(ctx))
                                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                                setPadding(2.dp(), 4.dp(), 2.dp(), 4.dp())
                                background =
                                    GradientDrawable().apply {
                                        setColor(ShareStyleTokens.clCard2(ctx))
                                        cornerRadius = 10.dp().toFloat()
                                        setStroke(ShareStyleTokens.bd05Px(ctx), ShareStyleTokens.clLn(ctx))
                                    }
                            },
                            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                                if (idx > 0) marginStart = 4.dp()
                            },
                        )
                    }
                }
            } else {
                null
            }

        if (toolbarPos == ToolbarPosition.TOP && toolbar != null) stage.addView(toolbar)
        stage.addView(card, cardLp)
        card.setFrameStyle()
        if (modernButtons != null) stage.addView(modernButtons)
        if (toolbarPos == ToolbarPosition.BOTTOM && toolbar != null) stage.addView(toolbar)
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
        private const val DEFAULT_PREVIEW_RATIO = 0.42f
        private const val MIN_RATIO = 0.30f
        private const val MAX_RATIO = 0.68f
    }
}
