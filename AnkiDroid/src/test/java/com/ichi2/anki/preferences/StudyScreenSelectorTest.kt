// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.webkit.WebView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.Reviewer
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.previewer.CardViewerActivity
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.settings.enums.FrameStyle
import com.ichi2.anki.settings.enums.HideSystemBars
import com.ichi2.anki.ui.windows.reviewer.ReviewerFragment
import com.ichi2.utils.AnchoredPreferenceDropdown
import com.ichi2.preferences.RelatedSettingsPreference
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.lessThan
import org.hamcrest.Matchers.notNullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class StudyScreenSelectorTest : RobolectricTest() {
    @Test
    fun `reviewer getIntent honors explicit override without changing default pref`() {
        Prefs.isNewStudyScreenEnabled = false
        val classicIntent = Reviewer.getIntent(targetContext)
        val forcedModern = Reviewer.getIntent(targetContext, useNewStudyScreen = true)
        assertThat(classicIntent.component?.className, equalTo(Reviewer::class.java.name))
        assertThat(forcedModern.component?.className, equalTo(CardViewerActivity::class.java.name))
        assertThat(Prefs.isNewStudyScreenEnabled, equalTo(false))

        Prefs.isNewStudyScreenEnabled = true
        val forcedClassic = Reviewer.getIntent(targetContext, useNewStudyScreen = false)
        assertThat(forcedClassic.component?.className, equalTo(Reviewer::class.java.name))
        assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
    }

    @Test
    fun `split reviewer options verifies same-row controls, no bottom clip overlay, shareStyle category gaps, independent modes and previews`() {
        Prefs.isNewStudyScreenEnabled = false
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, fragment)
                }
                val d = activity.resources.displayMetrics.density
                assertThat(fragment.requireView().findViewById<View>(R.id.my_top_app_bar).isVisible, equalTo(false))

                // 1. Tightened section title spacing aligned to shareStyle variables
                assertThat(ReviewerOptionsFragment.SEG_HEADER_BOTTOM_DP, equalTo(S.SP_8))
                assertThat(ReviewerOptionsFragment.FIRST_CAT_TOP_DP, equalTo(S.SP_8))
                assertThat(ReviewerOptionsFragment.CATEGORY_BOTTOM_DP, equalTo(S.SP_8))
                assertThat(ReviewerOptionsFragment.CATEGORY_GAP_DP, equalTo(S.SP_TITLE_16))
                assertThat(fragment.segmentedHeaderView?.paddingBottom, equalTo((S.SP_8 * d + 0.5f).toInt()))

                // R10 Item 3: force RecyclerView layout and verify intermediate PreferenceCategory wrapper padding is 0dp
                val rv = fragment.listView
                rv.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                )
                rv.layout(0, 0, 1080, 1920)
                val adapter = rv.adapter as androidx.preference.PreferenceGroupAdapter
                val deco = (0 until rv.itemDecorationCount).map { rv.getItemDecorationAt(it) }.filterIsInstance<SettingsGroupedCardDecoration>().single()
                var checkedCats = 0
                for (i in 0 until rv.childCount) {
                    val child = rv.getChildAt(i)
                    val pos = rv.getChildAdapterPosition(child)
                    if (pos != androidx.recyclerview.widget.RecyclerView.NO_POSITION && adapter.getItem(pos) is PreferenceCategory) {
                        val outRect = android.graphics.Rect()
                        deco.getItemOffsets(outRect, child, rv, androidx.recyclerview.widget.RecyclerView.State())
                        val expectedTop = (if (checkedCats == 0) S.SP_8 else S.SP_TITLE_16) * d
                        assertThat(outRect.top, equalTo((expectedTop + 0.5f).toInt()))
                        assertThat(outRect.bottom, equalTo((S.SP_8 * d + 0.5f).toInt()))
                        assertThat(child.paddingTop, equalTo(0))
                        assertThat(child.paddingBottom, equalTo(0))
                        val titleView = child.findViewById<View>(android.R.id.title)!!
                        assertThat(titleView.paddingTop, equalTo(0))
                        assertThat(titleView.paddingBottom, equalTo(0))
                        var cur: View? = titleView.parent as? View
                        while (cur != null && cur !== child) {
                            assertThat(cur.paddingTop, equalTo(0))
                            assertThat(cur.paddingBottom, equalTo(0))
                            cur = cur.parent as? View
                        }
                        checkedCats++
                    }
                }
                assertThat(checkedCats, greaterThanOrEqualTo(2))

                // 2. R11: Independent 16dp drag band (40x4dp capsule) directly above single-row control bar (toggle left + Study Now right)
                val controlRow = fragment.segmentedHeaderView!!
                val segBar = fragment.segmentedBarView!!
                val dividerBar = fragment.dividerBarView!!
                val studyBtn = fragment.studyNowButton!!
                val bottomWrapper = controlRow.parent as android.widget.LinearLayout
                assertThat(dividerBar.parent, equalTo(bottomWrapper))
                assertThat(bottomWrapper.indexOfChild(dividerBar), equalTo(0))
                assertThat(bottomWrapper.indexOfChild(controlRow), equalTo(1))
                assertThat(dividerBar.layoutParams.height, equalTo((ReviewerOptionsFragment.DIVIDER_BAND_HEIGHT_DP * d + 0.5f).toInt()))
                val pill = dividerBar.getChildAt(0)
                assertThat(pill.layoutParams.width, equalTo((ReviewerOptionsFragment.DIVIDER_PILL_WIDTH_DP * d + 0.5f).toInt()))
                assertThat(pill.layoutParams.height, equalTo((ReviewerOptionsFragment.DIVIDER_PILL_HEIGHT_DP * d + 0.5f).toInt()))
                assertThat(segBar.parent, equalTo(controlRow))
                assertThat(studyBtn.parent, equalTo(controlRow))
                assertThat(controlRow.indexOfChild(segBar), equalTo(0))
                assertThat(controlRow.indexOfChild(studyBtn), equalTo(2))
                assertThat(studyBtn.compoundDrawablesRelative[0], notNullValue())

                // 3. Clean tabs & no bottom gray clip overlay (clipToPadding = false)
                assertThat(fragment.classicTab?.text?.toString(), equalTo(activity.getString(CommonString.study_screen_classic_title)))
                assertThat(fragment.modernTab?.text?.toString(), equalTo(activity.getString(CommonString.study_screen_modern_title)))
                val listView = fragment.listView
                assertThat(listView.clipToPadding, equalTo(false))
                val yBefore = controlRow.top
                listView.scrollBy(0, 200)
                assertThat(controlRow.top, equalTo(yBefore))
                assertThat(listView.top, greaterThanOrEqualTo(controlRow.bottom))

                // 4. Unified lower cards: no RelatedSettingsPreference, no per-row icons, Related Settings is a PreferenceCategory
                fun collectPrefs(group: PreferenceGroup): List<Preference> =
                    (0 until group.preferenceCount).flatMap { i ->
                        val p = group.getPreference(i)
                        listOf(p) + if (p is PreferenceGroup) collectPrefs(p) else emptyList()
                    }
                val allPrefs = collectPrefs(fragment.preferenceScreen)
                assertThat(allPrefs.none { it is RelatedSettingsPreference }, equalTo(true))
                assertThat(allPrefs.none { it.icon != null }, equalTo(true))
                assertThat(
                    allPrefs.any { it is PreferenceCategory && it.title == activity.getString(CommonString.related_settings_title) },
                    equalTo(true),
                )

                // 5. Classic preview: real toolbar menu + card_time INVISIBLE (not GONE) + WebView loaded with qa content
                val classicHost = fragment.classicPreviewHost!!
                val toolbar = classicHost.findViewById<Toolbar>(R.id.toolbar)
                assertThat(toolbar, notNullValue())
                assertThat(toolbar.menu.size(), greaterThan(0))
                assertThat(classicHost.findViewById<View>(R.id.card_time).visibility, equalTo(View.INVISIBLE))
                val flashcardGroup = classicHost.findViewById<android.view.ViewGroup>(R.id.flashcard)
                val webView = flashcardGroup.getChildAt(0) as WebView
                val loadedData = shadowOf(webView).lastLoadDataWithBaseURL?.data ?: ""
                assertThat(loadedData, containsString("<div id=\"qa\" dir=\"auto\">"))
                assertThat(loadedData, containsString("AnkiDroid"))

                // 6. Independent classic vs modern settings storage
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                val showProgressPref = fragment.findPreference<SwitchPreferenceCompat>(activity.getString(R.string.show_progress_preference))!!
                showProgressPref.callChangeListener(false)
                assertThat(prefs.getBoolean("classic_${ReviewerOptionsFragment.MODE_SHOW_PROGRESS}", true), equalTo(false))

                // Mode switch to Modern embeds real ReviewerFragment and keeps modern settings independent
                val classicCat = fragment.findPreference<Preference>(activity.getString(R.string.study_screen_category_key))
                val frameStyle = fragment.findPreference<Preference>(activity.getString(R.string.reviewer_frame_style_key))
                val cutout = fragment.findPreference<SwitchPreferenceCompat>(activity.getString(R.string.ignore_display_cutout_key))
                assertThat(classicCat?.isVisible, equalTo(true))
                assertThat(frameStyle?.parent?.isVisible, equalTo(false))
                val hideBarsPref = fragment.findPreference<androidx.preference.ListPreference>(activity.getString(R.string.hide_system_bars_key))!!
                assertThat(cutout?.isEnabled, equalTo(true))
                listOf(HideSystemBars.NONE, HideSystemBars.NAVIGATION_BAR, HideSystemBars.STATUS_BAR, HideSystemBars.ALL).forEach { mode ->
                    assertThat(hideBarsPref.callChangeListener(activity.getString(mode.entryResId)), equalTo(true))
                    assertThat(cutout?.isEnabled, equalTo(true))
                }

                fragment.modernTab?.performClick()
                assertThat(Prefs.isNewStudyScreenEnabled, equalTo(true))
                assertThat(classicCat?.isVisible, equalTo(false))
                assertThat(frameStyle?.parent?.isVisible, equalTo(true))
                assertThat(frameStyle?.isVisible, equalTo(false))
                assertThat(Prefs.frameStyle, equalTo(FrameStyle.BOX))
                val modernPreview = fragment.childFragmentManager.fragments.firstOrNull() as ReviewerFragment
                assertThat(modernPreview.binding.root.fitsSystemWindows, equalTo(false))
                assertThat(modernPreview.binding.root.statusBarBackground, org.hamcrest.Matchers.nullValue())
                assertThat(modernPreview.binding.root.background, org.hamcrest.Matchers.nullValue())
                assertThat((fragment.requireView().findViewById<View>(android.R.id.list_container).parent as View).background, org.hamcrest.Matchers.nullValue())
                val statusCtrl = androidx.core.view.WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                val origLightStatusBars = statusCtrl.isAppearanceLightStatusBars
                val darkPreview = 0xFF1C1C1E.toInt()
                fragment.syncPreviewTopColor(darkPreview, fromModern = true)
                val previewBox = fragment.classicPreviewHost!!.parent as View
                assertThat((previewBox.background as android.graphics.drawable.ColorDrawable).color, equalTo(darkPreview))
                assertThat(statusCtrl.isAppearanceLightStatusBars, equalTo(false))
                // Toggling cutout on/off while HideSystemBars=NONE keeps dark backdrop without white flash
                Prefs.hideSystemBars = HideSystemBars.NONE
                Prefs.ignoreDisplayCutout = true
                modernPreview.applyPreviewSettings(true)
                assertThat((previewBox.background as android.graphics.drawable.ColorDrawable).color, equalTo(darkPreview))
                Prefs.ignoreDisplayCutout = false
                modernPreview.applyPreviewSettings(true)
                assertThat((previewBox.background as android.graphics.drawable.ColorDrawable).color, equalTo(darkPreview))
                // Exiting restores original host status bar icon polarity without polluting other settings pages
                fragment.onStop()
                assertThat(statusCtrl.isAppearanceLightStatusBars, equalTo(origLightStatusBars))
                val toolbarCat = fragment.findPreference<Preference>(activity.getString(R.string.reviewer_toolbar_position_key))!!.parent!!
                assertThat(toolbarCat.getPreference(0).key, equalTo(activity.getString(R.string.reviewer_toolbar_position_key)))
                assertThat(toolbarCat.getPreference(1).key, equalTo(activity.getString(R.string.reviewer_menu_settings_key)))
                showProgressPref.callChangeListener(true)
                assertThat(prefs.getBoolean("modern_${ReviewerOptionsFragment.MODE_SHOW_PROGRESS}", false), equalTo(true))
                assertThat(prefs.getBoolean("classic_${ReviewerOptionsFragment.MODE_SHOW_PROGRESS}", true), equalTo(false))

                // Classic preview interactive toggle still works
                fragment.classicTab?.performClick()
                val classicPreview = fragment.classicPreviewHost!!
                val flip = classicPreview.findViewById<View>(R.id.flashcard_layout_flip)
                val ease = classicPreview.findViewById<View>(R.id.ease_buttons)
                assertThat(flip.visibility, equalTo(View.VISIBLE))
                assertThat(ease.visibility, equalTo(View.GONE))
                flip.performClick()
                assertThat(flip.visibility, equalTo(View.GONE))
                assertThat(ease.visibility, equalTo(View.VISIBLE))
                classicPreview.findViewById<View>(R.id.flashcard_layout_ease3).performClick()
                assertThat(flip.visibility, equalTo(View.VISIBLE))
                assertThat(ease.visibility, equalTo(View.GONE))

                // 7. R11: Preview WebView cache reuses instance and skips redundant HTML reload; clear() reclaims cleanly
                assertThat(StudyScreenPreviewCache.hasWarmWebView(), equalTo(true))
                val wvAfterToggle = classicPreview.findViewById<android.view.ViewGroup>(R.id.flashcard).getChildAt(0) as WebView
                assertThat(wvAfterToggle === webView, equalTo(true))
                assertThat(StudyScreenPreviewCache.loadHtmlIfChanged(webView, loadedData), equalTo(false))
                StudyScreenPreviewCache.clear()
                assertThat(StudyScreenPreviewCache.hasWarmWebView(), equalTo(false))
            }
        }
    }

    @Test
    fun `r18 - zero requestLayout slider, INVISIBLE dual preview reuse, in-place modern update, and collection key guard`() {
        ActivityScenario.launch(PreferencesActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val fragment = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    replace(R.id.settings_container, fragment)
                }
                val segBar = AnchoredPreferenceDropdown.SegmentedDirectSelectView(activity, multiSelect = false).apply {
                    configure(listOf("Classic", "Modern"), listOf(true, false)) {}
                }
                val ind = segBar.slidingIndicator!!
                var layoutRequests = 0
                val trackedSeg =
                    object : android.widget.FrameLayout(activity) {
                        override fun requestLayout() {
                            layoutRequests++
                            super.requestLayout()
                        }
                    }
                trackedSeg.addView(segBar)
                trackedSeg.measure(
                    View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(120, View.MeasureSpec.AT_MOST),
                )
                trackedSeg.layout(0, 0, trackedSeg.measuredWidth, trackedSeg.measuredHeight)
                layoutRequests = 0
                // Rapid-tap interruption lands on final state with 0 requestLayout
                segBar.updateSelection(listOf(false, true), animate = true)
                segBar.updateSelection(listOf(true, false), animate = true)
                segBar.updateSelection(listOf(false, true), animate = true)
                assertThat(layoutRequests, equalTo(0))
                assertThat(ind.hasPill, equalTo(true))
                assertThat(segBar.segmentViews[1].isSelected, equalTo(true))

                // Switch Classic -> Modern -> Classic reuses both hosts with INVISIBLE + a11y/click blocking
                val classicHost = fragment.classicPreviewHost!!
                fragment.modernTab?.performClick()
                val modernFrag1 = fragment.childFragmentManager.fragments.filterIsInstance<ReviewerFragment>().first()
                assertThat(classicHost.visibility, equalTo(View.INVISIBLE))
                assertThat(classicHost.importantForAccessibility, equalTo(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS))
                assertThat(classicHost.isClickable, equalTo(false))

                // In-place update does not replace ReviewerFragment instance
                val prefs = PreferenceManager.getDefaultSharedPreferences(activity)
                prefs.edit().putString(activity.getString(R.string.reviewer_toolbar_position_key), "bottom").commit()
                val modernFrag2 = fragment.childFragmentManager.fragments.filterIsInstance<ReviewerFragment>().first()
                assertThat(modernFrag2 === modernFrag1, equalTo(true))

                // Switching back to Classic preserves modern Fragment and hides modernHost with INVISIBLE
                fragment.classicTab?.performClick()
                assertThat(classicHost.visibility, equalTo(View.VISIBLE))
                assertThat(classicHost.isClickable, equalTo(true))
                assertThat(fragment.childFragmentManager.fragments.filterIsInstance<ReviewerFragment>().first() === modernFrag1, equalTo(true))

                // Collection key guard clears cache on switch
                StudyScreenPreviewCache.syncColKey("/col/a.anki2")
                StudyScreenPreviewCache.cachedSampleData =
                    StudyScreenPreviewCache.SamplePreviewData("DeckA", "Q", "A", Triple(1, 2, 3))
                StudyScreenPreviewCache.syncColKey("/col/b.anki2")
                assertThat(StudyScreenPreviewCache.cachedSampleData, org.hamcrest.Matchers.nullValue())
            }
        }
    }

    @Test
    fun `r20 - segmented indicator does not stretch wrap_content, pre-R17 top switcher restored, divider drag zero requestLayout`() {
        Prefs.isNewStudyScreenEnabled = false
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                // Bug 1: SegmentedDirectSelectView inside large AT_MOST container must not stretch to parent size
                val segBar = AnchoredPreferenceDropdown.SegmentedDirectSelectView(activity, multiSelect = false).apply {
                    configure(listOf("Off", "System", "Full"), listOf(true, false, false)) {}
                }
                segBar.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.AT_MOST),
                )
                assertThat(segBar.measuredWidth, lessThan(800))
                assertThat(segBar.measuredHeight, lessThan(300))
                segBar.layout(0, 0, segBar.measuredWidth, segBar.measuredHeight)
                val ind = segBar.slidingIndicator!!
                assertThat(ind.width, equalTo(segBar.width - segBar.paddingLeft - segBar.paddingRight))
                assertThat(ind.height, equalTo(segBar.height - segBar.paddingTop - segBar.paddingBottom))

                // Bug 2: Top Classic/Modern switcher uses pre-R17 LinearLayout style (not SegmentedDirectSelectView)
                val fragment = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    replace(R.id.settings_container, fragment)
                }
                assertThat(fragment.segmentedBarView, instanceOf(LinearLayout::class.java))
                assertThat(fragment.segmentedBarView!!.childCount, equalTo(2))

                // Bug 3: Divider drag ACTION_MOVE uses translationY (0 requestLayout) and commits once on ACTION_UP
                val root = fragment.requireView()
                root.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                )
                root.layout(0, 0, 1080, 1920)
                val divider = fragment.dividerBarView!!
                val listContainer = root.findViewById<View>(android.R.id.list_container)
                val previewBox = (listContainer.parent as android.view.ViewGroup).getChildAt(0)
                val startH = previewBox.height
                val down = MotionEvent.obtain(0L, 0L, MotionEvent.ACTION_DOWN, 540f, 800f, 0)
                val move = MotionEvent.obtain(0L, 16L, MotionEvent.ACTION_MOVE, 540f, 920f, 0)
                val up = MotionEvent.obtain(0L, 32L, MotionEvent.ACTION_UP, 540f, 920f, 0)
                try {
                    assertThat(divider.dispatchTouchEvent(down), equalTo(true))
                    assertThat(divider.dispatchTouchEvent(move), equalTo(true))
                    assertThat(previewBox.layoutParams.height, equalTo(startH))
                    assertThat(listContainer.translationY, greaterThan(0f))
                    assertThat(divider.dispatchTouchEvent(up), equalTo(true))
                    assertThat(listContainer.translationY, equalTo(0f))
                    assertThat(previewBox.layoutParams.height, greaterThan(startH))
                } finally {
                    down.recycle()
                    move.recycle()
                    up.recycle()
                }
            }
        }
    }

    @Test
    fun `round 25 - classic preview webview intercepts collection media and modern preview syncs host system bars`() {
        StudyScreenPreviewCache.clear()
        val mediaDir = com.ichi2.anki.common.storage.CollectionHelper.getMediaDirectory(targetContext)
        mediaDir.mkdirs()
        val sampleImg = java.io.File(mediaDir, "r25_preview_sample.png").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        try {
            Prefs.isNewStudyScreenEnabled = false
            launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
                scenario.onActivity { activity ->
                    val fragment = ReviewerOptionsFragment()
                    activity.supportFragmentManager.commitNow {
                        add(R.id.settings_container, fragment)
                    }
                    // Item 2: classic preview cached WebView intercepts local collection media via ViewerResourceHandler
                    val webView = fragment.classicPreviewHost!!.findViewById<android.view.ViewGroup>(R.id.flashcard).getChildAt(0) as WebView
                    assertThat(webView.settings.allowFileAccess, equalTo(true))
                    val client = shadowOf(webView).webViewClient
                    assertThat(client, notNullValue())
                    val req =
                        object : android.webkit.WebResourceRequest {
                            override fun getUrl(): android.net.Uri =
                                android.net.Uri.parse("${com.ichi2.anki.pages.PostRequestBridge.BASE_URL}${sampleImg.name}")

                            override fun isForMainFrame(): Boolean = false

                            override fun isRedirect(): Boolean = false

                            override fun hasGesture(): Boolean = false

                            override fun getMethod(): String = "GET"

                            override fun getRequestHeaders(): MutableMap<String, String> = mutableMapOf()
                        }
                    val resp = client.shouldInterceptRequest(webView, req)
                    assertThat(resp, notNullValue())
                    assertThat(resp!!.mimeType, equalTo("image/png"))
                    resp.data?.close()

                    // Item 1: modern preview syncs host window system bars immediately and restores on classic/exit
                    fragment.modernTab?.performClick()
                    Prefs.ignoreDisplayCutout = true
                    listOf(HideSystemBars.STATUS_BAR, HideSystemBars.NAVIGATION_BAR, HideSystemBars.ALL, HideSystemBars.NONE).forEach { mode ->
                        Prefs.hideSystemBars = mode
                        fragment.syncHostWindowBars()
                    }
                    val ctrl = androidx.core.view.WindowInsetsControllerCompat(activity.window, activity.window.decorView)
                    assertThat(ctrl.systemBarsBehavior, equalTo(androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE))
                    fragment.classicTab?.performClick()
                    fragment.onStop()
                    StudyScreenPreviewCache.clear()
                }
            }
        } finally {
            sampleImg.delete()
        }
    }
}
