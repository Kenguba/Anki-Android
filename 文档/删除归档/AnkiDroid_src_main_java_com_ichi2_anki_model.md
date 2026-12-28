# 删除归档：`AnkiDroid/src/main/java/com/ichi2/anki/model`
- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/anki/model`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `SpecialField.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.model` 包内）
- 删除原因：全仓仅 `CardTemplateEditor.kt` 调用 `SpecialFields.all(...)`；收敛复用 `CodeEditorView.builtinFields(front)` 单源（同步补齐 `NoteID` 自动补全）后整文件归档删除。
- 原文字节数：2,496 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.model

import androidx.annotation.VisibleForTesting
import com.ichi2.anki.cardviewer.SingleCardSide
import com.ichi2.anki.cardviewer.SingleCardSide.FRONT

/**
 * Special fields allow a card template to use properties of the current card/note
 *
 * Example: `{{Subdeck}}` displays the deck name
 *
 * - [Anki Manual: Special fields](https://docs.ankiweb.net/templates/fields.html#special-fields)
 * - [Source (permalink)](https://github.com/ankitects/anki/blob/8f2144534bff6efedb22b7f052fba13ffe28cbc2/rslib/src/notetype/mod.rs#L70-L82)
 */
@JvmInline
value class SpecialField(
    val name: String,
)

/** @see SpecialField */
object SpecialFields {
    /**
     * The content of the front template. Only valid on the back template
     *
     * `FrontSide` does not automatically play any audio that was on the front side of the card
     */
    val FrontSide = SpecialField("FrontSide")

    /**
     * The name of the card template (`Card 1`)
     */
    val CardTemplate = SpecialField("Card")

    /**
     * The card's flag, including its integer code.
     *
     * `flagN` where N :
     * * 0 - unset
     * * 1 - RED etc...
     *
     * The integer part uses Arabic numerals (0-9) on all locales.
     *
     * @see com.ichi2.anki.Flag.code
     */
    val Flag = SpecialField("CardFlag")

    /**
     * The full tree of the card's deck
     *
     * `A::B:C`
     */
    val Deck = SpecialField("Deck")

    /**
     * The card's subdeck
     *
     * `C`, if the card is in deck: `A::B:C`
     */
    val Subdeck = SpecialField("Subdeck")

    /**
     * The note's tags
     *
     * space-delimited: `tag1 tag2`
     */
    val Tags = SpecialField("Tags")

    /**
     * The name of the note type
     *
     * example: `Basic`
     */
    val NoteType = SpecialField("Type")

    /** @see com.ichi2.anki.libanki.CardId */
    val CardId = SpecialField("CardID")

    @VisibleForTesting
    internal val ALL =
        listOf(
            FrontSide,
            Deck,
            Subdeck,
            Tags,
            Flag,
            NoteType,
            CardTemplate,
            CardId,
        )

    /**
     * Returns all available special fields in an order suitable for displaying to a user
     */
    fun all(side: SingleCardSide) =
        ALL.filter { field ->
            when {
                field == FrontSide && side == FRONT -> false
                else -> true
            }
        }
}
```
