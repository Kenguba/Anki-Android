// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.common.style

import android.animation.TimeInterpolator
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.animation.PathInterpolator
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.ichi2.anki.common.android.R
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

/** Single source of truth for `shareStyle` numeric tokens and theme-resolved colors. */
object ShareStyleTokens {
    const val PD_16 = 16
    const val PD_48 = 48
    const val SP_4 = 4
    const val SP_6 = 6
    const val SP_8 = 8
    const val SP_12 = 12
    const val SP_16 = 16
    const val SP_24 = 24
    const val SP_32 = 32
    const val SP_GRP = SP_24
    const val SP_BAR = SP_8

    const val RD_6 = 6
    const val RD_10 = 10
    const val RD_16 = 16
    const val RD_18 = 18
    const val RD_24 = 24
    const val RD_28 = 28
    const val RD_30 = 30
    const val RD_FULL = 999
    const val RD_BTN = RD_16
    const val RD_CHIP = RD_FULL
    const val RD_SHEET = RD_30
    const val RD_DLG = RD_28

    const val HT_44 = 44
    const val HT_48 = 48
    const val HT_32 = 32
    const val HT_ROW = 48
    const val HT_BTN = 48
    const val HT_INPUT = 48
    const val IC_16 = 16
    const val IC_24 = 24
    const val IC_32 = 32
    const val TP_48 = 48

    const val FS_17 = 17f
    const val FS_TITLE = FS_17
    const val FS_16 = 16f
    const val FS_BODY = FS_16
    const val FS_CAP = 12f
    const val FS_HEAD = 24f
    const val FW_400 = 400
    const val FW_500 = 500
    const val FW_600 = 600
    const val FW_700 = 700
    const val LH_15 = 1.5f
    const val LH_TIGHT = 1.25f
    const val FONT_FEATURE_TNUM = "tnum"

    const val OP_56 = 0.56f
    const val OP_DIS = 0.38f
    const val OP_GHOST = 0.10f

    const val BD_05 = 0.5f
    const val BD_1 = 1f
    const val BD_2 = 2f
    const val BD_FOCUS = 2f

    const val DU_150 = 150L
    const val DU_300 = 300L
    const val DU_450 = 450L
    const val DU_FAST = DU_150
    const val DU_NORM = DU_300
    const val DU_SLOW = DU_450

    fun ezMain(): TimeInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    fun ezSpring(): TimeInterpolator = PathInterpolator(0.34f, 1.56f, 0.64f, 1f)

    fun semiboldTypeface(): Typeface =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(Typeface.DEFAULT, FW_600, false)
        } else {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }

    fun bd05Px(context: Context): Int = (BD_05 * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    @ColorInt fun clBg(context: Context): Int = resolve(context, android.R.attr.colorBackground, Color.WHITE)

    @ColorInt fun clCard(context: Context): Int = resolve(context, MaterialR.attr.colorSurface, Color.WHITE)

    @ColorInt fun clCard2(context: Context): Int = resolve(context, MaterialR.attr.colorSurfaceContainer, Color.WHITE)

    @ColorInt fun clCard3(context: Context): Int = resolve(context, MaterialR.attr.colorSurfaceContainerHigh, Color.WHITE)

    @ColorInt fun clPri(context: Context): Int = resolve(context, AppCompatR.attr.colorPrimary, 0xFF0B6B53.toInt())

    @ColorInt fun clOnPri(context: Context): Int = resolve(context, MaterialR.attr.colorOnPrimary, Color.WHITE)

    @ColorInt fun clPriSoft(context: Context): Int = resolve(context, MaterialR.attr.colorPrimaryContainer, 0xFFE2F0EC.toInt())

    @ColorInt fun clOnPriContainer(context: Context): Int =
        resolve(context, MaterialR.attr.colorOnPrimaryContainer, clPri(context))

    @ColorInt fun clTx(context: Context): Int = resolve(context, MaterialR.attr.colorOnSurface, 0xFF0F172A.toInt())

    @ColorInt fun clTx2(context: Context): Int = resolve(context, MaterialR.attr.colorOnSurfaceVariant, 0xFF475569.toInt())

    @ColorInt fun clTx3(context: Context): Int = resolve(context, R.attr.shareStyleTextTertiary, clTx2(context))

    @ColorInt fun clLn(context: Context): Int = resolve(context, MaterialR.attr.colorOutlineVariant, 0xFFE2DED6.toInt())

    fun widgetStrokeWidthPx(context: Context): Int =
        TypedValue().let { v ->
            if (context.theme.resolveAttribute(R.attr.widgetStrokeWidth, v, true)) {
                TypedValue.complexToDimensionPixelSize(v.data, context.resources.displayMetrics)
            } else {
                0
            }
        }

    @ColorInt fun widgetStrokeColor(context: Context): Int = resolve(context, R.attr.widgetStrokeColor, Color.TRANSPARENT)

    @ColorInt
    private fun resolve(
        context: Context,
        @AttrRes attr: Int,
        @ColorInt fallback: Int,
    ): Int {
        val v = TypedValue()
        if (!context.theme.resolveAttribute(attr, v, true)) return fallback
        return if (v.resourceId != 0) ContextCompat.getColor(context, v.resourceId) else v.data
    }
}
