// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.drawer

import android.graphics.Canvas
import android.graphics.Path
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

@RunWith(AndroidJUnit4::class)
class DrawerPreviewViewTest : RobolectricTest() {
    private class RecordingCanvas : Canvas() {
        val roundRectRadii = mutableListOf<Float>()
        val scalePivotsX = mutableListOf<Float>()
        var clipPathCount = 0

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

        private var lastTranslateX = Float.NaN

        override fun translate(
            dx: Float,
            dy: Float,
        ) {
            lastTranslateX = dx
            super.translate(dx, dy)
        }

        override fun scale(
            sx: Float,
            sy: Float,
        ) {
            scalePivotsX += lastTranslateX
            super.scale(sx, sy)
        }

        @Suppress("DEPRECATION")
        override fun clipPath(path: Path): Boolean {
            clipPathCount++
            return super.clipPath(path)
        }
    }

    private fun layoutPreview(mode: DrawerMode): DrawerPreviewView {
        val view = DrawerPreviewView(targetContext, interactive = true)
        view.show(mode, 100, animate = false)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 1080, 800)
        view.seek(100)
        return view
    }

    @Test
    fun `overlay preview scales page and menu corner radii by phone scale`() {
        val view = layoutPreview(DrawerMode.OVERLAY)
        val density = view.resources.displayMetrics.density
        val phoneField = DrawerPreviewView::class.java.getDeclaredField("phone").apply { isAccessible = true }
        val scaleField = DrawerPreviewView::class.java.getDeclaredField("scale").apply { isAccessible = true }
        val phone = phoneField.get(view) as RectF
        val scale = scaleField.getFloat(view)
        assertThat("preview scale must be < 1 on full width", scale.toDouble(), lessThan(1.0))
        assertThat(phone.width().toDouble(), greaterThan(0.0))

        val canvas = RecordingCanvas()
        view.draw(canvas)

        val expectedPageRadius = 18f * density * scale
        val expectedMenuRadius = 8f * density * scale
        assertThat(
            "drawPage corner radius should include scale",
            canvas.roundRectRadii.any { kotlin.math.abs(it - expectedPageRadius) < 0.05f },
            equalTo(true),
        )
        assertThat(
            "drawMenu corner radius should include scale",
            canvas.roundRectRadii.any { kotlin.math.abs(it - expectedMenuRadius) < 0.05f },
            equalTo(true),
        )
    }

    @Test
    fun `full page preview anchors scale pivot at left edge to prevent seam`() {
        val view = layoutPreview(DrawerMode.FULL_PAGE)
        val canvas = RecordingCanvas()
        view.draw(canvas)

        assertThat(
            "FULL_PAGE drawPage pivotX must be 0f",
            canvas.scalePivotsX.any { kotlin.math.abs(it) < 0.001f },
            equalTo(true),
        )
        val phoneField = DrawerPreviewView::class.java.getDeclaredField("phone").apply { isAccessible = true }
        val phoneWidth = (phoneField.get(view) as RectF).width()
        assertThat(
            "FULL_PAGE must not pivot on right edge",
            canvas.scalePivotsX.none { kotlin.math.abs(it - phoneWidth) < 0.01f },
            equalTo(true),
        )
    }

    @Test
    fun `push preview preserves center pivot and scaled corner radius`() {
        val view = layoutPreview(DrawerMode.PUSH)
        val phoneField = DrawerPreviewView::class.java.getDeclaredField("phone").apply { isAccessible = true }
        val phoneWidth = (phoneField.get(view) as RectF).width()
        val canvas = RecordingCanvas()
        view.draw(canvas)

        assertThat(
            "PUSH drawPage pivotX remains phone.width() / 2",
            canvas.scalePivotsX.any { kotlin.math.abs(it - phoneWidth / 2f) < 0.05f },
            equalTo(true),
        )
        val scaleField = DrawerPreviewView::class.java.getDeclaredField("scale").apply { isAccessible = true }
        val expectedPageRadius = 18f * view.resources.displayMetrics.density * scaleField.getFloat(view)
        assertThat(
            canvas.roundRectRadii.first { it > 0f && kotlin.math.abs(it - expectedPageRadius) < 0.5f }.toDouble(),
            closeTo(expectedPageRadius.toDouble(), 0.05),
        )
    }
}
