// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.preference.ListPreference
import androidx.preference.ListPreferenceDialogFragmentCompat
import com.google.android.material.button.MaterialButton
import com.ichi2.anki.common.style.ShareStyleTokens as S

/**
 * Installs the unified `shareStyle` dialog window surface (`rdDlg` = 28dp) wrapped in a fixed
 * `pd16` (16dp) [InsetDrawable]. Must be applied before [Dialog.show] so the window never
 * changes insets mid-animation (eliminating open/close position jump and ghosting).
 */
fun AlertDialog.applyUnifiedWindow(ctx: Context = context): AlertDialog {
    val d = ctx.resources.displayMetrics.density
    val inset = (S.PD_16 * d + 0.5f).toInt()
    val sw = S.widgetStrokeWidthPx(ctx)
    val bg =
        GradientDrawable().apply {
            cornerRadius = S.RD_DLG * d
            setColor(S.clDialog(ctx))
            if (sw > 0) setStroke(sw, S.widgetStrokeColor(ctx))
        }
    window?.setBackgroundDrawable(InsetDrawable(bg, inset, inset, inset, inset))
    return this
}

/**
 * Applies the site-wide unified `shareStyle` dialog surface, corner radius (`rdDlg` = 28dp),
 * tokenized paddings (`pd16` / `sp8` / `sp12`), typography (`fs17` / `fs16`), and Material3-safe
 * button styling. Safe to invoke after [Dialog.create] (before [Dialog.show]) for zero-relayout
 * first-frame presentation.
 */
fun AlertDialog.applyUnifiedStyle(ctx: Context = context): AlertDialog {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d + 0.5f).toInt()

    applyUnifiedWindow(ctx)

    findViewById<View>(androidx.appcompat.R.id.title_template)?.setPadding(
        dp(S.PD_16),
        dp(S.PD_16),
        dp(S.PD_16),
        dp(S.SP_8),
    )
    findViewById<View>(androidx.appcompat.R.id.titleDividerNoCustom)?.visibility = View.GONE
    findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.apply {
        textSize = S.FS_17
        setTextColor(S.clTx(ctx))
        typeface = S.semiboldTypeface()
    }
    findViewById<TextView>(android.R.id.message)?.apply {
        textSize = S.FS_16
        setTextColor(S.clTx2(ctx))
        setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(S.PD_16))
    }

    val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
    val disabledBg = S.clCard2(ctx)
    val disabledTx = ColorUtils.setAlphaComponent(S.clTx(ctx), (255 * S.OP_DIS).toInt())

    fun styleBtn(btn: Button?, primary: Boolean): Boolean {
        btn ?: return false
        btn.isAllCaps = false
        btn.typeface = S.semiboldTypeface()
        btn.setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(S.SP_8))
        if (primary) {
            btn.setTextColor(ColorStateList(states, intArrayOf(disabledTx, Color.WHITE)))
            if (btn is MaterialButton) {
                btn.backgroundTintList = ColorStateList(states, intArrayOf(disabledBg, S.clPri(ctx)))
                btn.cornerRadius = dp(S.RD_FULL)
                btn.strokeWidth = 0
            } else {
                btn.background =
                    GradientDrawable().apply {
                        cornerRadius = S.RD_FULL * d
                        setColor(if (btn.isEnabled) S.clPri(ctx) else disabledBg)
                    }
            }
        } else {
            btn.setTextColor(ColorStateList(states, intArrayOf(disabledTx, S.clTx(ctx))))
            if (btn is MaterialButton) {
                btn.backgroundTintList = ColorStateList.valueOf(S.clCard(ctx))
                btn.strokeColor = ColorStateList.valueOf(S.clLn(ctx))
                btn.strokeWidth = dp(1).coerceAtLeast(1)
                btn.cornerRadius = dp(S.RD_FULL)
            } else {
                btn.background =
                    GradientDrawable().apply {
                        cornerRadius = S.RD_FULL * d
                        setColor(S.clCard(ctx))
                        setStroke(dp(1).coerceAtLeast(1), S.clLn(ctx))
                    }
            }
        }
        return btn.visibility == View.VISIBLE
    }

    val anyBtnVisible =
        listOf(
            styleBtn(getButton(DialogInterface.BUTTON_POSITIVE), primary = true),
            styleBtn(getButton(DialogInterface.BUTTON_NEGATIVE), primary = false),
            styleBtn(getButton(DialogInterface.BUTTON_NEUTRAL), primary = false),
        ).any { it }

    findViewById<View>(androidx.appcompat.R.id.buttonPanel)?.apply {
        if (anyBtnVisible) {
            setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(S.PD_16))
        } else {
            visibility = View.GONE
        }
    }
    return this
}

/**
 * Creates an [AlertDialog], inflates its view hierarchy synchronously via [Dialog.create],
 * and applies [applyUnifiedStyle] before [Dialog.show] so Frame 1 renders at its final geometry.
 */
fun AlertDialog.Builder.createUnified(ctx: Context = context): AlertDialog =
    create().apply {
        create()
        applyUnifiedStyle(ctx)
    }

/** Builds, pre-styles via [createUnified], and displays a unified [AlertDialog] in one step. */
inline fun AlertDialog.Builder.showUnified(
    ctx: Context = context,
    block: AlertDialog.Builder.() -> Unit,
): AlertDialog {
    block()
    return createUnified(ctx).apply { show() }
}

/**
 * Shared unified single-choice card-row list strictly using `shareStyle` tokens:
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
