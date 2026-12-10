// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.common.style

import android.content.Context
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.ichi2.anki.settings.enums.DayTheme
import com.ichi2.anki.settings.enums.NightTheme
import com.ichi2.anki.settings.enums.Theme
import com.ichi2.anki.settings.enums.themedContext
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ShareStyleTokensTest {
    private val appContext: Context get() = ApplicationProvider.getApplicationContext()

    private fun themed(theme: Theme) = theme.themedContext(appContext)

    @Test
    fun `numeric tokens match shareStyle baseline specification`() {
        assertEquals(16, ShareStyleTokens.PD_16)
        assertEquals(48, ShareStyleTokens.PD_48)
        assertEquals(6, ShareStyleTokens.SP_6)
        assertEquals(24, ShareStyleTokens.SP_24)
        assertEquals(ShareStyleTokens.SP_24, ShareStyleTokens.SP_GRP)
        assertEquals(ShareStyleTokens.SP_8, ShareStyleTokens.SP_BAR)
        assertEquals(16, ShareStyleTokens.RD_16)
        assertEquals(24, ShareStyleTokens.RD_24)
        assertEquals(28, ShareStyleTokens.RD_28)
        assertEquals(44, ShareStyleTokens.HT_44)
        assertEquals(48, ShareStyleTokens.TP_48)
        assertEquals(17f, ShareStyleTokens.FS_17)
        assertEquals(ShareStyleTokens.FS_17, ShareStyleTokens.FS_TITLE)
        assertEquals(16f, ShareStyleTokens.FS_16)
        assertEquals(0.5f, ShareStyleTokens.BD_05)
        assertEquals(0.56f, ShareStyleTokens.OP_56)
        assertEquals(150L, ShareStyleTokens.DU_150)
        assertEquals(300L, ShareStyleTokens.DU_300)
        assertEquals(450L, ShareStyleTokens.DU_450)
        assertEquals("tnum", ShareStyleTokens.FONT_FEATURE_TNUM)
        assertNotNull(ShareStyleTokens.semiboldTypeface())
        assertNotNull(ShareStyleTokens.ezMain())
        assertNotNull(ShareStyleTokens.ezSpring())
    }

    @Test
    fun `light dark and black themes resolve shareStyle single-source color tokens`() {
        val light = themed(DayTheme.LIGHT)
        assertEquals(0xFF0B6B53.toInt(), ShareStyleTokens.clPri(light))
        assertEquals(0xFFFFFFFF.toInt(), ShareStyleTokens.clOnPri(light))
        assertEquals(0xFFE2F0EC.toInt(), ShareStyleTokens.clPriSoft(light))
        assertEquals(0xFFEEF3F1.toInt(), ShareStyleTokens.clBg(light))
        assertEquals(0xFFFFFFFF.toInt(), ShareStyleTokens.clCard(light))
        assertEquals(0xFF0F172A.toInt(), ShareStyleTokens.clTx(light))
        assertEquals(0xFF475569.toInt(), ShareStyleTokens.clTx2(light))
        assertEquals(0xFF64748B.toInt(), ShareStyleTokens.clTx3(light))
        assertEquals(0xFFE2DED6.toInt(), ShareStyleTokens.clLn(light))

        val dark = themed(NightTheme.DARK)
        assertEquals(0xFF8CD5BF.toInt(), ShareStyleTokens.clPri(dark))
        assertEquals(0xFF000000.toInt(), ShareStyleTokens.clOnPri(dark))
        assertEquals(0xFF192F29.toInt(), ShareStyleTokens.clPriSoft(dark))
        assertEquals(0xFF000000.toInt(), ShareStyleTokens.clBg(dark))
        assertEquals(0xFF1C1C1E.toInt(), ShareStyleTokens.clCard(dark))
        assertEquals(0xFF2C2C2E.toInt(), ShareStyleTokens.clCard2(dark))
        assertEquals(0xFF3A3A3C.toInt(), ShareStyleTokens.clCard3(dark))
        assertEquals(0xFFFFFFFF.toInt(), ShareStyleTokens.clTx(dark))
        assertEquals(0xFF8D8D93.toInt(), ShareStyleTokens.clTx2(dark))
        assertEquals(0xFF71717A.toInt(), ShareStyleTokens.clTx3(dark))
        assertEquals(0xFF38383A.toInt(), ShareStyleTokens.clLn(dark))

        val black = themed(NightTheme.BLACK)
        assertEquals(0xFF151515.toInt(), ShareStyleTokens.clCard(black))
        assertNotEquals(ShareStyleTokens.clCard(dark), ShareStyleTokens.clCard(black))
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
}
