// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.view.View
import com.ichi2.anki.common.style.ShareStyleTokens

object AnimationUtil {
    fun collapseView(
        view: View,
        animationEnabled: Boolean,
    ) {
        view.animate().cancel()
        if (!animationEnabled) {
            view.visibility = View.GONE
            view.alpha = 1.0f
            view.scaleY = 1.0f
            return
        }
        view.pivotY = 0f
        view
            .animate()
            .scaleY(0.5f)
            .alpha(0f)
            .setDuration(ShareStyleTokens.DU_150)
            .setInterpolator(ShareStyleTokens.ezMain())
            .withEndAction {
                view.visibility = View.GONE
                view.alpha = 1.0f
                view.scaleY = 1.0f
            }.start()
    }

    fun expandView(
        view: View,
        enableAnimation: Boolean,
    ) {
        view.animate().cancel()
        view.visibility = View.VISIBLE
        if (!enableAnimation) {
            view.alpha = 1.0f
            view.scaleY = 1.0f
            return
        }
        view.alpha = 0f
        view.scaleY = 1.0f
        view
            .animate()
            .alpha(1f)
            .setDuration(ShareStyleTokens.DU_150)
            .setInterpolator(ShareStyleTokens.ezMain())
            .start()
    }
}
