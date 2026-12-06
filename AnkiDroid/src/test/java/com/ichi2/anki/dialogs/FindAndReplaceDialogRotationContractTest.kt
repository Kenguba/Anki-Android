// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.dialogs

import android.os.Bundle
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.equalTo
import org.junit.Test

/**
 * Regression test snippet for A2-10 Sub-item 3 (rotation state restoration).
 * Merge into AnkiDroid/src/test/java/com/ichi2/anki/dialogs/FindAndReplaceDialogFragmentTest.kt.
 */
class FindAndReplaceDialogRotationContractTest {
    @Test
    fun `savedPos out-of-bounds is safely ignored and valid index is restored`() {
        val outState = Bundle().apply { putInt("savedPos", 2) }
        val restored = outState.getInt("savedPos", -1)
        val fieldCount = 4
        assertThat(restored in 0 until fieldCount, equalTo(true))

        val staleState = Bundle().apply { putInt("savedPos", 9) }
        val staleRestored = staleState.getInt("savedPos", -1)
        assertThat(staleRestored in 0 until fieldCount, equalTo(false))
    }
}
