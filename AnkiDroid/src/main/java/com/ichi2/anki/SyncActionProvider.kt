// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewOutlineProvider
import androidx.appcompat.widget.AppCompatImageButton
import androidx.core.graphics.ColorUtils
import com.ichi2.anki.common.style.ShareStyleTokens as S
import com.ichi2.anki.compat.setTooltipTextCompat
import com.ichi2.ui.RtlCompliantActionProvider.Companion.unwrapContext

class SyncActionProvider(
    context: Context,
) : ActionProviderCompat(context) {
    val activity: Activity = unwrapContext(context)

    private var progressIndicator: SyncWaterFillView? = null
    private var syncButton: AppCompatImageButton? = null

    val isProgressShown: Boolean
        get() = progressIndicator?.isSyncing == true

    var icon: Drawable?
        get() = syncButton?.drawable
        set(value) {
            syncButton?.setImageDrawable(value)
        }

    override fun onCreateActionView(forItem: MenuItem): View {
        val inflater = LayoutInflater.from(context)
        val view = inflater.inflate(R.layout.view_sync_progress_layout, null)
        val sz = (S.HT_44 * context.resources.displayMetrics.density + 0.5f).toInt()
        view.setTag(R.id.action_sync, this)
        applyCircularSurfaceShadow(view, context)

        progressIndicator =
            view.findViewById<SyncWaterFillView>(R.id.progress_indicator).apply {
                layoutParams.width = sz
                layoutParams.height = sz
            }
        syncButton =
            view.findViewById<AppCompatImageButton>(R.id.button).apply {
                layoutParams.width = sz
                layoutParams.height = sz
                background = null
                setColorFilter(S.clTx(context))
                setOnClickListener {
                    if (!forItem.isEnabled) {
                        return@setOnClickListener
                    }
                    activity.onOptionsItemSelected(forItem)
                }
            }

        return view
    }

    fun setTooltipText(value: CharSequence) {
        syncButton?.setTooltipTextCompat(value)
    }

    companion object {
        const val SUBTLE_SHADOW_ELEVATION_DP = 2f

        fun applyCircularSurfaceShadow(view: View, ctx: Context) {
            val d = ctx.resources.displayMetrics.density
            val sw = S.widgetStrokeWidthPx(ctx)
            view.background =
                GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(S.clCard(ctx))
                    if (sw > 0) setStroke(sw, S.widgetStrokeColor(ctx))
                }
            view.outlineProvider = ViewOutlineProvider.BACKGROUND
            view.elevation = if (sw > 0) 0f else SUBTLE_SHADOW_ELEVATION_DP * d
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && sw <= 0) {
                val dark = ColorUtils.calculateLuminance(S.clCard(ctx)) < 0.35
                val shadowColor = ColorUtils.setAlphaComponent(if (dark) Color.BLACK else 0x0F172A, if (dark) 0x88 else 0x30)
                view.outlineAmbientShadowColor = shadowColor
                view.outlineSpotShadowColor = shadowColor
            }
        }
    }
}
