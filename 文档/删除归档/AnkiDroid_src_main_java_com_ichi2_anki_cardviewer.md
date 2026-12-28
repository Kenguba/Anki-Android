# 删除归档：`AnkiDroid/src/main/java/com/ichi2/anki/cardviewer`
- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/anki/cardviewer`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `CardTemplate.kt`

- 日期：2026-12-20
- 基线版本：`cd9ad9b`（`26.12.20-00001R`）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.cardviewer` 包内）
- 删除原因：仅被零调用方的 `AndroidCardRenderContext.kt` 与 `CardTemplateTest.kt` 引用，属经典复习器渲染孤儿链。
- 原文字节数：2721 B

```kt
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.cardviewer

import android.content.Context
import androidx.annotation.CheckResult
import com.ichi2.anki.cardviewer.CardTemplate.Companion.TEMPLATE_FILE
import com.ichi2.anki.utils.ext.convertToString
import java.io.IOException

/**
 * Full HTML to be displayed in a WebView
 */
@JvmInline
value class RenderedCard(
    val html: String,
)

/**
 * The static, global AnkiDroid template for rendering a card: [TEMPLATE_FILE]
 *
 * Handles loading the file from disk and replacements of sections of dynamic content
 */
class CardTemplate(
    template: String,
) {
    private var preStyle: String? = null
    private var preScript: String? = null
    private var preClass: String? = null
    private var preContent: String? = null
    private var postContent: String? = null

    @CheckResult
    fun render(
        content: String,
        style: String,
        script: String,
        cardClass: String,
    ): RenderedCard {
        val html = preStyle + style + preScript + script + preClass + cardClass + preContent + content + postContent
        return RenderedCard(html)
    }

    init {
        // Note: This refactoring means the template must be in the specific order of style, class, content.
        // Since this is a const loaded from an asset file, I'm fine with this.
        val classDelim = "::class::"
        val styleDelim = "::style::"
        val scriptDelim = "::script::"
        val contentDelim = "::content::"
        val styleIndex = template.indexOf(styleDelim)
        val scriptIndex = template.indexOf(scriptDelim)
        val classIndex = template.indexOf(classDelim)
        val contentIndex = template.indexOf(contentDelim)
        try {
            preStyle = template.take(styleIndex)
            preScript = template.substring(styleIndex + styleDelim.length, scriptIndex)
            preClass = template.substring(scriptIndex + scriptDelim.length, classIndex)
            preContent = template.substring(classIndex + classDelim.length, contentIndex)
            postContent = template.substring(contentIndex + contentDelim.length)
        } catch (ex: StringIndexOutOfBoundsException) {
            throw IllegalStateException("The card template had replacement string order, or content changed", ex)
        }
    }

    companion object {
        private const val TEMPLATE_FILE = "card_template.html"

        /**
         * Load the template for the card
         *
         * @throws IOException failure to read [TEMPLATE_FILE]
         */
        fun load(context: Context) =
            CardTemplate(
                template = context.assets.open(TEMPLATE_FILE).convertToString(),
            )
    }
}
```

## `AndroidCardRenderContext.kt`

- 日期：2026-12-20
- 基线版本：`cd9ad9b`（`26.12.20-00001R`）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.cardviewer` 包内）
- 删除原因：全仓零调用方（`git grep AndroidCardRenderContext` 仅命中其自身定义），属经典复习器渲染孤儿链。
- 原文字节数：4583 B

```kt
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.cardviewer

import android.content.Context
import androidx.annotation.CheckResult
import com.ichi2.anki.common.preferences.sharedPrefs
import com.ichi2.anki.common.utils.ext.hideAudioPlayButtons
import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.CardOrdinal
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.TemplateManager.TemplateRenderContext.TemplateRenderOutput
import com.ichi2.anki.libanki.template.MathJax
import com.ichi2.anki.multimedia.expandSounds
import com.ichi2.anki.reviewer.ReviewerCustomFonts
import timber.log.Timber

/**
 * Holds Android-specific context which affects how a card is rendered to HTML
 *
 * @see renderCard
 */
