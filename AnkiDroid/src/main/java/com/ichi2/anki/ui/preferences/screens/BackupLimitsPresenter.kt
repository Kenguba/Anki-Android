// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.preferences.screens

import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import anki.config.Preferences.BackupLimits
import com.ichi2.anki.CollectionManager
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.CommonString
import com.ichi2.anki.launchCatchingTask
import com.ichi2.anki.snackbar.showSnackbar
import com.ichi2.anki.ui.windows.managespace.CollectionDirectoryProvider
import com.ichi2.anki.ui.windows.managespace.collectionDirectoryExists
import com.ichi2.anki.ui.windows.managespace.ensureCanWriteToOrCreateCollectionDirectory
import com.ichi2.anki.utils.getUserFriendlyErrorText
import com.ichi2.utils.applyUnifiedStyle
import com.ichi2.utils.show
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import android.R.attr as A
import android.widget.LinearLayout.LayoutParams as Lp
import com.ichi2.anki.common.android.R as CommonR
import com.ichi2.anki.common.style.ShareStyleTokens as S

sealed interface State {
    data object Fetching : State

    class Fetched(val backupLimits: BackupLimits) : State

    sealed interface Error : State {
        data object NoCollection : Error

        class Exception(val exception: kotlin.Exception) : Error
    }
}

class BackupLimitsViewModel : ViewModel(), CollectionDirectoryProvider {
    override val collectionDirectory = CollectionManager.getCollectionDirectory()
    val flowOfState = MutableStateFlow<State>(State.Fetching)

    fun launchFetchingOfBackupLimits() =
        viewModelScope.launch {
            flowOfState.emit(
                try {
                    ensureCanWriteToOrCreateCollectionDirectory()
                    if (!collectionDirectoryExists()) {
                        State.Error.NoCollection
                    } else {
                        State.Fetched(withCol { backend.getPreferences().backups })
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    State.Error.Exception(e)
                },
            )
        }

    suspend fun updateBackupLimits(block: BackupLimits.Builder.() -> Unit) {
        val updated =
            withCol {
                val p = backend.getPreferences()
                val b = p.backups.toBuilder().apply(block).build()
                backend.setPreferences(p.toBuilder().setBackups(b).build())
                b
            }
        flowOfState.emit(State.Fetched(updated))
    }
}

private class LimitRow(
    @StringRes val title: Int,
    val min: Int,
    val max: Int,
    @StringRes val unitRes: Int? = null,
    val get: (BackupLimits) -> Int,
    val set: BackupLimits.Builder.(Int) -> Unit,
)

/** Single-layer dialog controller for adjusting automatic backup limits in place. */
class BackupLimitsPresenter(private val host: Fragment) {
    private val viewModel: BackupLimitsViewModel by host.viewModels()

    fun openDialog(): AlertDialog {
        val c = host.requireContext()
        val d = c.resources.displayMetrics.density

        fun dp(v: Int) = (v * d).toInt()

        val pd = dp(S.PD_16)
        val p12 = dp(12)
        val tp = dp(S.TP_48)
        val tf = S.semiboldTypeface()
        val tx = S.clTx(c)
        val tx2 = S.clTx2(c)
        val bg = S.clCard2(c).takeIf { it != S.clDialog(c) } ?: S.clCard(c)

        fun col() = LinearLayout(c).apply { orientation = LinearLayout.VERTICAL }

        fun mw() = Lp(-1, -2)

        fun View.bg(id: Int) {
            TypedValue().also { c.theme.resolveAttribute(id, it, true) }.resourceId.takeIf { it != 0 }?.let(::setBackgroundResource)
        }

        fun tv(t: String, sp: Float, b: Boolean = true) =
            TextView(c).also {
                it.text = t
                it.textSize = sp
                it.setTextColor(if (b) tx else tx2)
                if (b) it.typeface = tf
            }

        fun iconBtn(res: Int, tint: Int, desc: String) =
            ImageView(c).apply {
                setImageResource(res)
                setColorFilter(tint)
                contentDescription = desc
                bg(A.selectableItemBackgroundBorderless)
                setPadding(p12, p12, p12, p12)
            }

        val root = col().apply { setPadding(pd, p12, pd, pd) }
        val hdr = LinearLayout(c).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(S.SP_8)) }
        val hTxt = col().apply {
            addView(tv(CollectionManager.TR.preferencesBackups(), S.FS_17))
            addView(tv(host.getString(CommonString.pref__backups__dialog_note), S.FS_CAP, false), mw().apply { topMargin = dp(2) })
        }
        hdr.addView(hTxt, mw())
        root.addView(hdr, mw())

