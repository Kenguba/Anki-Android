// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.common.style

import android.animation.TimeInterpolator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import android.view.RoundedCorner
import android.view.WindowInsets
import android.view.animation.PathInterpolator
import androidx.annotation.AttrRes
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import com.ichi2.anki.common.android.R
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

/** Single source of truth for `shareStyle` numeric style variables and theme-resolved colors. */
object ShareStyleTokens {
    const val PD_16 = 16
    const val PD_48 = 48
    const val SP_2 = 2
    const val SP_4 = 4
    const val SP_6 = 6
    const val SP_8 = 8
    const val SP_12 = 12
    const val SP_TITLE_16 = 16
    const val SP_TITLE_20 = 20
    const val SP_BAR = SP_8

    const val RD_6 = 6
    const val RD_16 = 16
    const val RD_24 = 24
    const val RD_28 = 28
    const val RD_36 = 36
    const val RD_DLG = RD_28
    const val DLG_FULL_PCT = 80
    const val RD_FULL = 999

    const val HT_32 = 32
    const val HT_44 = 44
    const val HT_56 = 56
    const val W_64 = 64
    const val IC_16 = 16
    const val IC_24 = 24
    const val TP_48 = 48

    const val FS_16 = 16f
    const val FS_17 = 17f
    const val FS_CAP = 12f
    const val FONT_FEATURE_TNUM = "tnum"

    const val OP_56 = 0.56f
    const val OP_DIS = 0.38f
    const val SC_DLG_IN = 0.95f
    const val DU_150 = 150L
    const val DU_300 = 300L

    fun semiboldTypeface() = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 600, false) else Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun ezMain(): TimeInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    fun ezSpring(): TimeInterpolator = PathInterpolator(0.34f, 1.56f, 0.64f, 1f)

    fun bd05Px(context: Context): Int = (0.5f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)

    fun dialogCornerPx(rawPx: Int?, density: Float): Float =
        if (rawPx != null && rawPx > 0) rawPx.toFloat().coerceAtMost(RD_36 * density) else RD_DLG * density

    fun dialogCornerPx(context: Context, insets: WindowInsets? = null): Float =
        dialogCornerPx(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                maxOf(
                    insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0,
                    insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0,
                )
            } else null,
            context.resources.displayMetrics.density,
        )

    @ColorInt fun clBg(context: Context) = context.color(android.R.attr.colorBackground, Color.WHITE)

    @ColorInt fun clCard(context: Context) = context.color(MaterialR.attr.colorSurface, Color.WHITE)

    @ColorInt fun clCard2(context: Context) = context.color(MaterialR.attr.colorSurfaceContainer, Color.WHITE)

    @ColorInt fun clCard3(context: Context) = context.color(MaterialR.attr.colorSurfaceContainerHigh, Color.WHITE)

    @ColorInt fun clDialog(context: Context) = context.color(R.attr.dialogBackground, clCard(context))

    @ColorInt fun clColBg(context: Context) = if (context.isNight()) 0xFF2E3332.toInt() else 0xFFE8ECEA.toInt()

    @ColorInt fun clCardWhite(context: Context) = if (context.isNight()) clCard(context) else Color.WHITE

    @ColorInt fun clColTx(context: Context) = if (context.isNight()) 0xFFD6DDDA.toInt() else 0xFF33413B.toInt()

    @ColorInt fun clPri(context: Context) = context.color(AppCompatR.attr.colorPrimary, 0xFF0B6B53.toInt())

    @ColorInt fun clPriSoft(context: Context) = context.color(MaterialR.attr.colorPrimaryContainer, 0xFFE2F0EC.toInt())

    @ColorInt fun clOnPriContainer(context: Context) = context.color(MaterialR.attr.colorOnPrimaryContainer, clPri(context))

    @ColorInt fun clTx(context: Context) = context.color(MaterialR.attr.colorOnSurface, 0xFF0F172A.toInt())

    @ColorInt fun clTx2(context: Context) = context.color(MaterialR.attr.colorOnSurfaceVariant, 0xFF475569.toInt())

    @ColorInt fun clLn(context: Context) = context.color(MaterialR.attr.colorOutlineVariant, 0xFFE2DED6.toInt())

    @ColorInt fun clErr(context: Context) = context.color(AppCompatR.attr.colorError, 0xFFDC2626.toInt())

    fun widgetStrokeWidthPx(context: Context): Int =
        context.attr(R.attr.widgetStrokeWidth)?.let { TypedValue.complexToDimensionPixelSize(it.data, context.resources.displayMetrics) } ?: 0

    @ColorInt fun widgetStrokeColor(context: Context) = context.color(R.attr.widgetStrokeColor, Color.TRANSPARENT)

    private fun Context.isNight() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    private fun Context.attr(@AttrRes attr: Int): TypedValue? = TypedValue().takeIf { theme.resolveAttribute(attr, it, true) }

    @ColorInt
    private fun Context.color(
        @AttrRes attr: Int,
        @ColorInt fallback: Int,
    ): Int = attr(attr)?.let { if (it.resourceId != 0) ContextCompat.getColor(this, it.resourceId) else it.data } ?: fallback
}
