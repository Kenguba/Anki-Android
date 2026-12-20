// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs.tags

import org.junit.Assert.assertEquals
import org.junit.Test

class TagTreeMemoryTest {
    @Test
    fun `expMem overrides default expansion state independently`() {
        val tags =
            TagsList(
                allTags = listOf("a", "a::b", "a::c", "x", "x::y"),
                checkedTags = listOf("x::y"),
            )
        val defaultTree = TagTree(tags)
        val defaultVisible = (0 until defaultTree.size).map { defaultTree[it]!!.tag }
        assertEquals(listOf("a", "x", "x::y"), defaultVisible)

        val restoredTree = TagTree(tags, expMem = mapOf("a" to true, "x" to false))
        val restoredVisible = (0 until restoredTree.size).map { restoredTree[it]!!.tag }
        assertEquals(listOf("a", "a::b", "a::c", "x"), restoredVisible)
    }
}
