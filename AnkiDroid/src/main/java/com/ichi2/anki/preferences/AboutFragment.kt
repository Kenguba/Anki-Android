// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences

import android.content.Context
import android.content.res.ColorStateList
import android.os.Bundle
import android.text.format.DateFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.text.parseAsHtml
import androidx.core.view.isNotEmpty
import androidx.fragment.app.Fragment
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.ichi2.anki.AnkiDroidApp
import com.ichi2.anki.BuildConfig
import com.ichi2.anki.CollectionManager.TR
import com.ichi2.anki.CommonString
import com.ichi2.anki.R
import com.ichi2.anki.common.destinations.ChangelogDestination
import com.ichi2.anki.common.destinations.navigate
import com.ichi2.anki.common.utils.android.showThemedToast
import com.ichi2.anki.databinding.FragmentAboutBinding
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.scheduling.Fsrs
import com.ichi2.anki.servicelayer.DebugInfoService
import com.ichi2.anki.settings.Prefs
import com.ichi2.anki.ui.internationalization.sentenceCase
import com.ichi2.anki.utils.openUrl
import com.ichi2.utils.IntentUtil
import com.ichi2.utils.TruncatedString
import com.ichi2.utils.VersionUtils.pkgVersionName
import com.ichi2.utils.copyToClipboard
import com.ichi2.utils.show
import dev.androidbroadcast.vbpd.viewBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.R.attr as A
import android.widget.LinearLayout.LayoutParams as Lp
import com.ichi2.anki.common.android.R as CommonR
import com.ichi2.anki.common.style.ShareStyleTokens as S
import net.ankiweb.rsdroid.BuildConfig as BackendBuildConfig

