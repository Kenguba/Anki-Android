// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.browser

import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ichi2.anki.RobolectricTest
import com.ichi2.anki.common.preferences.sharedPrefs
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BrowserCardRedesignTest : RobolectricTest() {
    @Test
    fun `new user defaults to truncated browser rows`() {
        val prefs = targetContext.sharedPrefs()
        prefs.edit(commit = true) { remove("isTruncated") }
        val repository = BrowserOptionsRepository(prefs)
        assertThat(repository.isTruncated.value, equalTo(true))
    }

    @Test
    fun `formatDeckDisplayName replaces Anki double colon hierarchy with chevron`() {
        val formatted = BrowserMultiColumnAdapter.formatDeckDisplayName("4000 Essential English Words::Book 1::Extra")
        assertThat(formatted, equalTo("4000 Essential English Words \u203A Book 1 \u203A Extra"))
    }
}
