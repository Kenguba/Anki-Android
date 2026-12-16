// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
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
import com.ichi2.anki.CommonString
import com.ichi2.anki.common.style.ShareStyleTokens as S

/**
 * Applies the site-wide unified dialog surface, corner radius, typography, and Material3-safe
 * button styling (ensuring positive/negative buttons never fall back to white-on-light).
 */
fun AlertDialog.applyUnifiedStyle(ctx: Context = context): AlertDialog {
    val d = ctx.resources.displayMetrics.density
    fun dp(v: Int) = (v * d + 0.5f).toInt()

    val sw = S.widgetStrokeWidthPx(ctx)
    window?.setBackgroundDrawable(
        GradientDrawable().apply {
            cornerRadius = S.RD_24 * d
            setColor(S.clDialog(ctx))
            if (sw > 0) setStroke(sw, S.widgetStrokeColor(ctx))
        },
    )

    findViewById<TextView>(androidx.appcompat.R.id.alertTitle)?.apply {
        setTextColor(S.clTx(ctx))
        typeface = S.semiboldTypeface()
    }
    findViewById<TextView>(android.R.id.message)?.setTextColor(S.clTx2(ctx))

    val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
    val disabledBg = S.clCard2(ctx)
    val disabledTx = ColorUtils.setAlphaComponent(S.clTx(ctx), (255 * S.OP_DIS).toInt())

    fun styleBtn(btn: Button?, primary: Boolean) {
        btn ?: return
        btn.isAllCaps = false
        btn.typeface = S.semiboldTypeface()
        btn.setPadding(dp(18), dp(10), dp(18), dp(10))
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
    }

    styleBtn(getButton(DialogInterface.BUTTON_POSITIVE), primary = true)
    styleBtn(getButton(DialogInterface.BUTTON_NEGATIVE), primary = false)
    styleBtn(getButton(DialogInterface.BUTTON_NEUTRAL), primary = false)
    return this
}

/**
 * Shared unified single-choice card-row list (themed primary radio dot, soft selection surface,
 * clean scroll container) reused by backup restore and single-choice preference dialogs.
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
            ).apply { setLayerInset(1, dp(4), dp(4), dp(4), dp(4)) }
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
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }
    val rowViews = mutableListOf<Pair<LinearLayout, View>>()
    entries.forEachIndexed { index, label ->
        val isSel = index == selectedIndex
        val dot = View(ctx).apply { background = radioDot(isSel) }
        val row =
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(48)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                background = cardBg(isSel)
                addView(dot, LinearLayout.LayoutParams(dp(18), dp(18)))
                addView(
                    TextView(ctx).apply {
                        text = label
                        textSize = 15f
                        setTextColor(S.clTx(ctx))
                        if (tabularNums) fontFeatureSettings = S.FONT_FEATURE_TNUM
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    },
                    LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginStart = dp(12) },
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
                if (index > 0) topMargin = dp(8)
            },
        )
    }
    return ScrollView(ctx).apply {
        isVerticalScrollBarEnabled = true
        isScrollbarFadingEnabled = false
        scrollBarSize = 1
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            verticalScrollbarThumbDrawable =
                GradientDrawable().apply {
                    setColor(S.clLn(ctx))
                    setSize(1, dp(24))
                }
            verticalScrollbarTrackDrawable = ColorDrawable(Color.TRANSPARENT)
        }
        addView(listContainer, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
    }
}

/**
 * Unified-style single-choice dialog for all [ListPreference] items across Settings.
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
            .setNegativeButton(pref.negativeButtonText ?: getString(CommonString.dialog_cancel), null)
            .create()
            .apply {
                setOnShowListener { applyUnifiedStyle(ctx) }
            }
    }

    override fun onDialogClosed(positiveResult: Boolean) = Unit
}
