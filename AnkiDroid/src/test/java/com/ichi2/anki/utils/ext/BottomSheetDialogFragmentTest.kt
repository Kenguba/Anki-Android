// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.utils.ext

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import androidx.core.graphics.drawable.toDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.ichi2.anki.common.style.ShareStyleTokens
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BottomSheetDialogFragmentTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private class TestBottomSheetFragment(
        private val stubDialog: Dialog?,
    ) : BottomSheetDialogFragment() {
        override fun getDialog(): Dialog? = stubDialog
    }

    private fun dialogWithSheet(background: Drawable): Dialog =
        Dialog(context).apply {
            val sheet =
                FrameLayout(context).apply {
                    id = com.google.android.material.R.id.design_bottom_sheet
                    this.background = background
                }
            setContentView(sheet)
        }

    @Test
    fun `applyDynamicTopCornerRadius updates only top corners on MaterialShapeDrawable and preserves stroke`() {
        val expected = ShareStyleTokens.RD_DLG * context.resources.displayMetrics.density
        val shape =
            MaterialShapeDrawable(
                ShapeAppearanceModel.builder().setAllCornerSizes(12f).build(),
            ).apply {
                setStroke(4f, Color.BLACK)
            }

        TestBottomSheetFragment(dialogWithSheet(shape)).applyDynamicTopCornerRadius()

        val bounds = RectF()
        assertEquals(expected, shape.shapeAppearanceModel.topLeftCornerSize.getCornerSize(bounds), 0.01f)
        assertEquals(expected, shape.shapeAppearanceModel.topRightCornerSize.getCornerSize(bounds), 0.01f)
        assertEquals(0f, shape.shapeAppearanceModel.bottomLeftCornerSize.getCornerSize(bounds), 0.01f)
        assertEquals(0f, shape.shapeAppearanceModel.bottomRightCornerSize.getCornerSize(bounds), 0.01f)
        assertEquals(4f, shape.strokeWidth, 0.01f)
    }

    @Test
    fun `applyDynamicTopCornerRadius updates only top corners on GradientDrawable`() {
        val expected = ShareStyleTokens.RD_DLG * context.resources.displayMetrics.density
        val gradient = GradientDrawable().apply { cornerRadius = 12f }

        TestBottomSheetFragment(dialogWithSheet(gradient)).applyDynamicTopCornerRadius()

        assertArrayEquals(
            floatArrayOf(expected, expected, expected, expected, 0f, 0f, 0f, 0f),
            gradient.cornerRadii,
            0.01f,
        )
    }

    @Test
    fun `applyDynamicTopCornerRadius is a safe no-op when dialog or design_bottom_sheet is missing`() {
        TestBottomSheetFragment(null).applyDynamicTopCornerRadius()
        TestBottomSheetFragment(Dialog(context)).applyDynamicTopCornerRadius()

        val colorBg = Color.WHITE.toDrawable()
        val dialog = dialogWithSheet(colorBg)
        TestBottomSheetFragment(dialog).applyDynamicTopCornerRadius()
        assertSame(colorBg, dialog.findViewById<FrameLayout>(com.google.android.material.R.id.design_bottom_sheet).background)
    }
}
