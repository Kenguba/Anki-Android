// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.topbar

import android.content.Context
import androidx.annotation.ColorInt
import com.ichi2.anki.common.style.ShareStyleTokens

/**
 * Top app bar & grouped settings card facade over [ShareStyleTokens].
 * Resolves colors from the active Android XML theme (all 6 themes, including E-Ink).
 */
object MyTopAppBarTokens {
    enum class NavMode {
        CLOSE,
        BACK,
        NONE,
    }

    const val CONTENT_HEIGHT_DP = ShareStyleTokens.HT_56
    const val TITLE_TEXT_SIZE_SP = ShareStyleTokens.FS_20
    const val SUBTITLE_TEXT_SIZE_SP = ShareStyleTokens.FS_CAP

    @ColorInt fun pageBg(context: Context): Int = ShareStyleTokens.clBg(context)

    @ColorInt fun cardSurface(context: Context): Int = ShareStyleTokens.clCard(context)

    @ColorInt fun inkPrimary(context: Context): Int = ShareStyleTokens.clTx(context)

    @ColorInt fun inkSecondary(context: Context): Int = ShareStyleTokens.clTx2(context)

    @ColorInt fun accentContainer(context: Context): Int = ShareStyleTokens.clPriSoft(context)

    @ColorInt fun onAccentContainer(context: Context): Int = ShareStyleTokens.clOnPriContainer(context)

    @ColorInt fun divider(context: Context): Int = ShareStyleTokens.clLn(context)
}
