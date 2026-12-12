// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.utils.ext

import android.graphics.drawable.GradientDrawable
import android.view.View
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.MaterialShapeDrawable
import com.ichi2.anki.common.style.ShareStyleTokens

val BottomSheetDialogFragment.behavior
    get() =
        BottomSheetBehavior
            .from(
                requireDialog()
                    .findViewById(com.google.android.material.R.id.design_bottom_sheet)!!,
            )

fun BottomSheetDialogFragment.applyDynamicTopCornerRadius() {
    val sheet = dialog?.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet) ?: return
    val apply = {
        val r = ShareStyleTokens.dialogCornerPx(sheet.context, dialog?.window?.decorView?.rootWindowInsets ?: activity?.window?.decorView?.rootWindowInsets)
        when (val bg = sheet.background) {
            is MaterialShapeDrawable -> bg.shapeAppearanceModel = bg.shapeAppearanceModel.toBuilder().setAllCornerSizes(0f).setTopLeftCornerSize(r).setTopRightCornerSize(r).build()
            is GradientDrawable -> (bg.mutate() as GradientDrawable).cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
        }
    }
    apply()
    sheet.post(apply)
}
