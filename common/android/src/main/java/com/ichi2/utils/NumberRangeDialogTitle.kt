// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.content.Context
import androidx.appcompat.app.AlertDialog
import com.google.android.material.textview.MaterialTextView
import com.ichi2.anki.common.style.ShareStyleTokens as S

/** Unified `shareStyle` title for number range preference dialogs. */
fun AlertDialog.Builder.numberRangeTitle(
    title: CharSequence?,
    hostContext: Context,
): AlertDialog.Builder {
    if (title.isNullOrEmpty()) return this
    val d = hostContext.resources.displayMetrics.density
    fun dp(v: Int) = (v * d + 0.5f).toInt()
    val tv =
        MaterialTextView(hostContext).apply {
            text = title
            textSize = S.FS_17
            setTextColor(S.clTx(hostContext))
            typeface = S.semiboldTypeface()
            setPaddingRelative(dp(S.PD_16), dp(S.PD_16), dp(S.PD_16), dp(S.SP_8))
        }
    return setCustomTitle(tv)
}
