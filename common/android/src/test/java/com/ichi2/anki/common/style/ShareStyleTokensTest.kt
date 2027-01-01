// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.common.style

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.util.TypedValue
import android.view.RoundedCorner
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.PathInterpolator
import androidx.test.core.app.ApplicationProvider
import com.google.android.material.shape.MaterialShapeDrawable
import com.ichi2.anki.common.android.R
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.anki.settings.enums.themedContext
import com.ichi2.utils.applyDynamicCornerRadius
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import com.google.android.material.R as MaterialR

@RunWith(RobolectricTestRunner::class)
class ShareStyleTokensTest {
    private val appContext: Context get() = ApplicationProvider.getApplicationContext()

    private fun themed(theme: Theme) = theme.themedContext(appContext)

    @Test
    fun `numeric tokens match shareStyle baseline specification`() {
        assertEquals(16, ShareStyleTokens.PD_16)
        assertEquals(48, ShareStyleTokens.PD_48)
        assertEquals(4, ShareStyleTokens.SP_4)
        assertEquals(6, ShareStyleTokens.SP_6)
        assertEquals(ShareStyleTokens.SP_8, ShareStyleTokens.SP_BAR)
        assertEquals(2, ShareStyleTokens.SP_2)
        assertEquals(56, ShareStyleTokens.HT_56)
        assertEquals(64, ShareStyleTokens.W_64)
        assertEquals(0.95f, ShareStyleTokens.SC_DLG_IN)
        val spring = ShareStyleTokens.ezSpring()
        assertTrue(spring is PathInterpolator)
        assertTrue(spring.getInterpolation(0.5f) > 1.0f)
        assertEquals(6, ShareStyleTokens.RD_6)
        assertEquals(16, ShareStyleTokens.RD_16)
        assertEquals(24, ShareStyleTokens.RD_24)
        assertEquals(28, ShareStyleTokens.RD_28)
        assertEquals(36, ShareStyleTokens.RD_36)
        assertEquals(ShareStyleTokens.RD_28, ShareStyleTokens.RD_DLG)
        assertEquals(999, ShareStyleTokens.RD_FULL)
        assertEquals(12, ShareStyleTokens.SP_12)
        assertEquals(32, ShareStyleTokens.HT_32)
        assertEquals(44, ShareStyleTokens.HT_44)
        assertEquals(16, ShareStyleTokens.IC_16)
        assertEquals(24, ShareStyleTokens.IC_24)
        assertEquals(48, ShareStyleTokens.TP_48)
        assertEquals(17f, ShareStyleTokens.FS_17)
        assertEquals(12f, ShareStyleTokens.FS_CAP)
        assertEquals(0.32f, ShareStyleTokens.OP_MASK)
        assertEquals(0x52000000, ShareStyleTokens.maskColor())
        assertEquals(0.56f, ShareStyleTokens.OP_56)
        assertEquals(16f to 0.38f, ShareStyleTokens.FS_16 to ShareStyleTokens.OP_DIS)
        assertEquals(150L, ShareStyleTokens.DU_150)
        assertNotNull(ShareStyleTokens.semiboldTypeface())
        assertEquals("tnum", ShareStyleTokens.FONT_FEATURE_TNUM)
        assertTrue(ShareStyleTokens.bd05Px(appContext) >= 1)
        val ez = ShareStyleTokens.ezMain()
        assertNotNull(ez)
        assertTrue(ez is PathInterpolator)
        assertEquals(0f, ez.getInterpolation(0f))
        assertEquals(1f, ez.getInterpolation(1f))
        assertTrue(ez.getInterpolation(0.5f) > 0.5f)
    }

