// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.graphics.Canvas
import android.graphics.RectF
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.settings.enums.DrawerMode
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.closeTo
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.greaterThan
import org.hamcrest.Matchers.lessThan
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.abs

@RunWith(AndroidJUnit4::class)
class DrawerPreviewViewTest : RobolectricTest() {
    private class RecordingCanvas : Canvas() {
        val roundRectRadii = mutableListOf<Float>()
        val translationsX = mutableListOf<Float>()
        val rectColors = mutableListOf<Int>()

        override fun drawRect(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            paint: android.graphics.Paint,
        ) {
            rectColors += paint.color
            super.drawRect(left, top, right, bottom, paint)
        }

        override fun drawRoundRect(
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            rx: Float,
            ry: Float,
            paint: android.graphics.Paint,
        ) {
            roundRectRadii += rx
            super.drawRoundRect(left, top, right, bottom, rx, ry, paint)
        }

        override fun translate(
            dx: Float,
            dy: Float,
        ) {
            translationsX += dx
            super.translate(dx, dy)
        }
    }

    private fun layoutPreview(mode: DrawerMode): DrawerPreviewView =
        DrawerPreviewView(targetContext, interactive = true).apply {
            show(mode, 100, animate = false)
            measure(
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
            )
            layout(0, 0, 1080, 800)
            seek(100)
        }

    private fun field(
        view: DrawerPreviewView,
        name: String,
    ): Any = DrawerPreviewView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(view)!!

    @Test
    fun `overlay preview scales page and menu corner radii by phone scale`() {
        val view = layoutPreview(DrawerMode.OVERLAY)
        val density = view.resources.displayMetrics.density
        val phone = field(view, "phone") as RectF
        val scale = field(view, "scale") as Float
        assertThat(scale.toDouble(), lessThan(1.0))
        assertThat(phone.width().toDouble(), greaterThan(0.0))

        val canvas = RecordingCanvas()
        view.draw(canvas)
        val g = field(view, "geometry") as DrawerMotionController.Geometry
        assertThat(g.pageScale.toDouble(), closeTo(0.86, 0.001))
        assertThat(g.pageX.toDouble(), closeTo(0.0, 0.001))
        assertThat(canvas.roundRectRadii.any { abs(it - 18f * density * scale) < 0.05f }, equalTo(true))
        assertThat(canvas.roundRectRadii.any { abs(it - 8f * density * scale) < 0.05f }, equalTo(true))
        assertThat(canvas.rectColors.contains(0x3F000000), equalTo(true))
    }

    @Test
    fun `full page preview keeps 1f pure translation without scaling`() {
        val view = layoutPreview(DrawerMode.FULL_PAGE)
        val phoneW = (field(view, "phone") as RectF).width()
        val canvas = RecordingCanvas()
        view.draw(canvas)

        val g = field(view, "geometry") as DrawerMotionController.Geometry
        assertThat(g.pageScale.toDouble(), closeTo(1.0, 0.001))
        assertThat(g.pageX.toDouble(), closeTo(phoneW.toDouble(), 0.05))
        assertThat(canvas.translationsX.any { abs(it - phoneW) < 0.05f }, equalTo(true))
    }

    @Test
    fun `push preview keeps 1f pure translation and scaled corner radius`() {
        val view = layoutPreview(DrawerMode.PUSH)
        val phoneW = (field(view, "phone") as RectF).width()
        val canvas = RecordingCanvas()
        view.draw(canvas)

        val g = field(view, "geometry") as DrawerMotionController.Geometry
        assertThat(g.pageScale.toDouble(), closeTo(1.0, 0.001))
        assertThat(g.menuX.toDouble(), closeTo(0.0, 0.001))
        assertThat(g.pageX.toDouble(), closeTo(phoneW.toDouble(), 0.05))
        val expected = 18f * view.resources.displayMetrics.density * (field(view, "scale") as Float)
        assertThat(canvas.roundRectRadii.first { it > 0f && abs(it - expected) < 0.5f }.toDouble(), closeTo(expected.toDouble(), 0.05))
    }
}
