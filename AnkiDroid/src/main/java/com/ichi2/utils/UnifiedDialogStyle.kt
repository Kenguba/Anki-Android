// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AlertDialog
import androidx.preference.ListPreference
import androidx.preference.ListPreferenceDialogFragmentCompat
import com.google.android.material.button.MaterialButton
import com.ichi2.anki.common.style.ShareStyleTokens as S

/**
 * Shared circular stepper button surface (`rdFull`, `clCard`/`clCard2`, `bd05` `clLn` stroke)
 * used by both [com.ichi2.anki.ui.preferences.screens.BackupLimitsPresenter] and
 * [com.ichi2.preferences.IncrementerNumberRangePreferenceCompat].
 */
fun unifiedStepperSurface(ctx: Context): GradientDrawable {
    val d = ctx.resources.displayMetrics.density
    val fill = S.clCard(ctx).takeIf { it != S.clDialog(ctx) } ?: S.clCard2(ctx)
    return GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(fill)
        setStroke(S.bd05Px(ctx), S.clLn(ctx))
        cornerRadius = S.RD_FULL * d
    }
}

/** Creates a `tp48` unified circular stepper [ImageView] (`−` / `+`) with semantic colors. */
fun createUnifiedStepperIcon(
    ctx: Context,
    @DrawableRes iconRes: Int,
    desc: String,
): ImageView {
    val p12 = (S.SP_12 * ctx.resources.displayMetrics.density + 0.5f).toInt()
    return ImageView(ctx).apply {
        setImageResource(iconRes)
        setColorFilter(S.clTx(ctx))
        contentDescription = desc
        background = unifiedStepperSurface(ctx)
        setPadding(p12, p12, p12, p12)
    }
}

/** Styles an existing [MaterialButton] stepper control to match [createUnifiedStepperIcon]. */
fun styleUnifiedStepperButton(
    btn: MaterialButton,
    ctx: Context,
) {
    val fill = S.clCard(ctx).takeIf { it != S.clDialog(ctx) } ?: S.clCard2(ctx)
    val d = ctx.resources.displayMetrics.density
    btn.elevation = 0f
    btn.stateListAnimator = null
    btn.insetTop = 0
    btn.insetBottom = 0
    btn.backgroundTintList = ColorStateList.valueOf(fill)
    btn.strokeColor = ColorStateList.valueOf(S.clLn(ctx))
    btn.strokeWidth = S.bd05Px(ctx)
    btn.iconTint = ColorStateList.valueOf(S.clTx(ctx))
    btn.cornerRadius = (S.RD_FULL * d + 0.5f).toInt()
}

/**
 * Shared unified single-choice card-row list strictly using `shareStyle` style variables:
 * container `pd16` left/right/bottom (top `0` so title's `sp8` gap is not doubled),
 * option card `rd16` with `pd16` horizontal / `sp12` vertical padding, `tp48` min height,
 * `sp8` row gap, `ic16` radio dot, `sp12` dot-to-label gap, and `fs16` text.
 */
fun buildUnifiedRadioListView(
    ctx: Context,
    entries: List<CharSequence>,
    selectedIndex: Int = -1,
    tabularNums: Boolean = false,
    onSelect: (Int) -> Unit,
): ScrollView {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d + 0.5f).toInt()

    val idleCardBg = S.clCard2(ctx).takeIf { it != S.clDialog(ctx) } ?: S.clCard(ctx)

    fun cardBg(selected: Boolean) =
        GradientDrawable().apply {
            cornerRadius = S.RD_16 * d
            setColor(if (selected) S.clPriSoft(ctx) else idleCardBg)
            setStroke(
                if (selected) (1.5f * d).toInt().coerceAtLeast(2) else S.bd05Px(ctx),
                if (selected) S.clPri(ctx) else S.clLn(ctx),
            )
        }

    fun radioDot(selected: Boolean) =
        if (selected) {
            LayerDrawable(
                arrayOf(
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(Color.TRANSPARENT)
                        setStroke(dp(2).coerceAtLeast(2), S.clPri(ctx))
                    },
                    GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(S.clPri(ctx))
                    },
                ),
            ).apply { setLayerInset(1, dp(S.SP_4), dp(S.SP_4), dp(S.SP_4), dp(S.SP_4)) }
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke((1.5f * d).toInt().coerceAtLeast(2), S.clLn(ctx))
            }
        }

    val listContainer =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(S.PD_16), 0, dp(S.PD_16), dp(S.PD_16))
        }
    val rowViews = mutableListOf<Pair<LinearLayout, View>>()
    entries.forEachIndexed { index, label ->
        val isSel = index == selectedIndex
        val dot = View(ctx).apply { background = radioDot(isSel) }
        val row =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(S.TP_48)
                setPadding(dp(S.PD_16), dp(S.SP_12), dp(S.PD_16), dp(S.SP_12))
                background = cardBg(isSel)
                addView(dot, LinearLayout.LayoutParams(dp(S.IC_16), dp(S.IC_16)))
                addView(
                    TextView(ctx).apply {
                        text = label
                        textSize = S.FS_16
                        setTextColor(S.clTx(ctx))
                        if (tabularNums) fontFeatureSettings = S.FONT_FEATURE_TNUM
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(S.SP_12) },
                )
                setOnClickListener {
                    rowViews.forEachIndexed { i, (rv, dv) ->
                        rv.background = cardBg(i == index)
                        dv.background = radioDot(i == index)
                    }
                    onSelect(index)
                }
            }
        rowViews += row to dot
        listContainer.addView(
            row,
            LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                if (index > 0) topMargin = dp(S.SP_8)
            },
        )
    }
    return ScrollView(ctx).apply {
        isVerticalScrollBarEnabled = false
        addView(listContainer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
}

/**
 * Unified-style single-choice dialog for all [ListPreference] items across Settings.
 * Omits the redundant bottom-right Cancel button (tapping scrim or Back dismisses cleanly).
 */
class UnifiedListPreferenceDialogFragmentCompat : ListPreferenceDialogFragmentCompat() {
    private var selectedIndex: Int = -1

    override fun onCreateDialog(savedInstanceState: Bundle?): Dialog {
        val pref = preference as ListPreference
        val entries = pref.entries?.toList().orEmpty()
        val entryValues = pref.entryValues
        selectedIndex = pref.findIndexOfValue(pref.value)
        val ctx = requireContext()
        val listView =
            buildUnifiedRadioListView(ctx, entries, selectedIndex) { index ->
                selectedIndex = index
                if (entryValues != null && index in entryValues.indices) {
                    val value = entryValues[index].toString()
                    if (pref.callChangeListener(value)) {
                        pref.value = value
                    }
                }
                dismiss()
            }
        return AlertDialog
            .Builder(ctx)
            .setTitle(pref.dialogTitle ?: pref.title)
            .setView(listView)
            .createUnified(ctx)
    }

    override fun onDialogClosed(positiveResult: Boolean) = Unit
}