class AndroidCardRenderContext(
    private val typeAnswer: TypeAnswer,
    private val cardAppearance: CardAppearance,
    private val cardTemplate: CardTemplate,
    private val showAudioPlayButtons: Boolean,
) {
    /**
     * Renders Android-specific functionality to produce a [RenderedCard]
     */
    @CheckResult
    fun renderCard(
        col: Collection,
        card: Card,
        side: SingleCardSide,
    ): RenderedCard {
        // obtain the libAnki-rendered card
        var content: String = if (side == SingleCardSide.FRONT) card.question(col) else card.answer(col)
        // IRI-encodes media: `foo bar` -> `foo%20bar`
        content = col.media.escapeMediaFilenames(content)
        // produces either an <input> or <span>...</span> to denote typed input
        content = filterTypeAnswer(content, side)
        // wraps content in <div id="qa">
        content = enrichWithQADiv(content)
        // expands [anki:q:1] to a play button
        content = expandSounds(content, card.renderOutput(col), col)
        // fixes an Android bug where font-weight:600 does not display
        content = CardAppearance.fixBoldStyle(content)

        // based on the content, load appropriate scripts such as MathJax, then render
        return render(content, card.ord)
    }

    private fun render(
        content: String,
        ord: CardOrdinal,
    ): RenderedCard {
        val requiresMathjax = MathJax.textContainsMathjax(content)

        val style = cardAppearance.style
        val script =
            when (requiresMathjax) {
                false -> ""
                true ->
                    """        <script src="file:///android_asset/backend/js/mathjax.js"></script>
        <script src="file:///android_asset/backend/js/vendor/mathjax/tex-chtml-full.js"></script>"""
            }
        val cardClass = cardAppearance.getCardClass(ord + 1) + if (requiresMathjax) " mathjax-needs-to-render" else ""

        Timber.v("content card = \n %s", content)
        Timber.v("::style:: / %s", style)

        return cardTemplate.render(content, style, script, cardClass)
    }

    /**
     * Adds a div html tag around the contents to have an indication, where answer/question is displayed
     *
     * @param content The content to surround with tags.
     * @return The enriched content
     */
    private fun enrichWithQADiv(content: String) =
        buildString {
            append("""<div id="qa">""")
            append(content)
            append("</div>")
        }

    private fun filterTypeAnswer(
        content: String,
        side: SingleCardSide,
    ): String =
        when (side) {
            SingleCardSide.FRONT -> typeAnswer.filterQuestion(content)
            SingleCardSide.BACK -> typeAnswer.filterAnswer(content)
        }

    private fun expandSounds(
        content: String,
        renderOutput: TemplateRenderOutput,
        col: Collection,
    ): String {
        val mediaDir = col.media.dir

        return expandSounds(
            content,
            renderOutput,
            showAudioPlayButtons,
            mediaDir,
        )
    }

    companion object {
        fun createInstance(
            context: Context,
            col: Collection,
            typeAnswer: TypeAnswer,
        ): AndroidCardRenderContext {
            val preferences = context.sharedPrefs()
            val cardAppearance = CardAppearance.create(ReviewerCustomFonts(), preferences, context.resources.configuration.fontScale)
            val cardHtmlTemplate = CardTemplate.load(context)
            val showAudioPlayButtons = !col.config.hideAudioPlayButtons
            return AndroidCardRenderContext(
                typeAnswer,
                cardAppearance,
                cardHtmlTemplate,
                showAudioPlayButtons,
            )
        }
    }
}
```


## `ViewerRefresh.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.cardviewer` 包内，与 `CardAppearance.kt` / `Gamepad.kt` 同目录）
- 删除原因：经典复习器删除（`0a5f3d5`）遗留孤儿类，全仓 `git grep -Fn ViewerRefresh` 零外部引用。
- 原文字节数：880 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.cardviewer

import anki.collection.OpChanges

/** Data for a deferred refresh of the CardViewer */
data class ViewerRefresh(
    val queues: Boolean,
    val note: Boolean,
    val card: Boolean,
) {
    companion object {
        /** updates the current state of the ViewerRefresh with additional data */
        fun updateState(
            currentState: ViewerRefresh?,
            changes: OpChanges,
        ): ViewerRefresh? {
            if (!changes.studyQueues && !changes.noteText && !changes.card) return currentState
            return ViewerRefresh(
                queues = changes.studyQueues || currentState?.queues == true,
                note = changes.noteText || currentState?.note == true,
                card = changes.card || currentState?.card == true,
            )
        }
    }
}
```
