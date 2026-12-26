// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.preferences.reviewer

import android.content.SharedPreferences
import com.github.ivanshafran.sharedpreferencesmock.SPMockBuilder
import com.ichi2.testutils.common.assertThrows
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.empty
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import kotlin.test.assertContentEquals

class ReviewerMenuRepositoryTest {
    private lateinit var prefs: SharedPreferences
    private lateinit var repository: ReviewerMenuRepository

    @Before
    fun setUp() {
        prefs = SPMockBuilder().createSharedPreferences()
        repository = ReviewerMenuRepository(prefs)
    }

    // commas can't be part of an enum object name, so they are safe as separators.
    // This test serves as a safeguard against changes in the separator, which would need
    // a preference upgrade
    @Test
    fun `setPreferenceValue stores actions as comma-separated string`() {
        val actions = listOf(ViewerAction.UNDO, ViewerAction.REDO)
        repository.setDisplayTypeActions(alwaysShowActions = actions, emptyList(), emptyList())

        val expectedValue = "UNDO,REDO"
        assertEquals(expectedValue, prefs.getString(MenuDisplayType.ALWAYS.preferenceKey, null))
    }

    @Test
    fun `getActionsByMenuDisplayType returns correctly categorized items`() {
        // assuming that UNDO is the only action with ALWAYS as default, put it in another list
        repository.setDisplayTypeActions(
            alwaysShowActions = emptyList(),
            menuOnlyActions = listOf(ViewerAction.UNDO),
            disabledActions = emptyList(),
        )
        val result = repository.getActionsByMenuDisplayTypes(MenuDisplayType.ALWAYS).getValue(MenuDisplayType.ALWAYS)
        assertThat(result, empty())
    }

    @Test
    fun `getActionsByMenuDisplayType returns not configured items that have a default display type`() {
        // assuming that USER_ACTION_1 and USER_ACTION_2 don't have MENU_ONLY as default
        val userActions1and2 = listOf(ViewerAction.USER_ACTION_1, ViewerAction.USER_ACTION_2)
        repository.setDisplayTypeActions(alwaysShowActions = emptyList(), menuOnlyActions = userActions1and2, disabledActions = emptyList())
        val result = repository.getActionsByMenuDisplayTypes(MenuDisplayType.MENU_ONLY).getValue(MenuDisplayType.MENU_ONLY)
        val expected = userActions1and2 + ViewerAction.entries.filter { it.defaultDisplayType == MenuDisplayType.MENU_ONLY }
        assertContentEquals(expected, result)
    }

    @Test
    fun `getActionsByMenuDisplayType returns only the selected display types`() {
        val one = repository.getActionsByMenuDisplayTypes(MenuDisplayType.DISABLED, MenuDisplayType.MENU_ONLY)
        one.getValue(MenuDisplayType.DISABLED)
        one.getValue(MenuDisplayType.MENU_ONLY)
        assertThrows<NoSuchElementException> { one.getValue(MenuDisplayType.ALWAYS) }

        val two = repository.getActionsByMenuDisplayTypes(MenuDisplayType.ALWAYS, MenuDisplayType.DISABLED, MenuDisplayType.MENU_ONLY)
        two.getValue(MenuDisplayType.DISABLED)
        two.getValue(MenuDisplayType.ALWAYS)
        two.getValue(MenuDisplayType.MENU_ONLY)

        val three = repository.getActionsByMenuDisplayTypes(MenuDisplayType.ALWAYS)
        three.getValue(MenuDisplayType.ALWAYS)
        assertThrows<NoSuchElementException> { three.getValue(MenuDisplayType.DISABLED) }
        assertThrows<NoSuchElementException> { three.getValue(MenuDisplayType.MENU_ONLY) }
    }

    @Test
    fun `repository deduplicates actions within and across columns by priority`() {
        repository.setDisplayTypeActions(
            alwaysShowActions = listOf(ViewerAction.UNDO, ViewerAction.UNDO),
            menuOnlyActions = listOf(ViewerAction.UNDO, ViewerAction.MARK, ViewerAction.MARK),
            disabledActions = listOf(ViewerAction.MARK, ViewerAction.BROWSE),
        )
        assertEquals("UNDO", prefs.getString(MenuDisplayType.ALWAYS.preferenceKey, null))
        assertEquals("MARK", prefs.getString(MenuDisplayType.MENU_ONLY.preferenceKey, null))
        assertEquals("BROWSE", prefs.getString(MenuDisplayType.DISABLED.preferenceKey, null))

        prefs.edit()
            .putString(MenuDisplayType.ALWAYS.preferenceKey, "UNDO,UNDO")
            .putString(MenuDisplayType.MENU_ONLY.preferenceKey, "UNDO,MARK,MARK")
            .putString(MenuDisplayType.DISABLED.preferenceKey, "MARK,BROWSE,BROWSE")
            .apply()
        val map = repository.getActionsByMenuDisplayTypes()
        assertEquals(listOf(ViewerAction.UNDO), map.getValue(MenuDisplayType.ALWAYS))
        assertEquals(1, map.getValue(MenuDisplayType.MENU_ONLY).count { it == ViewerAction.MARK })
        assertEquals(0, map.getValue(MenuDisplayType.MENU_ONLY).count { it == ViewerAction.UNDO })
        assertEquals(1, map.getValue(MenuDisplayType.DISABLED).count { it == ViewerAction.BROWSE })
        assertEquals(0, map.getValue(MenuDisplayType.DISABLED).count { it == ViewerAction.MARK })
    }
}
