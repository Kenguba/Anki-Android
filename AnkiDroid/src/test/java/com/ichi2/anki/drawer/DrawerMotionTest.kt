// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import com.ichi2.anki.drawer.DrawerMotionController.Geometry
import com.ichi2.anki.drawer.DrawerMotionController.Spring
import com.ichi2.anki.settings.enums.DrawerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deterministic trajectory checks; Android APIs are not invoked by this test.
 *
 * JUnit port of jpdict's DrawerMotionTest: the spring trajectory, rubber-band
 * and geometry assertions are jpdict's, with DrawerStyleSettings.Mode replaced
 * by [DrawerMode].
 */
class DrawerMotionTest {
    private fun near(
        actual: Float,
        expected: Float,
        tolerance: Float,
        message: String,
    ) {
        assertEquals("$message: $actual != $expected", expected.toDouble(), actual.toDouble(), tolerance.toDouble())
    }

    private fun trajectory(
        hz: Float,
        target: Float,
        velocity: Float,
    ): Spring {
        val spring = Spring()
        spring.target = target
        spring.velocity = velocity
        var i = 0
        while (i < hz * 3) {
            if (!spring.step(1 / hz)) break
            assertTrue("Finite trajectory", spring.position.isFinite() && spring.velocity.isFinite())
            assertTrue("Bounded trajectory", spring.position > -.1f && spring.position < 1.2f)
            i++
        }
        near(spring.position, target, .00001f, "Converges at $hz Hz")
        near(spring.velocity, 0f, .00001f, "Settled velocity")
        return spring
    }

    @Test
    fun `spring trajectories converge at every frame rate`() {
        for (hz in floatArrayOf(30f, 60f, 90f, 120f, 144f)) {
            for (ratio in floatArrayOf(0f, .01f, .2f, .44f, .45f, .9f, 1f)) {
                trajectory(hz, ratio, .8f)
            }
        }
    }

    @Test
    fun `spring is frame rate independent and reversal preserves state`() {
        val slow = Spring()
        val fast = Spring()
        slow.target = 1f
        fast.target = 1f
        slow.velocity = .8f
        fast.velocity = .8f
        repeat(15) { slow.step(1 / 60f) }
        repeat(30) { fast.step(1 / 120f) }
        near(slow.position, fast.position, .01f, "Frame-rate independent displacement")
        near(slow.velocity, fast.velocity, .1f, "Frame-rate independent velocity")
        val before = slow.position
        val velocity = slow.velocity
        slow.target = 0f
        near(slow.position, before, 0f, "Reversal preserves current position")
        near(slow.velocity, velocity, 0f, "Reversal preserves current velocity")
        slow.step(.35f)
        assertTrue("Long frame uses stable substeps", slow.position.isFinite())
    }

    @Test
    fun `rubber band is monotonic bounded and symmetric`() {
        var previous = 1f
        for (i in 0..100) {
            val shown = DrawerMotionController.rubber(1 + i / 10f, 1f)
            assertTrue("Rubber band is monotonic and bounded", shown >= previous && shown < 1.05f)
            previous = shown
        }
        near(
            DrawerMotionController.rubber(-.4f, 1f),
            -DrawerMotionController.rubber(.4f, 0f),
            .000001f,
            "Both edges use the same resistance",
        )
    }

    @Test
    fun `geometry matches between real and miniature surfaces`() {
        for (mode in DrawerMode.entries) {
            for (ratio in floatArrayOf(0f, .01f, .2f, .3f, .45f, .9f, 1f)) {
                val width = 356 * ratio
                val limit = if (ratio == 0f) 0f else 1f
                for (opening in floatArrayOf(0f, .25f, .75f, 1f)) {
                    val progress = if (ratio == 0f) 0f else opening
                    val real = Geometry()
                    val miniature = Geometry()
                    real.update(mode, progress, limit, width, 1f, 356f)
                    miniature.update(mode, progress, limit, width / 2, .5f, 178f)
                    near(real.pageX / 2, miniature.pageX, .0001f, "Preview has the same displacement")
                    near(real.menuX / 2, miniature.menuX, .0001f, "Preview has the same menu displacement")
                    near(real.pageScale, miniature.pageScale, 0f, "Preview depth matches")
                    val expectedScale = if (mode == DrawerMode.OVERLAY) 1f - .14f * ratio * real.fraction else 1f
                    near(real.pageScale, expectedScale, .0001f, "Only overlay scales by 1 - 0.14r")
                    near(real.shade, .25f * real.fraction, .0001f, "Shade caps at .25 of black in every mode")
                    if (mode == DrawerMode.OVERLAY) {
                        near(real.pageX, 0f, 0f, "Overlay home stays horizontally fixed")
                    } else {
                        near(real.pageX, width * progress, .0001f, "Page travel follows physical drawer width and opening progress")
                    }
                }
            }
        }
    }

    @Test
    fun `geometry clamps overshoot to the full-open values`() {
        for (mode in DrawerMode.entries) {
            val over = Geometry()
            over.update(mode, 1.3f, 1f, 320f, 1f)
            near(over.fraction, 1f, 0f, "Overshoot fraction clamps to 1")
            near(over.shade, .25f, .0001f, "Overshoot shade stays at the cap")
            near(over.pageScale, if (mode == DrawerMode.OVERLAY) 1 - .14f else 1f, .0001f, "Overshoot scale stays at the full-open value")
            near(over.menuX, 0f, .0001f, "Overshoot menuX clamps to 0 without pulling right off left edge")
            val under = Geometry()
            under.update(mode, -.2f, 1f, 320f, 1f)
            near(under.fraction, 0f, 0f, "Undershoot fraction clamps to 0")
            near(under.pageScale, 1f, 0f, "Undershoot scale stays at rest")
            near(under.shade, 0f, 0f, "Undershoot shade stays clear")
        }
    }
}
