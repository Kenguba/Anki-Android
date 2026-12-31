// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.utils.ext

import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.View
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.MaterialShapeDrawable
import com.ichi2.anki.common.style.ShareStyleTokens as S

val BottomSheetDialogFragment.behavior
    get() =
        BottomSheetBehavior
            .from(
                requireDialog()
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet)!!,
            )

fun BottomSheetDialogFragment.applyDynamicTopCornerRadius() {
    S.applyWindowMask(dialog?.window)
    val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
    val apply = {
        val ctx = sheet.context
        val r = S.dialogCornerPx(ctx, dialog?.window?.decorView?.rootWindowInsets ?: activity?.window?.decorView?.rootWindowInsets)
        val surface = S.clDialog(ctx)
        val sw = S.widgetStrokeWidthPx(ctx)
        when (val bg = sheet.background) {
            is MaterialShapeDrawable -> {
                bg.shapeAppearanceModel = bg.shapeAppearanceModel.toBuilder().setAllCornerSizes(0f).setTopLeftCornerSize(r).setTopRightCornerSize(r).build()
                bg.fillColor = ColorStateList.valueOf(surface)
                if (sw > 0) bg.setStroke(sw.toFloat(), S.widgetStrokeColor(ctx))
            }
            is GradientDrawable -> {
                (bg.mutate() as GradientDrawable).apply {
                    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    setColor(surface)
                    if (sw > 0) setStroke(sw, S.widgetStrokeColor(ctx))
                }
            }
        }
    }
    apply()
    sheet.post(apply)
}