    @Test
    fun `xml dimen tokens match ShareStyleTokens Kotlin constants`() {
        val res = appContext.resources
        val density = res.displayMetrics.density
        assertEquals(ShareStyleTokens.PD_16 * density, res.getDimension(R.dimen.share_style_pd16))
        assertEquals(ShareStyleTokens.SP_6 * density, res.getDimension(R.dimen.share_style_sp6))
        assertEquals(ShareStyleTokens.SP_8 * density, res.getDimension(R.dimen.share_style_sp8))
        assertEquals(ShareStyleTokens.SP_12 * density, res.getDimension(R.dimen.share_style_sp12))
        assertEquals(ShareStyleTokens.TP_48 * density, res.getDimension(R.dimen.share_style_tp48))
        assertEquals(ShareStyleTokens.RD_16 * density, res.getDimension(R.dimen.share_style_rd16))
        val bd05Dimen = res.getDimension(R.dimen.share_style_bd05)
        assertEquals(0.5f * density, bd05Dimen)
        assertEquals(ShareStyleTokens.bd05Px(appContext), bd05Dimen.toInt().coerceAtLeast(1))
        assertEquals(28f * density to 16f * density, res.getDimension(R.dimen.dialog_corner_radius) to res.getDimension(R.dimen.popup_corner_radius))
        val maskTv = TypedValue()
        res.getValue(R.dimen.share_style_op_mask, maskTv, true)
        assertEquals(ShareStyleTokens.OP_MASK, maskTv.float)
    }

    @Test
    fun `applyWindowMask and dialog styles enforce single-source OP_MASK 32 percent`() {
        val ctx = themed(DayTheme.LIGHT)
        val dialog = Dialog(ctx)
        ShareStyleTokens.applyWindowMask(dialog.window)
        val attrs = dialog.window!!.attributes
        assertTrue(attrs.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0)
        assertEquals(ShareStyleTokens.OP_MASK, attrs.dimAmount)

        val styles =
            listOf(
                R.style.ThemeOverlay_AnkiDroid_AlertDialog,
                R.style.AppCompatProgressDialogStyle,
                R.style.ThemeOverlay_App_BottomSheetDialog,
            )
        for (styleRes in styles) {
            val ta = ctx.obtainStyledAttributes(styleRes, intArrayOf(android.R.attr.backgroundDimEnabled, android.R.attr.backgroundDimAmount))
            try {
                assertTrue(ta.getBoolean(0, false))
                assertEquals(ShareStyleTokens.OP_MASK, ta.getFloat(1, -1f))
            } finally {
                ta.recycle()
            }
        }
    }

    @Test
    fun `attachPopupMask adds immediate non-clickable 32 percent scrim and removes cleanly`() {
        val ctx = themed(DayTheme.LIGHT)
        val root = android.widget.FrameLayout(ctx)
        val anchor = android.view.View(ctx)
        root.addView(anchor)
        val clear = ShareStyleTokens.attachPopupMask(anchor)
        val scrim = root.findViewWithTag<android.view.View>(ShareStyleTokens.TAG_POPUP_MASK)
        assertNotNull(scrim)
        assertEquals(ShareStyleTokens.maskColor(), (scrim.background as android.graphics.drawable.ColorDrawable).color)
        assertEquals(false, scrim.isClickable)
        clear()
        clear()
        assertEquals(null, root.findViewWithTag<android.view.View>(ShareStyleTokens.TAG_POPUP_MASK))
    }

    @Test
    fun `dialogCornerPx falls back to RD_DLG and clamps to RD_36`() {
        val density = 2f
        val fallback = ShareStyleTokens.RD_DLG * density
        val cap = ShareStyleTokens.RD_36 * density
        assertEquals(fallback, ShareStyleTokens.dialogCornerPx(null, density))
        assertEquals(fallback, ShareStyleTokens.dialogCornerPx(0, density))
        assertEquals(fallback, ShareStyleTokens.dialogCornerPx(-12, density))
        assertEquals(40f, ShareStyleTokens.dialogCornerPx(40, density))
        assertEquals(64f, ShareStyleTokens.dialogCornerPx(64, density))
        assertEquals(cap, ShareStyleTokens.dialogCornerPx(72, density))
        assertEquals(cap, ShareStyleTokens.dialogCornerPx(96, density))
    }

    @Test
    @SuppressLint("NewApi")
    @Config(sdk = [Build.VERSION_CODES.R])
    fun `dialogCornerPx falls back to RD_DLG below API 31`() {
        val expected = ShareStyleTokens.RD_DLG * appContext.resources.displayMetrics.density
        assertEquals(expected, ShareStyleTokens.dialogCornerPx(appContext, null))
        assertEquals(expected, ShareStyleTokens.dialogCornerPx(appContext, WindowInsets.Builder().build()))
    }

