// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki

import androidx.appcompat.app.AlertDialog
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.common.R.plurals as CommonPlurals
import com.ichi2.anki.common.R.string as CommonString
import com.ichi2.anki.libanki.Notetypes
import com.ichi2.anki.libanki.testutils.ext.addNote
import com.ichi2.utils.getInputField
import com.ichi2.utils.negativeButton
import com.ichi2.utils.positiveButton
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowDialog

@RunWith(AndroidJUnit4::class)
class CardTemplateRepositionTest : RobolectricTest() {
    @Test
    fun `reposition keeps edits and editor selection with the moved template`() {
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            val expectedFront = tempNoteType!!.getTemplate(0).qfmt + " unsaved edit"
            codeEditor.editText.setText(expectedFront)
            selectEditTab(CardTemplateEditor.EditTab.BACK)
            val expectedBack = codeEditor.getCode()
            codeEditor.editText.setSelection(4)

            moveSelectedTemplateTo(2)

            assertEquals(listOf("Card 2", "Card 1"), tempNoteType!!.notetype.templatesNames)
            assertEquals(1, selectedOrd)
            assertEquals(CardTemplateEditor.EditTab.BACK, currentEditTab)
            assertEquals(expectedBack, codeEditor.getCode())
            assertEquals(4, codeEditor.editText.selectionStart)
            assertEquals(expectedFront, tempNoteType!!.getTemplate(1).qfmt)
            assertEquals(0, tempNoteType!!.getOriginalOrdinal(1))
            assertTrue(noteTypeHasChanged())
            assertTrue(displayDiscardChangesCallback.isEnabled)

            codeEditor.editText.append(" moved back")
            assertEquals(expectedBack + " moved back", tempNoteType!!.getTemplate(1).afmt)
            assertEquals(
                col.notetypes.basicAndReversed.templates[1].afmt,
                tempNoteType!!.getTemplate(0).afmt,
            )

            moveSelectedTemplateTo(1)
            assertEquals(0, selectedOrd)
            assertEquals(expectedBack + " moved back", codeEditor.getCode())
        }
    }

    @Test
    fun `saving a reposition preserves card identities and scheduling and supports undo`() =
        runTest {
            val note = addBasicAndReversedNote()
            val originalCards = note.cards().sortedBy { it.ord }
            val scheduledCard =
                originalCards.first().apply {
                    due = 123
                    ivl = 7
                }
            col.updateCard(scheduledCard)

            withCardTemplateEditor(col.notetypes.basicAndReversed) {
                moveSelectedTemplateTo(2)
                assertEquals(listOf("Card 1", "Card 2"), col.notetypes.basicAndReversed.templatesNames)
                assertEquals(listOf(0, 1), originalCards.map { col.getCard(it.id).ord })
                saveChanges()
            }

            assertEquals(listOf("Card 2", "Card 1"), col.notetypes.basicAndReversed.templatesNames)
            assertEquals(listOf(1, 0), originalCards.map { col.getCard(it.id).ord })
            assertEquals(123, col.getCard(scheduledCard.id).due)
            assertEquals(7, col.getCard(scheduledCard.id).ivl)
            assertEquals(originalCards.map { it.id }.toSet(), note.cids().toSet())

            col.undo()
            assertEquals(listOf("Card 1", "Card 2"), col.notetypes.basicAndReversed.templatesNames)
            assertEquals(listOf(0, 1), originalCards.map { col.getCard(it.id).ord })
            col.redo()
            assertEquals(listOf(1, 0), originalCards.map { col.getCard(it.id).ord })
        }

    @Test
    fun `deleting a moved template after recreation deletes only its cards`() {
        val note = addBasicAndReversedNote()
        val reverseCardId = note.cards().single { it.ord == 1 }.id
        val intent = CardTemplateEditor.getIntent(targetContext, col.notetypes.basicAndReversed.id, note.id, ord = 0)
        val controller = startActivityControllerNormallyOpenCollectionWithIntent(CardTemplateEditor::class.java, intent)

        controller.get().moveSelectedTemplateTo(2)
        controller.recreate()
        advanceRobolectricLooper()
        with(controller.get()) {
            assertEquals(1, selectedOrd)
            deleteSelectedTemplate()
            saveChanges()
        }

        assertEquals(listOf(reverseCardId), note.cids())
        assertEquals(listOf("Card 2"), col.notetypes.basicAndReversed.templatesNames)
    }

    @Test
    fun `moving and deleting an unsaved addition preserves the original cards`() {
        val note = addBasicAndReversedNote()
        val originalIds = note.cids().toSet()
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            addCardTemplate()
            advanceRobolectricLooper()
            clickAlertDialogButton { positiveButton }
            advanceRobolectricLooper()
            assertEquals(2, selectedOrd)

            moveSelectedTemplateTo(1)
            assertTrue(CardTemplateNotetype.isOrdinalPendingAdd(tempNoteType!!, 0))
            deleteCardTemplate()
            advanceRobolectricLooper()
            assertEquals(listOf("Card 1", "Card 2"), tempNoteType!!.notetype.templatesNames)
            assertFalse(noteTypeHasChanged())
            saveChanges()
        }
        assertEquals(originalIds, note.cids().toSet())
    }

    @Test
    fun `deletion checks after a move use the original ordinal`() {
        val noteType = col.notetypes.byName("Basic (optional reversed card)")!!
        col.addNote(
            col.newNote(noteType).apply {
                setField(0, "Front")
                setField(1, "Back")
            },
        )
        withCardTemplateEditor(noteType) {
            moveSelectedTemplateTo(2)
            deleteCardTemplate()
            advanceRobolectricLooper()
            assertEquals(getResourceString(CommonString.orphan_note_message), getAlertDialogText(true))
            clickAlertDialogButton { positiveButton }
            assertEquals(2, tempNoteType!!.templateCount)
        }
    }

    @Test
    fun `deletion confirmation counts the moved card type`() {
        val noteType = col.notetypes.basicAndReversed
        val spare =
            Notetypes.newTemplate("Spare").apply {
                qfmt = "{{Front}} spare"
                afmt = "{{Back}}"
            }
        col.notetypes.addTemplate(noteType, spare)
        addBasicAndReversedNote("one", "back")
        addBasicAndReversedNote("two", "")

        withCardTemplateEditor(noteType) {
            selectTemplate(1)
            advanceRobolectricLooper()
            moveSelectedTemplateTo(1)
            deleteCardTemplate()
            advanceRobolectricLooper()
            assertEquals(
                getQuantityString(CommonPlurals.card_template_editor_confirm_delete, 1, 1, "Card 2"),
                getAlertDialogText(true),
            )
        }
    }

    @Test
    fun `cancel and the current position leave the note type unchanged`() {
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            showRepositionDialog()
            advanceRobolectricLooper()
            clickAlertDialogButton { negativeButton }
            assertFalse(noteTypeHasChanged())
            moveSelectedTemplateTo(1)
            assertFalse(noteTypeHasChanged())
            assertFalse(displayDiscardChangesCallback.isEnabled)
            assertEquals(0, selectedOrd)
        }
    }

    @Test
    fun `a synced collection requires confirmation before repositioning`() {
        val note = addBasicAndReversedNote()
        val originalIds = note.cids().toSet()
        col.setSchemaModified()
        col.db.execute("update col set ls = scm")
        assertFalse(col.schemaChanged())
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            moveSelectedTemplateTo(2)
            assertEquals(getResourceString(CommonString.full_sync_confirmation), getAlertDialogText(true))
            assertFalse(noteTypeHasChanged())
            clickAlertDialogButton { negativeButton }
            advanceRobolectricLooper()
            assertFalse(noteTypeHasChanged())
            assertFalse(col.schemaChanged())
            assertEquals(0, selectedOrd)

            moveSelectedTemplateTo(2)
            clickAlertDialogButton { positiveButton }
            advanceRobolectricLooper()
            assertEquals(listOf("Card 2", "Card 1"), tempNoteType!!.notetype.templatesNames)
            assertTrue(col.schemaChanged())
            saveChanges()
        }
        assertEquals(originalIds, note.cids().toSet())
    }

    @Test
    fun `the current position does not require a full sync`() {
        col.setSchemaModified()
        col.db.execute("update col set ls = scm")
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            moveSelectedTemplateTo(1)
            assertFalse(noteTypeHasChanged())
            assertFalse(col.schemaChanged())
            assertFalse(ShadowDialog.getLatestDialog().isShowing)
        }
    }

    @Test
    fun `reposition is available only for standard note types with multiple templates`() {
        for (noteType in listOf(col.notetypes.basic, col.notetypes.cloze, col.notetypes.byName("Image Occlusion")!!)) {
            withCardTemplateEditor(noteType) {
                assertFalse(canReposition())
            }
        }
        withCardTemplateEditor(col.notetypes.basicAndReversed) {
            assertTrue(canReposition())
        }
    }

    private fun CardTemplateEditor.moveSelectedTemplateTo(position: Int) {
        showRepositionDialog()
        advanceRobolectricLooper()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.getInputField().setText(position.toString())
        assertTrue(dialog.positiveButton.isEnabled)
        dialog.positiveButton.performClick()
        advanceRobolectricLooper()
    }

    private fun CardTemplateEditor.deleteSelectedTemplate() {
        deleteCardTemplate()
        advanceRobolectricLooper()
        clickAlertDialogButton { positiveButton }
        advanceRobolectricLooper()
    }

    private fun CardTemplateEditor.saveChanges() {
        saveNoteTypeNow()
        advanceRobolectricLooper()
    }
}