        val statusTv = tv("", S.FS_CAP, false).apply { isVisible = false }
        root.addView(statusTv, mw().apply { bottomMargin = dp(S.SP_8) })

        val sw = S.widgetStrokeWidthPx(c)
        val card = col().apply {
            clipToOutline = true
            background = GradientDrawable().apply {
                cornerRadius = S.RD_16 * d
                setColor(bg)
                if (sw > 0) setStroke(sw, S.widgetStrokeColor(c))
            }
        }

        val rows = listOf(
            LimitRow(CommonString.pref__minutes_between_automatic_backups__title, 5, 99999, CommonString.pref__backups__unit_minutes, { it.minimumIntervalMins }) { minimumIntervalMins = it },
            LimitRow(CommonString.pref__daily_backups_to_keep__title, 0, 99999, null, { it.daily }) { daily = it },
            LimitRow(CommonString.pref__weekly_backups_to_keep__title, 0, 99999, null, { it.weekly }) { weekly = it },
            LimitRow(CommonString.pref__monthly_backups_to_keep__title, 0, 99999, null, { it.monthly }) { monthly = it },
        )

        fun snack(state: State) =
            when (state) {
                is State.Fetching -> host.showSnackbar(CommonString.pref__etc__snackbar__fetching)
                is State.Error.NoCollection -> host.showSnackbar(CommonString.pref__etc__snackbar__no_collection)
                is State.Error.Exception -> host.showSnackbar(text = c.getUserFriendlyErrorText(state.exception))
                is State.Fetched -> Unit
            }

        val binders = rows.mapIndexed { idx, spec ->
            if (idx > 0) card.addView(View(c).apply { setBackgroundColor(S.clLn(c)) }, Lp(-1, S.bd05Px(c)).apply { setMargins(pd, 0, pd, 0) })
            val r = LinearLayout(c).apply {
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(pd, dp(S.SP_8), dp(S.SP_8), dp(S.SP_8))
                setOnClickListener { snack(viewModel.flowOfState.value) }
            }
            r.addView(tv(host.getString(spec.title), S.FS_16).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, Lp(0, -2, 1f).apply { marginEnd = dp(S.SP_8) })
            val minus = iconBtn(CommonR.drawable.ic_remove, tx, "-")
            val valueTv = tv("—", S.FS_16).apply { fontFeatureSettings = S.FONT_FEATURE_TNUM; gravity = Gravity.CENTER }
            val plus = iconBtn(CommonR.drawable.ic_add, tx, "+")
            r.addView(minus, Lp(tp, tp))
            r.addView(valueTv, Lp(dp(64), -2))
            r.addView(plus, Lp(tp, tp))
            card.addView(r, mw())

            fun step(v: Int) = host.launchCatchingTask { viewModel.updateBackupLimits { spec.set(this, v.coerceIn(spec.min, spec.max)) } }

            return@mapIndexed { state: State ->
                val v = (state as? State.Fetched)?.backupLimits?.let(spec.get)
                val dec = v != null && v > spec.min
                val inc = v != null && v < spec.max
                valueTv.text =
                    when {
                        v == null -> "—"
                        spec.unitRes != null ->
                            SpannableStringBuilder(v.toString()).apply {
                                val start = length
                                append(" ").append(host.getString(spec.unitRes))
                                setSpan(RelativeSizeSpan(0.72f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                                setSpan(ForegroundColorSpan(tx2), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                            }
                        else -> v.toString()
                    }
                minus.isEnabled = dec
                minus.alpha = if (dec) 1f else S.OP_DIS
                plus.isEnabled = inc
                plus.alpha = if (inc) 1f else S.OP_DIS
                minus.setOnClickListener(if (dec) View.OnClickListener { step(v - 1) } else null)
                plus.setOnClickListener(if (inc) View.OnClickListener { step(v + 1) } else null)
            }
        }

        val sv = ScrollView(c).apply { isVerticalScrollBarEnabled = false }
        sv.addView(card, mw())
        root.addView(sv, mw())

        val dialog = AlertDialog.Builder(c).show { setView(root) }.applyUnifiedStyle(c)
        val job = host.lifecycleScope.launch {
            viewModel.flowOfState.collect { state ->
                statusTv.text = when (state) {
                    is State.Fetching -> host.getString(CommonString.pref__etc__summary__fetching)
                    is State.Error.NoCollection -> host.getString(CommonString.pref__etc__summary__no_collection)
                    is State.Error.Exception -> c.getUserFriendlyErrorText(state.exception)
                    is State.Fetched -> ""
                }
                statusTv.isVisible = state !is State.Fetched
                binders.forEach { it(state) }
            }
        }
        dialog.setOnDismissListener { job.cancel() }
        viewModel.launchFetchingOfBackupLimits()
        return dialog
    }
}
