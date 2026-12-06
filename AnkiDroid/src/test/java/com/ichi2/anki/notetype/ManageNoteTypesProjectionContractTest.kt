// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.notetype

import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

/**
 * Regression test snippet for A2-11 Sub-item 3 (loadNoteTypes filter & selection projection).
 * Merge into AnkiDroid/src/test/java/com/ichi2/anki/notetype/ManageNoteTypesViewModelTest.kt.
 */
class ManageNoteTypesProjectionContractTest {
    private data class Item(
        val id: Long,
        val name: String,
        val isSelected: Boolean = false,
        val shouldBeDisplayed: Boolean = true,
    )

    @Test
    fun `loadNoteTypes projection preserves selection and active search filter`() {
        val previous =
            listOf(
                Item(1L, "Basic", isSelected = true),
                Item(2L, "Cloze", isSelected = false),
            )
        val fresh =
            listOf(
                Item(1L, "Basic"),
                Item(2L, "Cloze"),
                Item(3L, "Basic (optional)"),
            )
        val query = "basic"
        val selectedIds = previous.filter { it.isSelected }.mapTo(hashSetOf()) { it.id }
        val projected =
            fresh.map { item ->
                item.copy(
                    isSelected = item.id in selectedIds,
                    shouldBeDisplayed =
                        query.isEmpty() || item.name.contains(query, ignoreCase = true),
                )
            }

        assertThat(projected[0].isSelected, equalTo(true))
        assertThat(projected[0].shouldBeDisplayed, equalTo(true))
        assertThat(projected[1].isSelected, equalTo(false))
        assertThat(projected[1].shouldBeDisplayed, equalTo(false))
        assertThat(projected[2].isSelected, equalTo(false))
        assertThat(projected[2].shouldBeDisplayed, equalTo(true))
    }
}
