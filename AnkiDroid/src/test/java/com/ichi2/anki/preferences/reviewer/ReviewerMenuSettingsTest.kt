// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.reviewer

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReviewerMenuSettingsTest {
    @Test
    fun `user action card titles strip trailing digits while keeping non-user actions intact`() {
        assertEquals("User action", formatToolbarCardTitle(ViewerAction.USER_ACTION_1, "User action 1"))
        assertEquals("用户操作", formatToolbarCardTitle(ViewerAction.USER_ACTION_9, "用户操作 9"))
        assertEquals("用户操作", formatToolbarCardTitle(ViewerAction.USER_ACTION_3, "用户操作3"))
        assertEquals("Undo", formatToolbarCardTitle(ViewerAction.UNDO, "Undo"))
        assertEquals("Mark", formatToolbarCardTitle(ViewerAction.MARK, "Mark"))
    }

    @Test
    fun `moveAction supports intra-column reorder and cross-column transfer including empty column`() {
        val columns =
            listOf(
                mutableListOf(ViewerAction.UNDO),
                mutableListOf(ViewerAction.REDO, ViewerAction.MARK),
                mutableListOf(ViewerAction.BROWSE, ViewerAction.USER_ACTION_9),
            )

        assertTrue(moveAction(columns, fromCol = 1, fromPos = 0, toCol = 1, toPos = 1))
        assertEquals(listOf(ViewerAction.MARK, ViewerAction.REDO), columns[1])

        assertTrue(moveAction(columns, fromCol = 0, fromPos = 0, toCol = 2, toPos = 2))
        assertTrue(columns[0].isEmpty())
        assertEquals(listOf(ViewerAction.BROWSE, ViewerAction.USER_ACTION_9, ViewerAction.UNDO), columns[2])

        assertTrue(moveAction(columns, fromCol = 2, fromPos = 1, toCol = 0, toPos = 0))
        assertEquals(listOf(ViewerAction.USER_ACTION_9), columns[0])
        assertEquals(listOf(ViewerAction.BROWSE, ViewerAction.UNDO), columns[2])

        assertFalse(moveAction(columns, fromCol = 0, fromPos = 0, toCol = 0, toPos = 0))
    }

    @Test
    fun `direct three-column lists preserve last disabled item without off-by-one truncation`() {
        val disabled = mutableListOf(ViewerAction.BROWSE, ViewerAction.USER_ACTION_8, ViewerAction.USER_ACTION_9)
        val columns = listOf(mutableListOf(ViewerAction.UNDO), mutableListOf(ViewerAction.MARK), disabled)

        assertTrue(moveAction(columns, fromCol = 1, fromPos = 0, toCol = 0, toPos = 1))
        assertEquals(listOf(ViewerAction.UNDO, ViewerAction.MARK), columns[0])
        assertTrue(columns[1].isEmpty())
        assertEquals(listOf(ViewerAction.BROWSE, ViewerAction.USER_ACTION_8, ViewerAction.USER_ACTION_9), columns[2])
    }

    @Test
    fun `previous card info title stays untouched without digit stripping`() {
        assertEquals("上一个卡片信息", formatToolbarCardTitle(ViewerAction.PREVIOUS_CARD_INFO, "上一个卡片信息"))
    }

    @Test
    fun `repeated cross-column moves preserve unique action set across all three columns`() {
        val columns = listOf(
            mutableListOf(ViewerAction.UNDO, ViewerAction.REDO),
            mutableListOf(ViewerAction.MARK, ViewerAction.FLAG_MENU),
            mutableListOf(ViewerAction.BROWSE),
        )
        val initialSet = columns.flatten().toSet()
        assertTrue(moveAction(columns, 0, 1, 1, 0))
        assertTrue(moveAction(columns, 1, 2, 2, 1))
        assertTrue(moveAction(columns, 2, 0, 0, 1))
        val flat = columns.flatten()
        assertEquals(initialSet.size, flat.size)
        assertEquals(initialSet, flat.toSet())
    }
}
