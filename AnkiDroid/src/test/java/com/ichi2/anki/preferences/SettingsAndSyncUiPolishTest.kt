// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Intent
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.commitNow
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.material.card.MaterialCardView
import com.ichi2.anki.CommonString
import com.ichi2.anki.DeckPicker
import com.ichi2.anki.R
import com.ichi2.anki.RobolectricTest
import android.content.DialogInterface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.view.ViewOutlineProvider
import android.widget.ImageButton
import android.widget.ScrollView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.MenuItemCompat
import androidx.preference.ListPreference
import androidx.recyclerview.widget.SimpleItemAnimator
import com.ichi2.anki.SyncActionProvider
import com.ichi2.anki.SyncWaterFillView
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.ui.BadgeDrawable
import com.ichi2.ui.BadgeDrawableBuilder
import com.ichi2.utils.AnchoredPreferenceDropdown
import com.ichi2.utils.UnifiedListPreferenceDialogFragmentCompat
import com.ichi2.utils.show
import com.ichi2.anki.common.destinations.PreferencesDestination
import com.ichi2.anki.common.destinations.launchActivity
import com.ichi2.anki.setIntroductionSlidesShown
import com.ichi2.anki.ui.topbar.MyTopAppBarView
import com.ichi2.preferences.RelatedSettingsPreference
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.instanceOf
import org.hamcrest.Matchers.notNullValue
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowAlertDialog
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class SettingsAndSyncUiPolishTest : RobolectricTest() {
    @Test
    fun `item 8 and 12 - settings header uses back arrow and updated group order without top-level backup`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val header = HeaderFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, header)
                }

                val topBar = header.requireView().findViewById<MyTopAppBarView>(R.id.my_top_app_bar)
                val upDesc = activity.getString(androidx.appcompat.R.string.abc_action_bar_up_description)
                fun hasDesc(v: View, target: String): Boolean =
                    v.contentDescription?.toString() == target ||
                        (v is ViewGroup && (0 until v.childCount).any { hasDesc(v.getChildAt(it), target) })
                assertThat(hasDesc(topBar, upDesc), equalTo(true))
                assertThat(hasDesc(topBar, activity.getString(CommonString.close)), equalTo(false))

                // Round 6 Item 6: Backup removed from top card; Account + Sync + IO remain
                val topPrefs = (0 until header.preferenceScreen.preferenceCount).map { header.preferenceScreen.getPreference(it) }
                assertThat(topPrefs[1], instanceOf(AccountHeaderPreference::class.java))
                assertThat(topPrefs[2].key, equalTo(activity.getString(R.string.pref_sync_screen_key)))
                assertThat(topPrefs[3].key, equalTo(activity.getString(R.string.pref_settings_io_screen_key)))
                assertThat(header.findPreference<Preference>(activity.getString(R.string.pref_backup_limits_screen_key)), nullValue())

                val categories = topPrefs.filterIsInstance<PreferenceCategory>()
                assertThat(
                    categories.map { it.title?.toString() },
                    contains(
                        activity.getString(CommonString.pref_cat_general),
                        activity.getString(CommonString.pref_cat_advanced),
                    ),
                )

                val generalCat = categories[0]
                val generalKeys = (0 until generalCat.preferenceCount).map { generalCat.getPreference(it).key }
                assertThat(
                    generalKeys.take(3),
                    contains(
                        activity.getString(R.string.pref_general_screen_key),
                        activity.getString(R.string.pref_appearance_screen_key),
                        activity.getString(R.string.pref_notifications_screen_key),
                    ),
                )

                val advancedCat = categories[1]
                val advancedKeys = (0 until advancedCat.preferenceCount).map { advancedCat.getPreference(it).key }
                assertThat(
                    advancedKeys,
                    contains(
                        activity.getString(R.string.pref_advanced_screen_key),
                        activity.getString(R.string.pref_developer_options_screen_key),
                        activity.getString(R.string.pref_help_screen_key),
                        activity.getString(R.string.about_screen_key),
                    ),
                )
            }
        }
    }

    @Test
    fun `item 9 and r6 item 6 - sync settings refactored into two groups and backup dialogs omit close X`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val syncFrag = SyncSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, syncFrag)
                }

                // Exact 2 groups: Cloud Sync + Local Backup (zero Advanced category residue)
                val cats = (0 until syncFrag.preferenceScreen.preferenceCount).map { syncFrag.preferenceScreen.getPreference(it) }
                    .filterIsInstance<PreferenceCategory>()
                assertThat(cats.size, equalTo(2))
                assertThat(cats[0].title?.toString(), equalTo(activity.getString(CommonString.pref_cat_sync_cloud)))
                assertThat(cats[1].title?.toString(), equalTo(activity.getString(CommonString.pref_cat_sync_local_backup)))

                val cloudKeys = (0 until cats[0].preferenceCount).map { cats[0].getPreference(it).key }
                assertThat(
                    cloudKeys,
                    contains(
                        activity.getString(R.string.sync_account_key),
                        activity.getString(R.string.custom_sync_server_key),
                        activity.getString(R.string.sync_fetch_media_key),
                        activity.getString(R.string.automatic_sync_choice_key),
                        activity.getString(R.string.sync_status_badge_key),
                        activity.getString(R.string.sync_io_timeout_secs_key),
                        activity.getString(R.string.one_way_sync_key),
                        activity.getString(R.string.metered_sync_key),
                    ),
                )

                val backupKeys = (0 until cats[1].preferenceCount).map { cats[1].getPreference(it).key }
                assertThat(
                    backupKeys,
                    contains(
                        activity.getString(R.string.pref_backup_limits_screen_key),
                        activity.getString(R.string.pref_restore_backup_key),
                    ),
                )

                val closeDesc = activity.getString(CommonString.close)
                fun findViewWithContentDescription(root: View?, desc: String): View? {
                    if (root == null) return null
                    if (root.contentDescription?.toString() == desc) return root
                    if (root is ViewGroup) {
                        for (i in 0 until root.childCount) {
                            findViewWithContentDescription(root.getChildAt(i), desc)?.let { return it }
                        }
                    }
                    return null
                }

                // Click Backup frequency preference in SyncSettingsFragment
                val backupsPref = syncFrag.findPreference<Preference>(activity.getString(R.string.pref_backup_limits_screen_key))!!
                backupsPref.onPreferenceClickListener!!.onPreferenceClick(backupsPref)
                val backupDialog = ShadowAlertDialog.getLatestDialog()
                assertThat(backupDialog, notNullValue())
                assertThat(findViewWithContentDescription(backupDialog.window?.decorView, closeDesc), nullValue())
                backupDialog.dismiss()
            }
        }
    }

    @Test
    fun `item 10 and 11 - appearance uses unified related settings category and single-layer theme card`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val themeView = LayoutInflater.from(activity).inflate(R.layout.preference_theme_segmented, null)
                assertThat(themeView, instanceOf(LinearLayout::class.java))
                fun hasMaterialCard(v: View): Boolean =
                    v is MaterialCardView || (v is ViewGroup && (0 until v.childCount).any { hasMaterialCard(v.getChildAt(it)) })
                assertThat(hasMaterialCard(themeView), equalTo(false))

                val frag = AppearanceSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, frag)
                }
                val all =
                    (0 until frag.preferenceScreen.preferenceCount).flatMap { i ->
                        val p = frag.preferenceScreen.getPreference(i)
                        if (p is PreferenceCategory) {
                            listOf(p) + (0 until p.preferenceCount).map { j -> p.getPreference(j) }
                        } else {
                            listOf(p)
                        }
                    }
                assertThat(all.none { it is RelatedSettingsPreference }, equalTo(true))
                val relatedCat =
                    all.filterIsInstance<PreferenceCategory>().firstOrNull {
                        it.title?.toString() == activity.getString(CommonString.related_settings_title)
                    }
                assertThat(relatedCat, notNullValue())
                assertThat(relatedCat!!.preferenceCount, equalTo(1))
                assertThat(
                    relatedCat.getPreference(0).fragment,
                    equalTo(AccessibilitySettingsFragment::class.java.name),
                )
            }
        }
    }

    @Test
    fun `r6 item 1 and item 13 - sync water fill tracks real progress without idle ring and deck search aligns`() {
        setIntroductionSlidesShown(true)
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())

        val menu = org.robolectric.fakes.RoboMenu(deckPicker)
        val syncActionView = LayoutInflater.from(deckPicker).inflate(R.layout.view_sync_progress_layout, null)
        menu.add(0, R.id.action_sync, 0, "Sync").actionView = syncActionView
        deckPicker.setupMediaSyncMenuItem(menu)
        val water = syncActionView.findViewById<SyncWaterFillView>(R.id.progress_indicator)
        assertThat(water, notNullValue())
        assertThat(water.isSyncing, equalTo(false))
        assertThat(water.isVisible, equalTo(false))

        deckPicker.updateSyncRing(true, 0)
        assertThat(water.isSyncing, equalTo(true))
        assertThat(water.isVisible, equalTo(true))
        assertThat(water.progress, equalTo(0))

        deckPicker.updateSyncRing(true, 33)
        assertThat(water.isSyncing, equalTo(true))
        assertThat(water.progress, equalTo(33))

        deckPicker.updateSyncRing(true, -1)
        assertThat(water.progress, equalTo(33))

        deckPicker.updateSyncRing(true, 100)
        assertThat(water.progress, equalTo(100))

        deckPicker.updateSyncRing(false)
        assertThat(water.isSyncing, equalTo(false))
        assertThat(water.isVisible, equalTo(false))
        assertThat(water.progress, equalTo(0))

        // Deck search box visual-center alignment & equal height with view_mode_switch (R24 Item 1)
        val search = deckPicker.findViewById<EditText>(R.id.bookshelf_search_input)
        val modeSwitch = deckPicker.findViewById<View>(R.id.view_mode_switch)
        val searchRow = search.parent as ViewGroup
        val density = deckPicker.resources.displayMetrics.density
        assertThat(search, notNullValue())
        assertThat(search.gravity and Gravity.VERTICAL_GRAVITY_MASK, equalTo(Gravity.CENTER_VERTICAL))
        assertThat(search.includeFontPadding, equalTo(false))
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            assertThat(search.isElegantTextHeight, equalTo(false))
            assertThat(search.isFallbackLineSpacing, equalTo(false))
        }
        val fm = search.paint.fontMetricsInt
        val r = android.graphics.Rect()
        val sample = search.hint?.toString()?.ifEmpty { "牌" } ?: "牌"
        search.paint.getTextBounds(sample, 0, sample.length, r)
        val dy = fm.ascent + fm.descent - r.top - r.bottom
        assertThat(search.paddingTop, equalTo(maxOf(dy, 0)))
        assertThat(search.paddingBottom, equalTo(maxOf(-dy, 0)))
        assertThat(deckPicker.findViewById<View>(R.id.deckpicker_view).isFocusableInTouchMode, equalTo(true))
        assertThat(search.hasFocus(), equalTo(false))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val cursor = requireNotNull(search.textCursorDrawable)
            val expectedH = (search.textSize * 1.16f + 0.5f).toInt()
            val padDy = search.paddingTop - search.paddingBottom
            assertThat(cursor.intrinsicWidth, equalTo((2 * density + 0.5f).toInt().coerceAtLeast(1)))
            assertThat(cursor.intrinsicHeight, equalTo(expectedH))
            cursor.setBounds(0, 0, 5, 100)
            assertThat(cursor.bounds.height(), equalTo(expectedH))
            assertThat((cursor.bounds.top + cursor.bounds.bottom) / 2, equalTo((100 - padDy) / 2))
        }
        assertThat(searchRow.paddingTop, equalTo(searchRow.paddingBottom))
        assertThat(searchRow.paddingTop, equalTo((S.SP_8 * density).toInt()))
        assertThat(search.layoutParams.height, equalTo(ViewGroup.LayoutParams.MATCH_PARENT))
        assertThat(modeSwitch.layoutParams.height, equalTo(ViewGroup.LayoutParams.MATCH_PARENT))
        assertThat(search.compoundDrawablePadding, equalTo((S.SP_8 * density).toInt()))
        val icon = requireNotNull(search.compoundDrawablesRelative[0])
        val padDy = search.paddingTop - search.paddingBottom
        assertThat(icon.bounds.width() > 0 && icon.bounds.height() == icon.bounds.width(), equalTo(true))
        assertThat(icon.bounds.top, equalTo(Math.round(icon.bounds.width() * 0.26f / 24f - (padDy - ((search.height - padDy - icon.bounds.width()) and 1)) / 2f)))
        val initialHint = search.hint?.toString()
        assertThat(initialHint, equalTo(deckPicker.getString(CommonString.search_decks)))
        search.onFocusChangeListener?.onFocusChange(search, true)
        assertThat(search.hint?.toString(), equalTo(""))
        search.onFocusChangeListener?.onFocusChange(search, false)
        assertThat(search.hint?.toString(), equalTo(initialHint))
    }

    @Test
    fun `round 5 item 3 - general settings removes redundant full-screen nav drawer toggle`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val frag = GeneralSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, frag)
                }
                assertThat(frag.findPreference<Preference>("gestureFullScreenNavigationDrawer"), nullValue())
            }
        }
    }

    @Test
    fun `round 8 items 3 and 4 - slower wave, instant clear with red dot removal on finish, subtle shadow on both circular buttons`() {
        assertThat(SyncWaterFillView.WAVE_PERIOD_MS, equalTo(2800L))
        setIntroductionSlidesShown(true)
        val deckPicker = startActivityNormallyOpenCollectionWithIntent(DeckPicker::class.java, Intent())
        val d = deckPicker.resources.displayMetrics.density

        val menu = org.robolectric.fakes.RoboMenu(deckPicker)
        val syncItem = menu.add(0, R.id.action_sync, 0, "Sync")
        val provider = SyncActionProvider(deckPicker)
        MenuItemCompat.setActionProvider(syncItem, provider)
        val syncActionView = provider.onCreateActionView(syncItem)
        syncItem.actionView = syncActionView
        deckPicker.setupMediaSyncMenuItem(menu)

        // Item 4: borderless circular surface with subtle 2dp shadow on sync button
        assertThat(syncActionView.background, instanceOf(GradientDrawable::class.java))
        assertThat((syncActionView.background as GradientDrawable).shape, equalTo(GradientDrawable.OVAL))
        assertThat(syncActionView.outlineProvider, equalTo(ViewOutlineProvider.BACKGROUND))
        assertThat(syncActionView.elevation, equalTo(SyncActionProvider.SUBTLE_SHADOW_ELEVATION_DP * d))

        // Item 4: three-dot overflow button in DeckPicker header has matching borderless circular shadow
        val headerRow = deckPicker.deckPickerBinding.deckpickerView.getChildAt(0) as ViewGroup
        val overflowBtn = (0 until headerRow.childCount).map { headerRow.getChildAt(it) }.filterIsInstance<ImageButton>().last()
        assertThat(overflowBtn.background, instanceOf(GradientDrawable::class.java))
        assertThat((overflowBtn.background as GradientDrawable).shape, equalTo(GradientDrawable.OVAL))
        assertThat(overflowBtn.elevation, equalTo(SyncActionProvider.SUBTLE_SHADOW_ELEVATION_DP * d))

        // R10 Item 1: idle red dot shifts +4dp right and +4dp up without clipping; removed immediately when syncing starts
        assertThat((syncActionView as ViewGroup).clipChildren, equalTo(false))
        assertThat(syncActionView.clipToPadding, equalTo(false))
        BadgeDrawableBuilder(deckPicker)
            .withColorAttr(com.ichi2.anki.common.android.R.attr.badgeWarningColor)
            .replaceBadge(provider)
        val baseBounds = (provider.icon as BadgeDrawable).badgeBounds()
        BadgeDrawableBuilder(deckPicker)
            .withColorAttr(com.ichi2.anki.common.android.R.attr.badgeWarningColor)
            .withOffsetDp(S.SP_4, -S.SP_4)
            .replaceBadge(provider)
        val shiftedBounds = (provider.icon as BadgeDrawable).badgeBounds()
        val shiftPx = kotlin.math.round(S.SP_4 * d).toInt()
        assertThat(shiftedBounds.left - baseBounds.left, equalTo(shiftPx))
        assertThat(shiftedBounds.top - baseBounds.top, equalTo(-shiftPx))

        val water = syncActionView.findViewById<SyncWaterFillView>(R.id.progress_indicator)
        deckPicker.updateSyncRing(true, 45)
        assertThat(water.isSyncing, equalTo(true))
        assertThat(water.isVisible, equalTo(true))
        assertThat(provider.icon is BadgeDrawable, equalTo(false))

        deckPicker.updateSyncRing(false)
        assertThat(water.isSyncing, equalTo(false))
        assertThat(water.isVisible, equalTo(false))
        assertThat(water.progress, equalTo(0))
        assertThat(provider.icon is BadgeDrawable, equalTo(false))
    }

    @Test
    fun `round 8 items 5 6 and 7 - single-choice dialog omits cancel, pre-applies pd16 inset window, and uses shareStyle tokens`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val genFrag = GeneralSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, genFrag)
                }
                val langPref = genFrag.findPreference<ListPreference>(activity.getString(R.string.pref_language_key))!!
                assertThat(AnchoredPreferenceDropdown.isShortDropdownCandidate(langPref), equalTo(false))
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(langPref), equalTo(false))
                genFrag.onDisplayPreferenceDialog(langPref)
                activity.supportFragmentManager.executePendingTransactions()

                val dlgFrag =
                    activity.supportFragmentManager.fragments
                        .filterIsInstance<UnifiedListPreferenceDialogFragmentCompat>()
                        .single()
                val dialog = dlgFrag.dialog as AlertDialog
                val d = activity.resources.displayMetrics.density
                fun dp(v: Int) = (v * d + 0.5f).toInt()

                // Item 5: no Cancel button and no empty buttonPanel space
                val negBtn = dialog.getButton(DialogInterface.BUTTON_NEGATIVE)
                assertThat(negBtn == null || !negBtn.isVisible, equalTo(true))
                val buttonPanel = dialog.findViewById<View>(androidx.appcompat.R.id.buttonPanel)
                assertThat(buttonPanel?.isVisible, equalTo(false))

                // Item 6 & 7: InsetDrawable(pd16) with RD_DLG (28dp) corner radius pre-applied
                val winBg = dialog.window?.decorView?.background
                assertThat(winBg, instanceOf(InsetDrawable::class.java))
                val insetPadding = android.graphics.Rect()
                winBg!!.getPadding(insetPadding)
                assertThat(insetPadding.left, equalTo(dp(S.PD_16)))
                assertThat(insetPadding.top, equalTo(dp(S.PD_16)))
                assertThat(insetPadding.right, equalTo(dp(S.PD_16)))
                assertThat(insetPadding.bottom, equalTo(dp(S.PD_16)))
                val innerShape = (winBg as InsetDrawable).drawable as GradientDrawable
                assertThat(innerShape.cornerRadius, equalTo(S.RD_DLG * d))

                // Item 7: shareStyle tokenized paddings on title_template, listContainer, and option rows
                val titleTemplate = dialog.findViewById<View>(androidx.appcompat.R.id.title_template)!!
                assertThat(titleTemplate.paddingLeft, equalTo(dp(S.PD_16)))
                assertThat(titleTemplate.paddingTop, equalTo(dp(S.PD_16)))
                assertThat(titleTemplate.paddingRight, equalTo(dp(S.PD_16)))
                assertThat(titleTemplate.paddingBottom, equalTo(dp(S.SP_8)))

                val custom = dialog.findViewById<ViewGroup>(androidx.appcompat.R.id.custom)!!
                val scroll = custom.getChildAt(0) as ScrollView
                val listContainer = scroll.getChildAt(0) as LinearLayout
                assertThat(listContainer.paddingLeft, equalTo(dp(S.PD_16)))
                assertThat(listContainer.paddingTop, equalTo(0))
                assertThat(listContainer.paddingRight, equalTo(dp(S.PD_16)))
                assertThat(listContainer.paddingBottom, equalTo(dp(S.PD_16)))

                val firstRow = listContainer.getChildAt(0) as LinearLayout
                assertThat(firstRow.paddingLeft, equalTo(dp(S.PD_16)))
                assertThat(firstRow.paddingTop, equalTo(dp(S.SP_12)))
                assertThat(firstRow.paddingRight, equalTo(dp(S.PD_16)))
                assertThat(firstRow.paddingBottom, equalTo(dp(S.SP_12)))
                assertThat((firstRow.background as GradientDrawable).cornerRadius, equalTo(S.RD_16 * d))
                if (listContainer.childCount > 1) {
                    val secondLp = listContainer.getChildAt(1).layoutParams as ViewGroup.MarginLayoutParams
                    assertThat(secondLp.topMargin, equalTo(dp(S.SP_8)))
                }

                dialog.dismiss()
            }
        }
    }

    @Test
    fun `round 9 - all dialogs unify via AlertDialogFacade with 4-side visible-edge symmetry, x-tag, and unified steppers`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val d = activity.resources.displayMetrics.density
                fun dp(v: Int) = (v * d + 0.5f).toInt()
                fun toDp(px: Int) = px / d

                // 1. General AlertDialogFacade.show { ... } automatically gets unified rd28, pd16, x-button-bar, and spring entrance
                val confirmDlg =
                    com.google.android.material.dialog.MaterialAlertDialogBuilder(activity).show {
                        setTitle("统一弹窗确认")
                        setMessage("确认执行操作？")
                        setPositiveButton("确定", null)
                        setNegativeButton("取消", null)
                    }
                val confirmBg = confirmDlg.window!!.decorView.background as InsetDrawable
                assertThat((confirmBg.drawable as GradientDrawable).cornerRadius, equalTo(S.RD_DLG * d))
                val confirmBtnPanel = confirmDlg.findViewById<View>(androidx.appcompat.R.id.buttonPanel)!!
                assertThat(confirmBtnPanel.tag, equalTo("x-button-bar"))
                assertThat(confirmBtnPanel.paddingBottom, equalTo(dp(S.PD_16)))
                val confirmPos = confirmDlg.getButton(DialogInterface.BUTTON_POSITIVE)
                if (confirmPos is com.google.android.material.button.MaterialButton) {
                    assertThat(confirmPos.insetTop, equalTo(0))
                    assertThat(confirmPos.insetBottom, equalTo(0))
                }
                val confirmTitle = confirmDlg.findViewById<View>(androidx.appcompat.R.id.title_template)!!
                assertThat(toDp(confirmTitle.paddingTop), equalTo(S.PD_16.toFloat()))
                assertThat(toDp(confirmTitle.paddingLeft), equalTo(S.PD_16.toFloat()))
                assertThat(toDp(confirmTitle.paddingRight), equalTo(S.PD_16.toFloat()))
                confirmDlg.dismiss()

                // 2. BackupLimitsPresenter: symmetric pd16 root padding, HT_56 row, W_64 value col, unified circular stepper buttons
                val syncFrag = SyncSettingsFragment()
                activity.supportFragmentManager.commitNow { add(R.id.settings_container, syncFrag) }
                val backupsPref = syncFrag.findPreference<Preference>(activity.getString(R.string.pref_backup_limits_screen_key))!!
                backupsPref.onPreferenceClickListener!!.onPreferenceClick(backupsPref)
                val backupDlg = ShadowAlertDialog.getLatestDialog() as AlertDialog
                val backupCustom = backupDlg.findViewById<ViewGroup>(androidx.appcompat.R.id.custom)!!
                val backupRoot = backupCustom.getChildAt(0) as LinearLayout
                assertThat(backupRoot.paddingTop, equalTo(dp(S.PD_16)))
                assertThat(backupRoot.paddingBottom, equalTo(dp(S.PD_16)))
                assertThat(backupRoot.paddingLeft, equalTo(dp(S.PD_16)))
                assertThat(backupRoot.paddingRight, equalTo(dp(S.PD_16)))
                val backupScroll = (0 until backupRoot.childCount).map { backupRoot.getChildAt(it) }.filterIsInstance<ScrollView>().single()
                val backupCard = backupScroll.getChildAt(0) as LinearLayout
                val firstRow = backupCard.getChildAt(0) as LinearLayout
                assertThat(firstRow.minimumHeight, equalTo(dp(S.HT_56)))
                assertThat(firstRow.paddingLeft, equalTo(dp(S.PD_16)))
                assertThat(firstRow.paddingRight, equalTo(dp(S.PD_16)))
                val minusIcon = firstRow.getChildAt(1)
                assertThat(minusIcon.background, instanceOf(GradientDrawable::class.java))
                assertThat((minusIcon.background as GradientDrawable).shape, equalTo(GradientDrawable.OVAL))
                backupDlg.dismiss()

                // 3. IncrementerNumberRangePreferenceCompat (Network timeout): tightened 16sp input, pd16 horizontal, unified stepper surface
                val timeoutPref = syncFrag.findPreference<com.ichi2.preferences.IncrementerNumberRangePreferenceCompat>(
                    activity.getString(R.string.sync_io_timeout_secs_key),
                )!!
                syncFrag.onDisplayPreferenceDialog(timeoutPref)
                activity.supportFragmentManager.executePendingTransactions()
                val incFrag =
                    activity.supportFragmentManager.fragments
                        .filterIsInstance<com.ichi2.preferences.IncrementerNumberRangePreferenceCompat.IncrementerNumberRangeDialogFragmentCompat>()
                        .single()
                val incDlg = incFrag.dialog as AlertDialog
                val incBg = incDlg.window!!.decorView.background as InsetDrawable
                assertThat((incBg.drawable as GradientDrawable).cornerRadius, equalTo(S.RD_DLG * d))
                val incBtnPanel = incDlg.findViewById<View>(androidx.appcompat.R.id.buttonPanel)!!
                assertThat(incBtnPanel.tag, equalTo("x-button-bar"))
                val incCustom = incDlg.findViewById<ViewGroup>(androidx.appcompat.R.id.custom)!!
                val incRoot = incCustom.getChildAt(0)
                assertThat(incRoot.paddingLeft, equalTo(dp(S.PD_16)))
                assertThat(incRoot.paddingRight, equalTo(dp(S.PD_16)))
                val decBtn = incRoot.findViewById<com.google.android.material.button.MaterialButton>(R.id.decrement_button)
                val incBtn = incRoot.findViewById<com.google.android.material.button.MaterialButton>(R.id.increment_button)
                assertThat(decBtn.strokeWidth, equalTo(S.bd05Px(activity)))
                assertThat(incBtn.strokeWidth, equalTo(S.bd05Px(activity)))
                assertThat(decBtn.elevation, equalTo(0f))
                val edit = incRoot.findViewById<EditText>(android.R.id.edit)
                assertThat(edit.textSize, equalTo(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, S.FS_16, activity.resources.displayMetrics)))
                incDlg.dismiss()
            }
        }
    }

    @Test
    fun `round 10 - short-option ListPreference uses right-side anchored dropdown with tap and long-press drag-slide selection`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val syncFrag = SyncSettingsFragment()
                activity.supportFragmentManager.commitNow {
                    add(R.id.settings_container, syncFrag)
                }
                val mediaPref = syncFrag.findPreference<ListPreference>(activity.getString(R.string.sync_fetch_media_key))!!
                assertThat(AnchoredPreferenceDropdown.isShortDropdownCandidate(mediaPref), equalTo(true))

                // Tap opens anchored PopupWindow instead of UnifiedListPreferenceDialogFragmentCompat
                syncFrag.onDisplayPreferenceDialog(mediaPref)
                activity.supportFragmentManager.executePendingTransactions()
                assertThat(
                    activity.supportFragmentManager.fragments.filterIsInstance<UnifiedListPreferenceDialogFragmentCompat>().isEmpty(),
                    equalTo(true),
                )
                val popup = shadowOf(RuntimeEnvironment.getApplication()).latestPopupWindow
                assertThat(popup, notNullValue())
                assertThat(popup.isShowing, equalTo(true))
                val content = popup.contentView as LinearLayout
                val d = activity.resources.displayMetrics.density
                assertThat((content.background as GradientDrawable).cornerRadius, equalTo(S.RD_24 * d))
                // R11: option rows have SP_4 vertical separation and clean non-merged styling (no solid green block on tap-open)
                val row1Lp = content.getChildAt(1).layoutParams as LinearLayout.LayoutParams
                assertThat(row1Lp.topMargin, equalTo((S.SP_4 * d).toInt()))
                assertThat((0 until content.childCount).count { content.getChildAt(it).background != null }, equalTo(0))
                assertThat(content.childCount, equalTo(mediaPref.entries.size))
                // Click second option to select and dismiss
                val targetValue = mediaPref.entryValues[1].toString()
                content.getChildAt(1).performClick()
                assertThat(mediaPref.value, equalTo(targetValue))
                assertThat(popup.isShowing, equalTo(false))

                // Long-press drag-slide session: hover item 2 and release to confirm
                val session = AnchoredPreferenceDropdown.show(syncFrag.listView, mediaPref, dragMode = true)
                assertThat(session.popup.isShowing, equalTo(true))
                session.updateHoveredIndex(2)
                assertThat(session.hoveredIndex, equalTo(2))
                // R11: during drag-hover, at most 1 row (only hoveredIndex) has clPriSoft highlight — never merged with selectedIndex
                val dragContent = session.popup.contentView as LinearLayout
                assertThat((0 until dragContent.childCount).count { dragContent.getChildAt(it).background != null }, equalTo(1))
                assertThat(dragContent.getChildAt(2).background, instanceOf(GradientDrawable::class.java))
                session.commitDragSelectionAndDismiss()
                assertThat(mediaPref.value, equalTo(mediaPref.entryValues[2].toString()))
                assertThat(session.popup.isShowing, equalTo(false))

                // Verify long-label preference (fullscreen_mode_preference) stays on unified dialog
                val revFrag = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow {
                    replace(R.id.settings_container, revFrag)
                }
                val fullscreenPref = revFrag.findPreference<ListPreference>(activity.getString(R.string.fullscreen_mode_preference))!!
                assertThat(AnchoredPreferenceDropdown.isShortDropdownCandidate(fullscreenPref), equalTo(false))
                val answerPosPref = revFrag.findPreference<ListPreference>(activity.getString(R.string.answer_buttons_position_preference))!!
                assertThat(AnchoredPreferenceDropdown.isShortDropdownCandidate(answerPosPref), equalTo(true))
                // R11: duplicate left summary suppression (SimpleSummaryProvider -> hidden; explicit purpose summary -> kept)
                assertThat(AnchoredPreferenceDropdown.shouldHideLeftSummary(answerPosPref), equalTo(true))
                val customSummaryPref =
                    ListPreference(activity).apply {
                        entries = arrayOf("开启", "关闭")
                        entryValues = arrayOf("1", "0")
                        value = "1"
                        summary = "控制自动同步行为"
                    }
                assertThat(AnchoredPreferenceDropdown.shouldHideLeftSummary(customSummaryPref), equalTo(false))

                // R11: HeaderFragment uses SP_TITLE_20 (20dp) section-title top gap while ReviewerOptionsFragment uses SP_TITLE_16 (16dp)
                val headerFrag = HeaderFragment()
                activity.supportFragmentManager.commitNow { replace(R.id.settings_container, headerFrag) }
                assertThat(S.SP_TITLE_20, equalTo(20))
                assertThat(S.SP_TITLE_16, equalTo(16))
                val hrv = headerFrag.listView
                hrv.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                )
                hrv.layout(0, 0, 1080, 1920)
                val hAdapter = hrv.adapter as androidx.preference.PreferenceGroupAdapter
                val hDeco = (0 until hrv.itemDecorationCount).map { hrv.getItemDecorationAt(it) }.filterIsInstance<SettingsGroupedCardDecoration>().single()
                var hCats = 0
                for (i in 0 until hrv.childCount) {
                    val child = hrv.getChildAt(i)
                    val pos = hrv.getChildAdapterPosition(child)
                    if (pos != androidx.recyclerview.widget.RecyclerView.NO_POSITION && hAdapter.getItem(pos) is androidx.preference.PreferenceCategory) {
                        val rect = android.graphics.Rect()
                        hDeco.getItemOffsets(rect, child, hrv, androidx.recyclerview.widget.RecyclerView.State())
                        assertThat(rect.top, equalTo((S.SP_TITLE_20 * d + 0.5f).toInt()))
                        assertThat(rect.bottom, equalTo((S.SP_8 * d + 0.5f).toInt()))
                        hCats++
                    }
                }
                assertThat(hCats, org.hamcrest.Matchers.greaterThanOrEqualTo(1))
            }
        }
    }

    @Test
    fun `r16 - dropdown has no dim scrim and short options use inline segmented control`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val syncFrag = SyncSettingsFragment()
                activity.supportFragmentManager.commitNow { replace(R.id.settings_container, syncFrag) }
                val mediaPref = syncFrag.findPreference<ListPreference>(activity.getString(R.string.sync_fetch_media_key))!!
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(mediaPref), equalTo(false))
                val session = AnchoredPreferenceDropdown.show(syncFrag.listView, mediaPref, dragMode = false)
                val lp = session.popup.contentView.rootView.layoutParams as? android.view.WindowManager.LayoutParams
                assertThat((lp?.flags ?: 0) and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND, equalTo(0))
                session.dismiss()

                val revFrag = ReviewerOptionsFragment()
                activity.supportFragmentManager.commitNow { replace(R.id.settings_container, revFrag) }
                val hidePref = revFrag.findPreference<ListPreference>(activity.getString(R.string.hide_system_bars_key))!!
                val framePref = revFrag.findPreference<ListPreference>(activity.getString(R.string.reviewer_frame_style_key))!!
                val answerPref = revFrag.findPreference<ListPreference>(activity.getString(R.string.answer_buttons_position_preference))!!
                val toolbarPref = revFrag.findPreference<ListPreference>(activity.getString(R.string.reviewer_toolbar_position_key))!!
                val fsPref = revFrag.findPreference<ListPreference>(activity.getString(R.string.fullscreen_mode_preference))!!

                assertThat(AnchoredPreferenceDropdown.isHideSystemBarsMultiSelect(hidePref), equalTo(true))
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(hidePref), equalTo(true))
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(framePref), equalTo(true))
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(answerPref), equalTo(true))
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(toolbarPref), equalTo(true))
                assertThat(AnchoredPreferenceDropdown.isInlineSegmentedCandidate(fsPref), equalTo(true))
                assertThat(AnchoredPreferenceDropdown.isFullscreenModeInline(fsPref), equalTo(true))

                // Verify hideSystemBars 2-segment bitmask toggles: none(0) -> status(1) -> all(3) -> nav(2) -> none(0)
                hidePref.value = hidePref.entryValues[0].toString()
                val rv = revFrag.listView
                rv.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(8000, View.MeasureSpec.EXACTLY),
                )
                rv.layout(0, 0, 1080, 8000)
                for (i in 0 until rv.childCount) AnchoredPreferenceDropdown.bindRow(rv, rv.getChildAt(i))
                val hideRow = AnchoredPreferenceDropdown.findAnchorView(rv, hidePref)!!
                val segBox =
                    hideRow.findViewWithTag<AnchoredPreferenceDropdown.SegmentedDirectSelectView>(
                        AnchoredPreferenceDropdown.TAG_INLINE_SEGMENTED,
                    )!!
                assertThat(segBox.multiSelect, equalTo(true))
                assertThat(segBox.slidingIndicator, nullValue())
                assertThat(segBox.segmentViews.size, equalTo(2))
                val statusBtn = segBox.segmentViews[0]
                val navBtn = segBox.segmentViews[1]
                assertThat(statusBtn.isSelected, equalTo(false))
                assertThat(navBtn.isSelected, equalTo(false))
                assertThat(statusBtn.foreground, nullValue())
                assertThat(statusBtn.text.toString().contains("✓"), equalTo(false))

                statusBtn.performClick()
                assertThat(hidePref.value, equalTo(hidePref.entryValues[1].toString()))
                navBtn.performClick()
                assertThat(hidePref.value, equalTo(hidePref.entryValues[3].toString()))
                statusBtn.performClick()
                assertThat(hidePref.value, equalTo(hidePref.entryValues[2].toString()))
                navBtn.performClick()
                assertThat(hidePref.value, equalTo(hidePref.entryValues[0].toString()))

                // R21: FrameStyle defaults to BOX and is hidden in Modern study screen; toolbarPosition keeps 280ms slide on rebind
                assertThat(com.ichi2.anki.settings.Prefs.frameStyle, equalTo(com.ichi2.anki.settings.enums.FrameStyle.BOX))
                assertThat(framePref.isVisible, equalTo(false))
                assertThat((rv.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations, equalTo(false))

                // R17 + R21: Single-select segmented control (toolbarPosition) uses one sliding indicator, no tap highlight, and keeps 280ms slide across rebind
                val toolbarRow = AnchoredPreferenceDropdown.findAnchorView(rv, toolbarPref)!!
                val toolbarSeg =
                    toolbarRow.findViewWithTag<AnchoredPreferenceDropdown.SegmentedDirectSelectView>(
                        AnchoredPreferenceDropdown.TAG_INLINE_SEGMENTED,
                    )!!
                assertThat(toolbarSeg.multiSelect, equalTo(false))
                assertThat(toolbarSeg.slidingIndicator, notNullValue())
                assertThat(toolbarSeg.findViewWithTag<View>(AnchoredPreferenceDropdown.TAG_SLIDING_INDICATOR), notNullValue())
                toolbarSeg.segmentViews.forEach { seg ->
                    assertThat(seg.background, nullValue())
                    assertThat(seg.foreground, nullValue())
                }
                toolbarSeg.segmentViews[1].performClick()
                assertThat(toolbarPref.value, equalTo(toolbarPref.entryValues[1].toString()))
                assertThat(toolbarSeg.segmentViews[1].isSelected, equalTo(true))
                val wasAnimating = toolbarSeg.isSlideAnimating()
                AnchoredPreferenceDropdown.bindRow(rv, toolbarRow)
                assertThat(toolbarSeg.isSlideAnimating(), equalTo(wasAnimating))

                // R20: Top Classic/Modern switcher restored to pre-R17 LinearLayout style (2 tabs)
                val modeSeg = revFrag.segmentedBarView!!
                assertThat(modeSeg, instanceOf(LinearLayout::class.java))
                assertThat(modeSeg.childCount, equalTo(2))

                // R17: fullscreenMode inline 3-segment single-select keeps values 0/1/2
                revFrag.selectMode(false)
                advanceRobolectricLooper()
                rv.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(8000, View.MeasureSpec.EXACTLY),
                )
                rv.layout(0, 0, 1080, 8000)
                for (i in 0 until rv.childCount) AnchoredPreferenceDropdown.bindRow(rv, rv.getChildAt(i))
                val fsRow = AnchoredPreferenceDropdown.findAnchorView(rv, fsPref)!!
                val fsSeg =
                    fsRow.findViewWithTag<AnchoredPreferenceDropdown.SegmentedDirectSelectView>(
                        AnchoredPreferenceDropdown.TAG_INLINE_SEGMENTED,
                    )!!
                assertThat(fsSeg.multiSelect, equalTo(false))
                assertThat(fsSeg.slidingIndicator, notNullValue())
                assertThat(fsSeg.segmentViews.size, equalTo(3))
                fsSeg.segmentViews[2].performClick()
                assertThat(fsPref.value, equalTo("2"))
            }
        }
    }

    @Test
    fun `r17 - preference titles omit trailing colons`() {
        val zhConfig = android.content.res.Configuration(targetContext.resources.configuration).apply {
            setLocale(java.util.Locale.SIMPLIFIED_CHINESE)
        }
        val zhCtx = targetContext.createConfigurationContext(zhConfig)
        val toolbarTitle = zhCtx.getString(CommonString.toolbar_position)
        assertThat(toolbarTitle.endsWith(":"), equalTo(false))
        assertThat(toolbarTitle.endsWith("："), equalTo(false))
    }

    @Test
    fun `id550 - unified search styling binds cursor, separates bias, skips readonly, and respects contrast`() {
        val ctx = androidx.appcompat.view.ContextThemeWrapper(targetContext, com.ichi2.anki.common.android.R.style.Theme_AnkiDroid)
        val d = ctx.resources.displayMetrics.density

        // 1. AccessibleSearchView expands -> unified style + idempotency + clears initial src padding
        val sv = com.ichi2.ui.AccessibleSearchView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(600, (S.HT_44 * d).toInt())
            queryHint = "搜索"
            findViewById<TextView>(androidx.appcompat.R.id.search_src_text)?.setPadding(8, 12, 8, 20)
        }
        sv.onActionViewExpanded()
        val src = sv.findViewById<EditText>(androidx.appcompat.R.id.search_src_text)!!
        assertThat(src.paddingTop == 12 && src.paddingBottom == 20, equalTo(false))
        assertThat(src.getTag(com.ichi2.anki.common.android.R.id.share_style_search_bound), equalTo(true))
        val firstCursor = if (android.os.Build.VERSION.SDK_INT >= 29) src.textCursorDrawable else null
        sv.onActionViewExpanded()
        assertThat(src.hint?.toString(), equalTo("搜索"))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            assertThat(src.textCursorDrawable === firstCursor, equalTo(true))
            val c = requireNotNull(firstCursor)
            val expectedH = (src.textSize * 1.16f + 0.5f).toInt()
            assertThat(c.intrinsicHeight, equalTo(expectedH))
            assertThat(c.intrinsicWidth, equalTo((2 * d + 0.5f).toInt().coerceAtLeast(1)))
        }

        // 2. CardBrowserSearchView reuses parent expansion and separates glyphBias from textOffY
        val bsv = com.ichi2.ui.CardBrowserSearchView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(600, (S.HT_44 * d).toInt())
            queryHint = "搜索"
        }
        bsv.onActionViewExpanded()
        assertThat(bsv.getTag(com.ichi2.anki.common.android.R.id.share_style_search_bound), equalTo(true))

        val biasField = EditText(ctx).apply {
            hint = "搜索"
            textSize = 14f
            layout(0, 0, 400, (S.HT_44 * d).toInt())
        }
        val fm = biasField.paint.fontMetricsInt
        val r = android.graphics.Rect()
        biasField.paint.getTextBounds("搜索", 0, 2, r)
        val glyphBias = fm.ascent + fm.descent - r.top - r.bottom
        S.applySearchBar(biasField, "搜索", textOffY = 6, showIcon = false)
        assertThat(biasField.compoundDrawablesRelative[0], nullValue())
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val c = requireNotNull(biasField.textCursorDrawable)
            c.setBounds(0, 0, 5, 100)
            assertThat((c.bounds.top + c.bounds.bottom) / 2, equalTo((100 - (biasField.paddingTop - biasField.paddingBottom)) / 2))
        }

        // 3. Read-only TextView (drawer capsule) never binds textCursorDrawable
        val ro = TextView(ctx).apply {
            text = "搜索设置"
            textSize = 14f
            layout(0, 0, 400, (S.HT_44 * d).toInt())
        }
        S.applySearchBar(ro, ro.text, S.clTx2(ctx))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            assertThat(ro.textCursorDrawable, nullValue())
        }
        assertThat(ro.compoundDrawablesRelative[0], notNullValue())

        // 4. Custom dark-bar contrast tint/cursorColor (DeckSelectionDialog & TagsDialog)
        val fg = android.graphics.Color.WHITE
        val darkSv = com.ichi2.ui.AccessibleSearchView(ctx).apply {
            layoutParams = ViewGroup.LayoutParams(600, (S.HT_44 * d).toInt())
            queryHint = "筛选"
            searchTint = fg
            searchCursorColor = fg
        }
        darkSv.onActionViewExpanded()
        val darkSrc = darkSv.findViewById<EditText>(androidx.appcompat.R.id.search_src_text)!!
        assertThat(darkSrc.currentTextColor, equalTo(fg))
        assertThat(darkSrc.currentHintTextColor, equalTo((fg and 0xFFFFFF) or 0xB3000000.toInt()))
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val gd = darkSrc.textCursorDrawable as? GradientDrawable
            assertThat(gd?.color?.defaultColor, equalTo(fg))
        }

        // 5. alignSearchField binds cursor without adding duplicate compound icon
        val wrapper = LinearLayout(ctx)
        val prefInput = EditText(ctx).apply {
            id = com.bytehamster.lib.preferencesearch.R.id.search
            hint = "Search"
            textSize = 18f
        }
        wrapper.addView(prefInput)
        MyTopAppBarView.alignSearchField(wrapper, com.bytehamster.lib.preferencesearch.R.id.search)
        assertThat(prefInput.compoundDrawablesRelative[0], nullValue())
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            val c = requireNotNull(prefInput.textCursorDrawable)
            assertThat(c.intrinsicHeight, equalTo((prefInput.textSize * 1.16f + 0.5f).toInt()))
        }

        // 6. alignSearchField hides anonymous leading ImageView and routes through unified icon
        val wrapper2 = LinearLayout(ctx)
        val leadIcon = android.widget.ImageView(ctx)
        val prefInput2 = EditText(ctx).apply {
            id = com.bytehamster.lib.preferencesearch.R.id.search
            hint = "Search"
            textSize = 18f
        }
        wrapper2.addView(leadIcon)
        wrapper2.addView(prefInput2)
        MyTopAppBarView.alignSearchField(wrapper2, com.bytehamster.lib.preferencesearch.R.id.search)
        assertThat(leadIcon.visibility, equalTo(View.GONE))
        assertThat(prefInput2.compoundDrawablesRelative[0], notNullValue())
        assertThat(prefInput2.paddingStart > 0, equalTo(true))
    }

    @Test
    fun `grouped card decoration restores card ripple after resetState and dropdown uses frame-0 mask with gap`() {
        launchActivity<PreferencesActivity>(PreferencesDestination.Root).use { scenario ->
            scenario.onActivity { activity ->
                val adv = AdvancedSettingsFragment()
                activity.supportFragmentManager.commitNow { replace(R.id.settings_container, adv) }
                val rv = adv.listView
                rv.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
                rv.layout(0, 0, 1080, 1920)
                val dbgPref = adv.findPreference<ListPreference>(activity.getString(R.string.card_debug_console_mode_key))!!
                val row = AnchoredPreferenceDropdown.findAnchorView(rv, dbgPref)!!
                val deco = (0 until rv.itemDecorationCount).map { rv.getItemDecorationAt(it) }.filterIsInstance<SettingsGroupedCardDecoration>().single()
                val rect = android.graphics.Rect()
                deco.getItemOffsets(rect, row, rv, androidx.recyclerview.widget.RecyclerView.State())
                val cardBg = row.background
                val maskOnly = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x1F000000),
                    null,
                    android.graphics.drawable.ColorDrawable(android.graphics.Color.WHITE),
                )
                row.background = maskOnly
                deco.getItemOffsets(rect, row, rv, androidx.recyclerview.widget.RecyclerView.State())
                assertThat(row.background, org.hamcrest.Matchers.sameInstance(cardBg))

                val d = activity.resources.displayMetrics.density
                val session = AnchoredPreferenceDropdown.show(row, dbgPref, dragMode = false)
                val lp = session.popup.contentView.rootView.layoutParams as? android.view.WindowManager.LayoutParams
                assertThat((lp?.flags ?: 0) and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND, equalTo(0))
                val scrim = (row.rootView as ViewGroup).findViewWithTag<View>(S.TAG_POPUP_MASK)
                assertThat(scrim, notNullValue())
                assertThat((scrim.background as android.graphics.drawable.ColorDrawable).color, equalTo(S.maskColor()))
                val loc = IntArray(2).also(row::getLocationInWindow)
                assertThat(lp?.y, equalTo(loc[1] + row.height + (S.SP_4 * d).toInt()))
                session.dismiss()
                assertThat((row.rootView as ViewGroup).findViewWithTag<View>(S.TAG_POPUP_MASK), nullValue())
            }
        }
    }
}