class AboutFragment : Fragment(R.layout.fragment_about) {
    @VisibleForTesting
    val binding by viewBinding(FragmentAboutBinding::bind)

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        binding.myTopAppBar.setOnNavigationClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }

        val c = requireContext()
        val d = resources.displayMetrics.density
        val pd = (S.PD_16 * d).toInt()
        val tf = S.semiboldTypeface()
        val tx = S.clTx(c)
        val tx2 = S.clTx2(c)

        binding.aboutAppName.typeface = tf
        binding.version.typeface = tf
        binding.buildDate.text =
            SimpleDateFormat(DateFormat.getBestDateTimePattern(Locale.getDefault(), "d MMM yyyy"))
                .format(Date(BuildConfig.BUILD_TIME))
        binding.version.text = pkgVersionName
        binding.backendVersion.text =
            "(anki " + BackendBuildConfig.ANKI_DESKTOP_VERSION + " / " + BackendBuildConfig.ANKI_COMMIT_HASH.subSequence(0, 8) + ")"
        binding.fsrsVersion.text = Fsrs.displayVersion?.let { "($it)" } ?: ""
        binding.appLogo.setOnClickListener(DeveloperOptionsSecretClickListener(this))

        fun LinearLayout.addDivider() {
            if (isNotEmpty()) {
                addView(View(c).apply { setBackgroundColor(S.clLn(c)) }, Lp(-1, S.bd05Px(c)).apply { setMargins(pd, 0, pd, 0) })
            }
        }

        fun LinearLayout.addSection(
            @StringRes titleRes: Int,
            desc: String,
            links: List<Pair<String, Int>>,
        ) {
            addDivider()
            val sec = LinearLayout(c).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(pd, pd, pd, pd)
            }
            sec.addView(TextView(c).apply { text = getString(titleRes); textSize = S.FS_16; setTextColor(tx); typeface = tf })
            sec.addView(
                TextView(c).apply { text = desc; textSize = 13f; setTextColor(tx2) },
                Lp(-1, -2).apply { topMargin = (S.SP_4 * d).toInt() },
            )
            val cg = ChipGroup(c).apply { chipSpacingHorizontal = (S.SP_8 * d).toInt(); chipSpacingVertical = 0 }
            val priSoft = ColorStateList.valueOf(S.clPriSoft(c))
            val onPri = S.clOnPriContainer(c)
            val sw = S.widgetStrokeWidthPx(c).toFloat()
            val sc = ColorStateList.valueOf(S.widgetStrokeColor(c))
            for ((label, urlRes) in links) {
                cg.addView(
                    Chip(c).apply {
                        text = label
                        isCheckable = false
                        setEnsureMinTouchTargetSize(true)
                        chipMinHeight = 32f * d
                        chipBackgroundColor = priSoft
                        setTextColor(onPri)
                        typeface = tf
                        textSize = S.FS_CAP
                        chipStrokeWidth = sw
                        chipStrokeColor = sc
                        shapeAppearanceModel = shapeAppearanceModel.withCornerSize(S.RD_FULL * d)
                        setOnClickListener { openUrl(urlRes) }
                    },
                )
            }
            sec.addView(cg, Lp(-1, -2).apply { topMargin = (S.SP_4 * d).toInt() })
            addView(sec, Lp(-1, -2))
        }

        val contribStr = if (BuildConfig.SHOW_DONATE_LINKS) CommonString.about_contributors_description else CommonString.about_contributors_description_no_donate
        binding.infoCardBody.addSection(
            CommonString.contributors_title,
            getString(contribStr, "", "").parseAsHtml().toString(),
            listOf(
                getString(CommonString.contributors_title) to R.string.link_contributors,
                getString(CommonString.help_item_support_develop_ankidroid) to R.string.link_contribution,
            ),
        )
        binding.infoCardBody.addSection(
            CommonString.license,
            (getString(CommonString.license_description, "", "", "") + "<br>" + getString(CommonString.other_licenses, "")).parseAsHtml().toString(),
            listOf(
                "GPL-3.0" to R.string.licence_wiki,
                "AGPL-3.0" to R.string.link_agpl_wiki,
                "GitHub" to R.string.link_source,
                getString(CommonString.license) to R.string.dependency_license_wiki,
            ),
        )
        if (BuildConfig.SHOW_DONATE_LINKS) {
            binding.infoCardBody.addSection(
                CommonString.help_item_support_opencollective_donate,
                getString(CommonString.donate_description, "").parseAsHtml().toString(),
                listOf(getString(CommonString.help_item_support_opencollective_donate) to R.string.link_opencollective_donate),
            )
        }

        val ripple = TypedValue().also { c.theme.resolveAttribute(A.selectableItemBackground, it, true) }.resourceId
        val chevron = ContextCompat.getDrawable(c, CommonR.drawable.ic_chevron_right)?.mutate()?.apply { setTint(tx2) }

        fun LinearLayout.addActionRow(label: String, onClick: () -> Unit) {
            addDivider()
            addView(
                TextView(c).apply {
                    text = label
                    textSize = S.FS_16
                    setTextColor(tx)
                    gravity = Gravity.CENTER_VERTICAL
                    minHeight = (S.TP_48 * d).toInt()
                    setPadding(pd, 0, pd, 0)
                    if (ripple != 0) setBackgroundResource(ripple)
                    setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, chevron?.constantState?.newDrawable()?.mutate(), null)
                    setOnClickListener { onClick() }
                },
                Lp(-1, -2),
            )
        }

        binding.actionsCardBody.addActionRow(getString(CommonString.info_rate)) {
            IntentUtil.tryOpenIntent(requireActivity(), AnkiDroidApp.getMarketIntent(c))
        }
        binding.actionsCardBody.addActionRow(getString(CommonString.open_changelog)) { navigate(ChangelogDestination) }
        binding.actionsCardBody.addActionRow(TR.sentenceCase.copyDebugInfo) { copyDebugInfo() }
    }

    private fun copyDebugInfo() {
        launchCatchingTask {
            val debugInfo = withContext(Dispatchers.IO) { DebugInfoService.getDebugInfo(requireContext()) }
            requireContext().copyToClipboard(
                TruncatedString.from(debugInfo),
                failureMessageId = CommonString.about_ankidroid_error_copy_debug_info,
            )
        }
    }

    private class DeveloperOptionsSecretClickListener(
        val fragment: Fragment,
    ) : View.OnClickListener {
        private var clickCount = 0
        private val clickLimit = 6

        override fun onClick(view: View) {
            if (Prefs.isDeveloperOptionsEnabled) return
            if (++clickCount == clickLimit) showEnableDeveloperOptionsDialog(view.context)
        }

        fun showEnableDeveloperOptionsDialog(context: Context) {
            AlertDialog.Builder(context).show {
                setTitle(CommonString.dev_options_enabled_pref)
                setIcon(R.drawable.ic_warning)
                setMessage(CommonString.dev_options_warning)
                setPositiveButton(CommonString.dialog_ok) { _, _ -> enableDeveloperOptions(context) }
                setNegativeButton(CommonString.dialog_cancel) { _, _ -> clickCount = 0 }
                setCancelable(false)
            }
        }

        fun enableDeveloperOptions(context: Context) {
            Prefs.isDeveloperOptionsEnabled = true
            fragment.requireActivity().recreate()
            showThemedToast(context, R.string.dev_options_enabled_msg, shortLength = true)
        }
    }
}
