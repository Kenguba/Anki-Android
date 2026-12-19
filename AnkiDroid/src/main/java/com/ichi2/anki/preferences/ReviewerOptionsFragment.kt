// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.TouchDelegate
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Space
import android.widget.TextView
import androidx.appcompat.widget.ThemeUtils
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
import com.google.android.material.R as MaterialR
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.study.StudyAvailability
import com.ichi2.anki.study.StudyCompletionUi
import com.ichi2.anki.study.currentDeckStudyState
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.anki.utils.CollectionPreferences
import com.ichi2.themes.Themes
import com.ichi2.utils.createUnified

class ReviewerOptionsFragment :
    SettingsFragment(),
    PreferenceXmlSource {
    override val preferenceResource: Int = R.xml.preferences_reviewer
    override val analyticsScreenNameConstant: String = "prefs.studyScreen"

    internal var previewRatio: Float = DEFAULT_PREVIEW_RATIO
    internal var studyNowButton: TextView? = null
    internal var dividerBarView: FrameLayout? = null
    internal var segmentedHeaderView: LinearLayout? = null
    private var previewContainer: FrameLayout? = null
    private var modernHost: FragmentContainerView? = null
    private var previewHostId: Int = View.NO_ID
    private var showProgressState: Boolean = true
    private var lastNight: Boolean? = null
    private var savedLightBars: Boolean? = null
    private var modernTopBg: Int? = null

    override fun initSubscreen() {
        requirePreference<SwitchPreferenceCompat>(R.string.show_audio_play_buttons_key).apply {
            title = CollectionManager.TR.preferencesShowPlayButtonsOnCardsWith()
            setOnPreferenceChangeListener { v ->
                launchCatchingTask { CollectionPreferences.setHideAudioPlayButtons(!v) }
                refreshPreview()
            }
        }
        requirePreference<SwitchPreferenceCompat>(R.string.show_progress_preference).apply {
            title = CollectionManager.TR.preferencesShowRemainingCardCount()
            setOnPreferenceChangeListener { v ->
                showProgressState = v
                launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(v) }
                refreshPreview()
            }
        }
        requirePreference<PreferenceCategory>(R.string.pref_review_category_key).title = CollectionManager.TR.preferencesReview()
        findPreference<Preference>(getString(R.string.reviewer_frame_style_key))?.isVisible = false
        findPreference<Preference>(getString(R.string.injection_params_key))?.setOnPreferenceClickListener { showInjectionParams(); true }
        launchCatchingTask {
            val prog = CollectionPreferences.getShowRemainingDueCounts()
            val audio = !CollectionPreferences.getHidePlayAudioButtons()
            showProgressState = prog
            if (isAdded) {
                findPreference<SwitchPreferenceCompat>(getString(R.string.show_progress_preference))?.isChecked = prog
                findPreference<SwitchPreferenceCompat>(getString(R.string.show_audio_play_buttons_key))?.isChecked = audio
            }
        }
    }

    private fun showInjectionParams() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val saved = prefs.getString("injectionParams", null)?.lineSequence()
            ?.mapNotNull { it.split("=", limit = 2).takeIf { p -> p.size == 2 }?.let { p -> p[0].trim() to p[1].trim() } }?.toMap().orEmpty()
        fun current() = listOf(
            "nightClasses=${saved["nightClasses"] ?: "night-mode nightMode night_mode"}",
            "cardZoom=${Prefs.cardZoom}",
            "imageZoom=${Prefs.imageZoom}",
            "centerVertically=${Prefs.centerVertically}",
            "showProgress=$showProgressState",
            "hideSystemBars=${Prefs.hideSystemBars}",
            "fontScale=${saved["fontScale"] ?: "100"}",
            "canvasColor=${saved["canvasColor"].orEmpty()}",
        ).joinToString("\n")
        val ctx = requireContext(); val d = resources.displayMetrics.density; fun Int.dp() = (this * d + 0.5f).toInt()
        val input = EditText(ctx).apply {
            setText(current()); typeface = android.graphics.Typeface.MONOSPACE; minLines = 8; gravity = Gravity.TOP
            setTextColor(S.clTx(ctx)); setPadding(S.PD_16.dp(), S.PD_16.dp(), S.PD_16.dp(), S.PD_16.dp())
            background = GradientDrawable().apply { setColor(S.clBg(ctx)); cornerRadius = S.RD_16.dp().toFloat(); setStroke(1, S.clLn(ctx)) }
        }
        val wrap = FrameLayout(ctx).apply { setPadding(S.PD_16.dp(), S.PD_16.dp(), S.PD_16.dp(), 0); addView(input) }
        fun syncSwitches() {
            findPreference<SwitchPreferenceCompat>(getString(R.string.center_vertically_preference))?.isChecked = Prefs.centerVertically
            findPreference<SwitchPreferenceCompat>(getString(R.string.show_progress_preference))?.isChecked = showProgressState
        }
        val dlg = androidx.appcompat.app.AlertDialog.Builder(ctx)
            .setTitle(CommonString.injection_params_title).setView(wrap)
            .setPositiveButton(android.R.string.ok, null)
            .setNeutralButton(CommonString.restore_default) { _, _ ->
                prefs.edit { remove("injectionParams") }
                Prefs.cardZoom = 100; Prefs.imageZoom = 100; Prefs.centerVertically = false
                Prefs.hideSystemBars = HideSystemBars.NONE; showProgressState = true; syncSwitches()
                launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(true) }
                refreshPreview(force = true)
            }
            .setNegativeButton(android.R.string.cancel, null).createUnified(ctx)
        dlg.setOnShowListener {
            dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val kv = mutableMapOf<String, String>(); var error: String? = null
                for (line in input.text.toString().lines().filter { it.isNotBlank() }) {
                    val parts = line.split("=", limit = 2)
                    if (parts.size != 2) { error = line; break }
                    val k = parts[0].trim(); val v = parts[1].trim()
                    val ok = when (k) {
                        "nightClasses" -> v.matches(Regex("^[A-Za-z0-9 _-]+$"))
                        "cardZoom", "imageZoom", "fontScale" -> v.toIntOrNull() in 50..300
                        "centerVertically", "showProgress" -> v.toBooleanStrictOrNull() != null
                        "hideSystemBars" -> HideSystemBars.entries.any { it.name == v }
                        "canvasColor" -> v.isEmpty() || v.matches(Regex("^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$"))
                        else -> false
                    }
                    if (!ok || k in kv) { error = line; break }
                    kv[k] = v
                }
                if (error != null) { input.error = error; return@setOnClickListener }
                prefs.edit {
                    putString("injectionParams", listOf("nightClasses", "fontScale", "canvasColor")
                        .mapNotNull { k -> kv[k]?.let { "$k=$it" } }.joinToString("\n"))
                }
                kv["cardZoom"]?.toInt()?.let { Prefs.cardZoom = it }
                kv["imageZoom"]?.toInt()?.let { Prefs.imageZoom = it }
                kv["centerVertically"]?.toBooleanStrict()?.let { Prefs.centerVertically = it }
                kv["hideSystemBars"]?.let { Prefs.hideSystemBars = HideSystemBars.valueOf(it) }
                kv["showProgress"]?.toBooleanStrict()?.let {
                    showProgressState = it
                    launchCatchingTask { CollectionPreferences.setShowRemainingDueCounts(it) }
                }
                syncSwitches(); dlg.dismiss(); refreshPreview(force = true)
            }
        }
        dlg.show()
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

        previewContainer = previewBox; modernHost = modernBox
        dividerBarView = dividerBar; segmentedHeaderView = controlRow; studyNowButton = studyBtn

        contentColumn.post {
            if (contentColumn.height > 0) {
                previewBox.updateLayoutParams { height = (contentColumn.height * previewRatio).toInt() }
            }
        }

        val bottomSafePx = BOTTOM_SAFE_PADDING_DP.dp()
        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(systemBars() or displayCutout() or ime())
            view.updatePadding(left = bars.left, right = bars.right)
            listView.updatePadding(top = 0, bottom = bottomSafePx + bars.bottom)
            insets
        }

        refreshPreview()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putFloat(STATE_PREVIEW_RATIO, previewRatio)
        outState.putInt(STATE_PREVIEW_HOST_ID, previewHostId)
    }

    override fun onResume() {
        super.onResume()
        refreshPreview()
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
        if (!isAdded || key == null) return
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
        previewContainer?.setBackgroundColor(color)
        val w = activity?.window ?: return
        WindowInsetsControllerCompat(w, w.decorView).let {
            if (savedLightBars == null) savedLightBars = it.isAppearanceLightStatusBars
            it.isAppearanceLightStatusBars = ColorUtils.calculateLuminance(color) > 0.5
        }
    }

    private fun refreshPreview(force: Boolean = false) {
        if (modernHost == null || !isAdded || childFragmentManager.isStateSaved) return
        val cur = childFragmentManager.findFragmentByTag(TAG_PREVIEW_REVIEWER) as? ReviewerFragment
        if (force || cur == null || lastNight != Themes.isNightTheme) {
            lastNight = Themes.isNightTheme
            modernTopBg = null
            childFragmentManager.commitNow(allowStateLoss = true) {
                replace(previewHostId, ReviewerFragment.newPreviewInstance(), TAG_PREVIEW_REVIEWER)
            }
        } else {
            cur.applyPreviewSettings(showProgressState)
        }
        syncPreviewTopColor(modernTopBg ?: ThemeUtils.getThemeAttrColor(requireContext(), MaterialR.attr.colorSurfaceDim))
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
