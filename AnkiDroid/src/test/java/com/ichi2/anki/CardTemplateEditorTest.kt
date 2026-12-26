// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.editor.CodeEditorView
import com.ichi2.anki.libanki.NotetypeJson
import com.ichi2.utils.positiveButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

internal fun RobolectricTest.withCardTemplateEditor(
    noteType: NotetypeJson,
    noteId: Long = -1L,
    ord: Int = 0,
    block: CardTemplateEditor.() -> Unit,
) {
    val intent = CardTemplateEditor.getIntent(targetContext, noteType.id, noteId, ord)
    val editor = startActivityNormallyOpenCollectionWithIntent(CardTemplateEditor::class.java, intent)
    advanceRobolectricLooper()
    editor.block()
}

@RunWith(AndroidJUnit4::class)
class CardTemplateEditorTest : RobolectricTest() {
    @Test
    fun `file tabs and edit tags switch templates and buffers cleanly`() {
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            assertEquals(0, selectedOrd)
            assertEquals(CardTemplateEditor.EditTab.FRONT, currentEditTab)
            assertEquals(tempNoteType!!.getTemplate(0).qfmt, codeEditor.getCode())

            selectEditTab(CardTemplateEditor.EditTab.BACK)
            assertEquals(CardTemplateEditor.EditTab.BACK, currentEditTab)
            assertEquals(tempNoteType!!.getTemplate(0).afmt, codeEditor.getCode())

            selectEditTab(CardTemplateEditor.EditTab.STYLING)
            assertEquals(CardTemplateEditor.EditTab.STYLING, currentEditTab)
            assertEquals(tempNoteType!!.css, codeEditor.getCode())

            selectTemplate(1)
            assertEquals(1, selectedOrd)
            assertEquals(CardTemplateEditor.EditTab.FRONT, currentEditTab)
            assertEquals(tempNoteType!!.getTemplate(1).qfmt, codeEditor.getCode())
        }
    }

    @Test
    fun `editing front back and styling marks dirty and persists on save`() {
        withCardTemplateEditor(col.notetypes.basic) {
            assertFalse(noteTypeHasChanged())
            codeEditor.editText.setText("<div>{{Front}}</div>")
            selectEditTab(CardTemplateEditor.EditTab.BACK)
            codeEditor.editText.setText("{{FrontSide}}<hr id=answer>{{Back}}")
            selectEditTab(CardTemplateEditor.EditTab.STYLING)
            codeEditor.editText.setText(".card { color: #22C55E; }")

            assertTrue(noteTypeHasChanged())
            assertTrue(displayDiscardChangesCallback.isEnabled)

            saveNoteTypeNow()
            advanceRobolectricLooper()
        }

        val saved = col.notetypes.basic
        assertEquals("<div>{{Front}}</div>", saved.templates[0].qfmt)
        assertEquals("{{FrontSide}}<hr id=answer>{{Back}}", saved.templates[0].afmt)
        assertEquals(".card { color: #22C55E; }", saved.css)
    }

    @Test
    fun `lint detects unclosed div extra closing div and unknown fields`() {
        val clean = CodeEditorView.checkTemplateIssues("<div>{{Front}}</div>{{FrontSide}}", false, listOf("Front", "Back"))
        assertFalse(clean.hasIssues)

        val broken = CodeEditorView.checkTemplateIssues("<div><div>{{Front}}</div>{{MissingField}}</div></div>", false, listOf("Front", "Back"))
        assertTrue(broken.hasIssues)
        assertEquals(0, broken.unclosedDivCount)
        assertEquals(1, broken.extraClosingDivCount)
        assertEquals(listOf("MissingField"), broken.unknownFields)

        val unclosed = CodeEditorView.checkTemplateIssues("<div><span>{{Front}}</span>", false, listOf("Front"))
        assertEquals(1, unclosed.unclosedDivCount)

        val cssIgnored = CodeEditorView.checkTemplateIssues("<div>{{Unknown}}", true, listOf("Front"))
        assertFalse(cssIgnored.hasIssues)
    }

    @Test
    fun `autocomplete inserts field on double braces and stays disabled on styling tab`() {
        withCardTemplateEditor(col.notetypes.basic) {
            assertTrue(codeEditor.autocompleteEnabled)
            codeEditor.editText.setText("Hello {{Fr")
            codeEditor.editText.setSelection(codeEditor.editText.length())
            codeEditor.updateAutocompletePopup(codeEditor.getCode())
            codeEditor.insertFieldCompletion("Front")
            assertEquals("Hello {{Front}}", codeEditor.getCode())

            selectEditTab(CardTemplateEditor.EditTab.STYLING)
            assertFalse(codeEditor.autocompleteEnabled)
            codeEditor.editText.setText(".card { /* {{Fr")
            codeEditor.editText.setSelection(codeEditor.editText.length())
            codeEditor.updateAutocompletePopup(codeEditor.getCode())
            assertFalse(codeEditor.isAutocompleteShowing())
        }
    }

    @Test
    fun `undo redo search and goto line work on code editor`() {
        withCardTemplateEditor(col.notetypes.basic) {
            codeEditor.setCode("line1\nline2 target\nline3 target", resetHistory = true)
            assertFalse(codeEditor.canUndo)

            codeEditor.editText.append("\nline4")
            assertTrue(codeEditor.canUndo)
            assertTrue(codeEditor.undo())
            assertEquals("line1\nline2 target\nline3 target", codeEditor.getCode())
            assertTrue(codeEditor.canRedo)
            assertTrue(codeEditor.redo())
            assertEquals("line1\nline2 target\nline3 target\nline4", codeEditor.getCode())

            val matches = codeEditor.findMatches("target")
            assertEquals(2, matches.size)
            codeEditor.jumpToRange(matches[1])
            assertEquals(matches[1].first, codeEditor.editText.selectionStart)

            codeEditor.gotoLine(2)
            assertEquals(6, codeEditor.editText.selectionStart)
        }
    }

    @Test
    fun `overflow menu titles match exact 12 English items in order`() {
        withCardTemplateEditor(col.notetypes.basic) {
            assertEquals(
                listOf(
                    "Search",
                    "Share",
                    "Goto Line",
                    "Syntax",
                    "Encoding",
                    "Visual Styles",
                    "Statistics",
                    "Execute",
                    "Print",
                    "Mini Toolbar",
                    "Word Wrap",
                    "Read Only",
                ),
                overflowMenuTitles(),
            )
        }
    }

    @Test
    fun `copy as markdown includes front back and styling blocks`() {
        withCardTemplateEditor(col.notetypes.basic) {
            val md = buildMarkdown()
            assertNotNull(md)
            assertTrue(md!!.contains("**Front template**"))
            assertTrue(md.contains("**Back template**"))
            assertTrue(md.contains("**Styling**"))
        }
    }

    @Test
    fun `add and delete template update template count`() {
        withCardTemplateEditor(col.notetypes.basic) {
            assertEquals(1, tempNoteType!!.templateCount)
            addCardTemplate()
            advanceRobolectricLooper()
            clickAlertDialogButton { positiveButton }
            advanceRobolectricLooper()
            assertEquals(2, tempNoteType!!.templateCount)
            assertEquals(1, selectedOrd)

            deleteCardTemplate()
            advanceRobolectricLooper()
            assertEquals(1, tempNoteType!!.templateCount)
            assertEquals(0, selectedOrd)
        }
    }

    @Test
    fun `large template line index gotoLine and field search work accurately`() {
        withCardTemplateEditor(col.notetypes.basic) {
            val big = (1..2500).joinToString("\n") { i -> if (i == 2000) "<div>{{Front}}</div>" else "line_$i" }
            codeEditor.setCode(big, resetHistory = true)
            assertEquals(2500, codeEditor.lineCount())

            codeEditor.gotoLine(2000)
            val off = codeEditor.editText.selectionStart
            assertEquals(1999, codeEditor.lineOfOffset(off))
            assertTrue(big.substring(off).startsWith("<div>{{Front}}</div>"))

            val fieldHits = CodeEditorView.computeMatches(big, "{{Front}}")
            assertEquals(1, fieldHits.size)
            assertEquals(1, codeEditor.findMatches("{{Front}}").size)
            codeEditor.setActiveMatch(0)
            assertEquals(fieldHits[0].first, codeEditor.editText.selectionStart)
        }
    }

    @Test
    fun `tracked highlight and search spans update cleanly and clear when search emptied`() {
        withCardTemplateEditor(col.notetypes.basic) {
            val sample = "<div class=\"front\">{{Front}}</div>\n<!-- note -->"
            codeEditor.setCode(sample, resetHistory = true)
            codeEditor.applyVisibleHighlight(true)
            assertTrue(codeEditor.trackedHighlightSpanCount() > 0)

            val hits = codeEditor.findMatches("Front")
            assertEquals(2, hits.size)
            assertTrue(codeEditor.trackedSearchSpanCount() > 0)

            assertEquals(0, codeEditor.findMatches("").size)
            assertEquals(0, codeEditor.trackedSearchSpanCount())

            val cssSpans = CodeEditorView.computeHighlightSpans(".card { color: #ff00aa; }", 0, CodeEditorView.SyntaxMode.CSS, true)
            assertTrue(cssSpans.isNotEmpty() && cssSpans.size % 3 == 0)
        }
    }
}
