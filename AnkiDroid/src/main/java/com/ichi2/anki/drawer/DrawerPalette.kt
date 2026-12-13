// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import com.google.android.material.color.MaterialColors
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

/**
 * Palette for the ported jpdict drawer-style UI.
 *
 * Light values are jpdict's AppTheme constants verbatim. Dark values are a
 * necessary adaptation: jpdict's navy/gold dark palette is NOT ported; instead
 * each constant resolves to the equivalent role in AnkiDroid's current
 * Material theme. jpdict resolved colors through a global observer registry
 * (its theme can flip on a time schedule); AnkiDroid recreates activities on
 * theme change, so colors are resolved from the view's context at build/draw
 * time and no registry is kept.
 */
object DrawerPalette {
    val PAGE = 0xfff2f2f2.toInt()
    val INK = 0xff171819.toInt()
    val MUTED = 0xff73777a.toInt()
    val FAINT = 0xffa4a7ad.toInt()
    val BLUE = 0xff006bff.toInt()
    val PALE = 0xffe8f2ff.toInt()
    val LINE = 0xffe1e5eb.toInt()
    val STAGE = 0xfff0f5fc.toInt()
    val RIM = 0xffd9e4f3.toInt()
    val ACCENT = 0xff006bfe.toInt()
    val ACCENT_PALE = 0xfff3f7ff.toInt()
    val PAPER = 0xfffcfcfc.toInt()
    val ACCENT_INK = 0xfffefeff.toInt()

    fun isDark(context: Context): Boolean =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES

    /** jpdict's AppTheme.color: identity in light mode, palette-mapped in dark. */
    fun color(
        context: Context,
        light: Int,
    ): Int {
        if (!isDark(context)) return light
        return when (light) {
            INK -> MaterialColors.getColor(context, MaterialR.attr.colorOnSurface, light)
            MUTED, FAINT -> MaterialColors.getColor(context, MaterialR.attr.colorOnSurfaceVariant, light)
            BLUE, ACCENT -> MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, light)
            PALE -> MaterialColors.getColor(context, MaterialR.attr.colorPrimaryContainer, light)
            LINE -> MaterialColors.getColor(context, MaterialR.attr.colorOutlineVariant, light)
            STAGE -> MaterialColors.getColor(context, MaterialR.attr.colorSurfaceContainer, light)
            RIM -> MaterialColors.getColor(context, MaterialR.attr.colorSurfaceDim, light)
            ACCENT_PALE -> MaterialColors.getColor(context, MaterialR.attr.colorSurfaceContainerHigh, light)
            PAGE -> MaterialColors.getColor(context, android.R.attr.colorBackground, light)
            PAPER -> MaterialColors.getColor(context, MaterialR.attr.colorSurface, light)
            ACCENT_INK -> MaterialColors.getColor(context, MaterialR.attr.colorOnPrimary, light)
            else -> light
        }
    }

    /** jpdict's AppTheme.ink: white stays white; other colors follow [color]. */
    fun ink(
        context: Context,
        light: Int,
    ): Int = if (light == Color.WHITE) light else color(context, light)

    /** jpdict's shape(): a rounded-rect drawable with resolved fill/stroke colors. */
    fun shape(
        context: Context,
        fillLight: Int,
        radiusDp: Float,
        strokeLight: Int,
    ): GradientDrawable =
        GradientDrawable().apply {
            setColor(color(context, fillLight))
            cornerRadius = radiusDp * context.resources.displayMetrics.density
            if (strokeLight != 0) {
                setStroke(
                    (context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1),
                    color(context, strokeLight),
                )
            }
        }
}
