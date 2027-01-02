// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.editor

import android.view.MotionEvent
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.style.ShareStyleTokens as ST
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CodeEditorViewTest : RobolectricTest() {
    private fun layoutEditor(code: String): CodeEditorView {
        val editor = CodeEditorView(targetContext)
        editor.setCode(code, resetHistory = true)
        val w = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
        val h = View.MeasureSpec.makeMeasureSpec(1200, View.MeasureSpec.EXACTLY)
        editor.measure(w, h); editor.layout(0, 0, 600, 1200)
        return editor
    }

    @Test
    fun `fast scroll hides on short text and uses ShareStyleTokens on 3271 lines`() {
        assertEquals(View.INVISIBLE, layoutEditor("a\nb").getChildAt(1).visibility)

        val big = (1..3271).joinToString("\n") { "line_$it" }
        val ed = layoutEditor(big)
        val fs = ed.getChildAt(1)
        val d = targetContext.resources.displayMetrics.density
        assertEquals(View.VISIBLE, fs.visibility)
        assertFalse(ed.editText.isVerticalScrollBarEnabled)
        assertEquals(((ST.SP_8 * 2 + ST.SP_6) * d).toInt(), ed.editText.paddingRight)
        assertEquals((ST.TP_48 * d).toInt(), fs.layoutParams.width)
        assertEquals(ST.OP_56, fs.alpha, 0.01f)
    }

    @Test
    fun `dragging fast scroll thumb jumps proportionally across 3271 lines and stops`() {
        val big = (1..3271).joinToString("\n") { "line_$it" }
        val ed = layoutEditor(big)
        val fs = ed.getChildAt(1)
        val t = 1000L
        fun ev(dt: Long, a: Int, y: Float) =
            MotionEvent.obtain(t, t + dt, a, fs.width / 2f, y, 0).also { fs.onTouchEvent(it); it.recycle() }

        ev(0, MotionEvent.ACTION_DOWN, 20f)
        assertTrue(ed.isScrollActive())
        ev(10, MotionEvent.ACTION_MOVE, fs.height * 0.45f)
        val midY = ed.editText.scrollY
        assertTrue(midY > 0)
        ev(20, MotionEvent.ACTION_MOVE, fs.height * 0.9f)
        val botY = ed.editText.scrollY
        assertTrue(botY > midY)
        ev(30, MotionEvent.ACTION_UP, fs.height * 0.9f)
        assertFalse(ed.isScrollActive())
        assertEquals(botY, ed.editText.scrollY)
    }
}
