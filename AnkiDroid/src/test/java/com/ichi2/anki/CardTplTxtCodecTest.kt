// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CardTplTxtCodecTest {
    @get:Rule
    val tmpDir = TemporaryFolder()

    @Test
    fun `escTpl and unescTpl round-trip special characters losslessly`() {
        val samples =
            listOf(
                "",
                "plain text",
                "a\tb\nc\rd\\e",
                "\\t\\n\\r\\\\",
                "<div>{{c1::Cloze}} \\(x^2\\) <img src=\"a.png\">[sound:b.mp3]</div>",
                "中文\t日本語\n한국어\r\n末尾\\",
            )
        for (sample in samples) {
            val encoded = escTpl(sample)
            assertFalse(encoded.contains('\t'))
            assertFalse(encoded.contains('\n'))
            assertFalse(encoded.contains('\r'))
            assertEquals(sample, unescTpl(encoded))
        }
    }

    @Test
    fun `isCardTplTxt detects magic header and rejects legacy csv`() {
        val tplFile = tmpDir.newFile("cards_tpl.txt")
        tplFile.writeText("$CARD_TPL_HDR\n#tpl:0\te30=\n0\tDefault\t\tFront\tBack\n")
        assertTrue(isCardTplTxt(tplFile.absolutePath))

        val legacyCsv = tmpDir.newFile("legacy.txt")
        legacyCsv.writeText("#separator:tab\nFront\tBack\n")
        assertFalse(isCardTplTxt(legacyCsv.absolutePath))

        assertFalse(isCardTplTxt(tmpDir.root.resolve("missing.txt").absolutePath))
    }
}