    @Test
    @SuppressLint("NewApi")
    @Config(sdk = [Build.VERSION_CODES.S])
    fun `dialogCornerPx reads API 31 rounded corners with fallback and RD_36 clamp`() {
        val density = appContext.resources.displayMetrics.density
        val fallback = ShareStyleTokens.RD_DLG * density
        val cap = ShareStyleTokens.RD_36 * density

        try {
            assertEquals(fallback, ShareStyleTokens.dialogCornerPx(appContext, null))
            assertEquals(fallback, ShareStyleTokens.dialogCornerPx(appContext, WindowInsets.Builder().build()))

            val leftPx = (24 * density).toInt()
            val inRangePx = (32 * density).toInt()
            val inRangeInsets =
                WindowInsets
                    .Builder()
                    .setRoundedCorner(
                        RoundedCorner.POSITION_BOTTOM_LEFT,
                        RoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, leftPx, leftPx, leftPx),
                    ).setRoundedCorner(
                        RoundedCorner.POSITION_BOTTOM_RIGHT,
                        RoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, inRangePx, inRangePx, inRangePx),
                    ).build()
            assertEquals(inRangePx.toFloat(), ShareStyleTokens.dialogCornerPx(appContext, inRangeInsets))

            val oversizedPx = (48 * density).toInt()
            val oversizedInsets =
                WindowInsets
                    .Builder()
                    .setRoundedCorner(
                        RoundedCorner.POSITION_BOTTOM_LEFT,
                        RoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, oversizedPx, oversizedPx, oversizedPx),
                    ).build()
            assertEquals(cap, ShareStyleTokens.dialogCornerPx(appContext, oversizedInsets))
        } finally {
            WindowInsets
                .Builder()
                .setRoundedCorner(RoundedCorner.POSITION_TOP_LEFT, null)
                .setRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT, null)
                .setRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT, null)
                .setRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT, null)
                .build()
        }
    }

    @Test
    fun `applyDynamicCornerRadius updates MaterialShapeDrawable and GradientDrawable dialog backgrounds`() {
        val ctx = themed(DayTheme.LIGHT)
        val expected = ShareStyleTokens.RD_DLG * ctx.resources.displayMetrics.density

        val shape = MaterialShapeDrawable()
        val shapeDialog = Dialog(ctx)
        shapeDialog.window!!.decorView.background = InsetDrawable(shape, 16)
        shapeDialog.applyDynamicCornerRadius()
        assertEquals(expected, shape.shapeAppearanceModel.topLeftCornerSize.getCornerSize(RectF()))

        val gradient = GradientDrawable()
        val gradientDialog = Dialog(ctx)
        gradientDialog.window!!.decorView.background = InsetDrawable(gradient, 16)
        gradientDialog.applyDynamicCornerRadius()
        assertEquals(expected, gradient.cornerRadius)
    }

    @Test
    fun `light dark and black themes resolve shareStyle single-source color tokens`() {
        val light = themed(DayTheme.LIGHT)
        assertEquals(0xFF0B6B53.toInt(), ShareStyleTokens.clPri(light))
        assertEquals(0xFFE2F0EC.toInt(), ShareStyleTokens.clPriSoft(light))
        assertEquals(0xFFEEF3F1.toInt(), ShareStyleTokens.clBg(light))
        assertEquals(0xFFFFFFFF.toInt(), ShareStyleTokens.clCard(light))
        assertEquals(0xFF0F172A.toInt(), ShareStyleTokens.clTx(light))
        assertEquals(0xFF475569.toInt(), ShareStyleTokens.clTx2(light))
        assertEquals(0xFFE2DED6.toInt(), ShareStyleTokens.clLn(light))

        val dark = themed(NightTheme.DARK)
        assertEquals(0xFF8CD5BF.toInt(), ShareStyleTokens.clPri(dark))
        assertEquals(0xFF192F29.toInt(), ShareStyleTokens.clPriSoft(dark))
        assertEquals(0xFF000000.toInt(), ShareStyleTokens.clBg(dark))
        assertEquals(0xFF1C1C1E.toInt(), ShareStyleTokens.clCard(dark))
        assertEquals(0xFF2C2C2E.toInt(), ShareStyleTokens.clCard2(dark))
        assertEquals(0xFF3A3A3C.toInt(), ShareStyleTokens.clCard3(dark))
        assertEquals(0xFFFFFFFF.toInt(), ShareStyleTokens.clTx(dark))
        assertEquals(0xFF8D8D93.toInt(), ShareStyleTokens.clTx2(dark))
        assertEquals(0xFF38383A.toInt(), ShareStyleTokens.clLn(dark))

        val black = themed(NightTheme.BLACK)
        assertEquals(0xFF151515.toInt(), ShareStyleTokens.clCard(black))
        assertNotEquals(ShareStyleTokens.clCard(dark), ShareStyleTokens.clCard(black))
        assertEquals(listOf(Color.WHITE, 0xFF2C2C2E.toInt(), 0xFF1C1C1E.toInt()), listOf(light, dark, black).map(ShareStyleTokens::clDialog))
    }

    @Test
    fun `plain and e-ink themes preserve their own backgrounds and e-ink borders`() {
        val plain = themed(DayTheme.PLAIN)
        assertEquals(Color.WHITE, ShareStyleTokens.clBg(plain))
        assertEquals(0, ShareStyleTokens.widgetStrokeWidthPx(plain))

        val einkDay = themed(DayTheme.EINK)
        assertEquals(Color.WHITE, ShareStyleTokens.clBg(einkDay))
        assertEquals(Color.BLACK, ShareStyleTokens.clPri(einkDay))
        assertEquals(Color.WHITE, ShareStyleTokens.clOnPriContainer(einkDay))
        assertTrue(ShareStyleTokens.widgetStrokeWidthPx(einkDay) > 0)

        val einkNight = themed(NightTheme.EINK)
        assertEquals(Color.BLACK, ShareStyleTokens.clBg(einkNight))
        assertEquals(listOf(Color.WHITE, Color.WHITE, Color.BLACK), listOf(plain, einkDay, einkNight).map(ShareStyleTokens::clDialog))
        assertEquals(Color.WHITE, ShareStyleTokens.clPri(einkNight))
        assertEquals(Color.BLACK, ShareStyleTokens.clOnPriContainer(einkNight))
        assertTrue(ShareStyleTokens.widgetStrokeWidthPx(einkNight) > 0)
    }

    @Test
    fun `clPriSoft is fully opaque across all six themes`() {
        for (theme in DayTheme.entries + NightTheme.entries) {
            val soft = ShareStyleTokens.clPriSoft(themed(theme))
            assertEquals(0xFF, soft ushr 24, "${theme.name}: clPriSoft must be opaque")
        }
    }

    @Test
    fun `clLn resolves to a non-transparent color across all six themes`() {
        for (theme in DayTheme.entries + NightTheme.entries) {
            val ctx = themed(theme)
            val resolved = TypedValue()
            assertTrue(
                ctx.theme.resolveAttribute(MaterialR.attr.colorOutlineVariant, resolved, true),
                "${theme.name}: colorOutlineVariant must be defined",
            )
            val line = ShareStyleTokens.clLn(ctx)
            assertTrue(Color.alpha(line) > 0, "${theme.name}: clLn must be non-transparent")
        }
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.R])
    @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun `applySearchBar preserves calibrated padding across second layout pass and sets search cursor`() {
        val ctx = themed(DayTheme.LIGHT)
        val et =
            android.widget.EditText(ctx).apply {
                textSize = 14f
                setText("搜")
            }
        ShareStyleTokens.applySearchBar(et, sample = "搜")
        et.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(240, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(48, android.view.View.MeasureSpec.EXACTLY),
        )
        et.layout(0, 0, 240, 48)
        val topAfterFirst = et.paddingTop
        val botAfterFirst = et.paddingBottom
        val iconAfterFirst = et.compoundDrawablesRelative[0]
        assertNotNull(iconAfterFirst)
        assertTrue(iconAfterFirst.bounds.width() > 0)
        assertTrue(et.textCursorDrawable is GradientDrawable)

        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        et.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(240, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(48, android.view.View.MeasureSpec.EXACTLY),
        )
        et.layout(0, 0, 240, 48)
        assertEquals(topAfterFirst, et.paddingTop)
        assertEquals(botAfterFirst, et.paddingBottom)
        assertEquals(iconAfterFirst.bounds, et.compoundDrawablesRelative[0]?.bounds)
    }
}
