// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.deckpicker.bookshelf

/** Presentation mode for the DeckPicker main surface. */
enum class DeckPickerViewMode(
    val prefValue: String,
) {
    SHELF("shelf"),
    LIST("list"),
    ;

    companion object {
        fun fromPref(value: String?): DeckPickerViewMode =
            entries.firstOrNull { it.prefValue == value } ?: SHELF
    }
}
