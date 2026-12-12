// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.ui

import android.view.View
import android.view.animation.PathInterpolator
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.style.ShareStyleTokens
import com.ichi2.anki.ui.animations.fadeIn
import com.ichi2.anki.ui.animations.fadeOut
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(AndroidJUnit4::class)
class AnimationUtilTest : RobolectricTest() {
    @Test
    fun `collapseView and expandView use ShareStyleTokens DU_150 and ezMain`() {
        val view = View(targetContext)
        val expectedMid = ShareStyleTokens.ezMain().getInterpolation(0.5f)

        AnimationUtil.collapseView(view, animationEnabled = true)
        assertEquals(ShareStyleTokens.DU_150, view.animate().duration)
        assertTrue(view.animate().interpolator is PathInterpolator)
        assertEquals(expectedMid, view.animate().interpolator.getInterpolation(0.5f))

        AnimationUtil.expandView(view, enableAnimation = true)
        assertEquals(View.VISIBLE, view.visibility)
        assertEquals(ShareStyleTokens.DU_150, view.animate().duration)
        assertTrue(view.animate().interpolator is PathInterpolator)
        assertEquals(expectedMid, view.animate().interpolator.getInterpolation(0.5f))
    }

    @Test
    fun `collapseView and expandView apply immediate state when animation disabled`() {
        val view = View(targetContext)

        AnimationUtil.collapseView(view, animationEnabled = false)
        assertEquals(View.GONE, view.visibility)
        assertEquals(1.0f, view.alpha)
        assertEquals(1.0f, view.scaleY)

        AnimationUtil.expandView(view, enableAnimation = false)
        assertEquals(View.VISIBLE, view.visibility)
        assertEquals(1.0f, view.alpha)
        assertEquals(1.0f, view.scaleY)
    }

    @Test
    fun `ViewAnimations fadeIn and fadeOut default to DU_150 and ezMain while keeping custom duration`() {
        val view = View(targetContext)
        val expectedMid = ShareStyleTokens.ezMain().getInterpolation(0.5f)

        val fadeInAnim = view.fadeIn()
        assertEquals(ShareStyleTokens.DU_150, fadeInAnim.duration)
        assertTrue(fadeInAnim.interpolator is PathInterpolator)
        assertEquals(expectedMid, fadeInAnim.interpolator.getInterpolation(0.5f))

        val fadeOutAnim = view.fadeOut()
        assertEquals(ShareStyleTokens.DU_150, fadeOutAnim.duration)
        assertTrue(fadeOutAnim.interpolator is PathInterpolator)
        assertEquals(expectedMid, fadeOutAnim.interpolator.getInterpolation(0.5f))

        assertEquals(240L, view.fadeIn(duration = 240).duration)
        assertEquals(240L, view.fadeOut(duration = 240).duration)
    }
}
