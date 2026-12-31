// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.DialogInterface
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.withStyledAttributes
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import com.google.android.material.button.MaterialButton
import com.google.android.material.shape.MaterialShapeDrawable
import com.ichi2.anki.common.android.R
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.common.utils.ext.findActivity
import com.ichi2.anki.common.style.ShareStyleTokens as S

fun Dialog.applyDynamicCornerRadius() {
    val decor = window?.decorView ?: return
    val r = ShareStyleTokens.dialogCornerPx(context, decor.rootWindowInsets ?: context.findActivity<Activity>()?.window?.decorView?.rootWindowInsets)
    when (val bg = (decor.background as? InsetDrawable)?.drawable ?: decor.background) {
        is MaterialShapeDrawable -> bg.shapeAppearanceModel = bg.shapeAppearanceModel.toBuilder().setAllCornerSizes(r).build()
        is GradientDrawable -> (bg.mutate() as GradientDrawable).cornerRadius = r
    }
}

/**
 * Installs the unified `shareStyle` dialog window surface (`rdDlg` = 28dp) wrapped in a fixed
 * `pd16` (16dp) [InsetDrawable]. Applied before [Dialog.show] so the window never changes insets
 * mid-animation (eliminating open/close position jump and ghosting).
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
    S.applyWindowMask(window)
    return this
}

/**
 * Applies the site-wide unified `shareStyle` dialog surface, corner radius (`rdDlg` = 28dp),
 * 4-side visible-edge symmetry (`pd16` = 16dp; right-aligned button bar tagged `x-button-bar`),
 * typography (`fs17` / `fs16`), Material3-safe pill buttons, and `95% -> 100%` spring entrance.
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

    val states = arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf())
    val disabledBg = S.clCard2(ctx)
    val disabledTx = ColorUtils.setAlphaComponent(S.clTx(ctx), (255 * S.OP_DIS).toInt())

    val pillRadius = dp(S.HT_44 / 2)

    fun styleBtn(btn: Button?, primary: Boolean): Boolean {
        btn ?: return false
        btn.isAllCaps = false
        btn.textSize = S.FS_16
        btn.typeface = S.semiboldTypeface()
        btn.gravity = android.view.Gravity.CENTER
        btn.minHeight = dp(S.HT_44)
        btn.minimumHeight = dp(S.HT_44)
        btn.setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(S.SP_8))
        if (btn is MaterialButton) {
            btn.insetTop = 0
            btn.insetBottom = 0
            btn.cornerRadius = pillRadius
        }
        if (primary) {
            btn.setTextColor(ColorStateList(states, intArrayOf(disabledTx, Color.WHITE)))
            if (btn is MaterialButton) {
                btn.backgroundTintList = ColorStateList(states, intArrayOf(disabledBg, S.clPri(ctx)))
                btn.strokeWidth = 0
            } else {
                btn.background =
                    GradientDrawable().apply {
                        cornerRadius = pillRadius.toFloat()
                        setColor(if (btn.isEnabled) S.clPri(ctx) else disabledBg)
                    }
            }
            (btn.layoutParams as? android.view.ViewGroup.MarginLayoutParams)?.marginStart = dp(S.SP_8)
        } else {
            btn.setTextColor(ColorStateList(states, intArrayOf(disabledTx, S.clTx(ctx))))
            if (btn is MaterialButton) {
                btn.backgroundTintList = ColorStateList.valueOf(S.clCard(ctx))
                btn.strokeColor = ColorStateList.valueOf(S.clLn(ctx))
                btn.strokeWidth = S.bd05Px(ctx)
            } else {
                btn.background =
                    GradientDrawable().apply {
                        cornerRadius = pillRadius.toFloat()
                        setColor(S.clCard(ctx))
                        setStroke(S.bd05Px(ctx), S.clLn(ctx))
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

    findViewById<TextView>(android.R.id.message)?.apply {
        textSize = S.FS_16
        setTextColor(S.clTx2(ctx))
        setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(if (anyBtnVisible) S.SP_8 else S.PD_16))
    }

    findViewById<View>(androidx.appcompat.R.id.buttonPanel)?.apply {
        tag = "x-button-bar"
        if (anyBtnVisible) {
            minimumHeight = dp(S.HT_44 + S.SP_8 + S.PD_16)
            setPadding(dp(S.PD_16), dp(S.SP_8), dp(S.PD_16), dp(S.PD_16))
            (this as? android.view.ViewGroup)?.apply {
                clipToPadding = false
                clipChildren = false
                getChildAt(0)?.setPadding(0, 0, 0, 0)
            }
        } else {
            visibility = View.GONE
        }
    }

    val decor = window?.decorView
    if (decor != null && decor.tag != "x-dlg-entered" && S.widgetStrokeWidthPx(ctx) == 0 && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())) {
        decor.tag = "x-dlg-entered"
        decor.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.doOnPreDraw {
                        it.pivotX = it.width / 2f
                        it.pivotY = it.height / 2f
                        it.scaleX = S.SC_DLG_IN
                        it.scaleY = S.SC_DLG_IN
                        it.alpha = 0f
                        it.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(S.DU_150).setInterpolator(S.ezSpring()).start()
                    }
                }

                override fun onViewDetachedFromWindow(v: View) {
                    v.animate().cancel()
                    v.scaleX = 1f
                    v.scaleY = 1f
                    v.alpha = 1f
                }
            },
        )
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
 * Unifies [AlertDialog] instances via [applyUnifiedStyle], and outlines other Material dialogs
 * with the theme's E-ink widget outline (`widgetStrokeWidth`, `widgetStrokeColor`).
 */
fun Dialog.outlineWindow() {
    if (this is AlertDialog) {
        create()
        applyUnifiedStyle(context)
        return
    }
    applyDynamicCornerRadius()
    S.applyWindowMask(window)
    var strokeWidth = 0f
    var strokeColor = Color.TRANSPARENT
    context.withStyledAttributes(attrs = intArrayOf(R.attr.widgetStrokeWidth, R.attr.widgetStrokeColor)) {
        strokeWidth = getDimension(0, 0f)
        strokeColor = getColor(1, Color.TRANSPARENT)
    }
    if (strokeWidth <= 0f) return

    val decorView = window?.decorView ?: return
    val insets = Rect()
    val shape =
        when (val background = decorView.background) {
            is MaterialShapeDrawable -> background
            is InsetDrawable -> background.drawable.also { background.getPadding(insets) } as? MaterialShapeDrawable
            else -> null
        } ?: return
    val outline =
        MaterialShapeDrawable(shape.shapeAppearanceModel).apply {
            fillColor = ColorStateList.valueOf(Color.TRANSPARENT)
            setStroke(strokeWidth, strokeColor)
        }
    decorView.foreground = InsetDrawable(outline, insets.left, insets.top, insets.right, insets.bottom)
}
