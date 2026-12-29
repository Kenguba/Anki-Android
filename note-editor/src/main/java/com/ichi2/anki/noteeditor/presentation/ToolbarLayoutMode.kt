// SPDX-License-Identifier: GPL-3.0-or-later
package com.ichi2.anki.noteeditor.presentation

import androidx.annotation.StringRes
import com.ichi2.anki.CommonString

/** Layout of the formatting toolbar. */
enum class ToolbarLayoutMode { SCROLL, STACK, HIDDEN }

@StringRes
fun ToolbarLayoutMode.label(): Int = when (this) {
    ToolbarLayoutMode.SCROLL -> CommonString.note_editor_toolbar_scroll
    ToolbarLayoutMode.STACK -> CommonString.note_editor_toolbar_stack
    ToolbarLayoutMode.HIDDEN -> CommonString.note_editor_toolbar_hidden
}
