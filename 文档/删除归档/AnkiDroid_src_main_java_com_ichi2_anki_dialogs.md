# 删除归档：`AnkiDroid/src/main/java/com/ichi2/anki/dialogs`
- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/anki/dialogs`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `Utils.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.dialogs` 包内）
- 删除原因：全仓 `git grep -Fn makeLinksClickable` 零外部引用。
- 原文字节数：780 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText:  Copyright (c) 2022 Oakkitten

package com.ichi2.anki.dialogs

import android.text.method.LinkMovementMethod
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * Render the alert dialog constructed clickable.
 * @return The dialog
 */
/* As far as understood, making links clickable should be done on the Alert before being shown.
 * So it must be the last call on the builder.
 */
fun AlertDialog.Builder.makeLinksClickable() = create().makeLinksClickable()

fun AlertDialog.makeLinksClickable() =
    apply {
        setOnShowListener {
            findViewById<TextView>(android.R.id.message)
                ?.movementMethod = LinkMovementMethod.getInstance()
        }
    }
```

## `WhiteBoardWidthDialog.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.dialogs` 包内）
- 删除原因：经典复习器删除（`0a5f3d5`）遗留孤儿弹窗，全仓 `git grep -Fn WhiteBoardWidthDialog` 零外部引用；其唯一引用的字符串 `whiteboard_stroke_width` 在 83 个语种 `10-preferences.xml` 中同批归档并删除。
- 原文字节数：2,780 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later
// SPDX-FileCopyrightText: Copyright (c) 2021 Akshay Jadhav <jadhavakshay0701@gmail.com>

package com.ichi2.anki.dialogs

import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.SeekBar.OnSeekBarChangeListener
import androidx.appcompat.app.AlertDialog
import com.ichi2.anki.CommonString
import com.ichi2.ui.FixedTextView
import com.ichi2.utils.negativeButton
import com.ichi2.utils.positiveButton
import com.ichi2.utils.show
import com.ichi2.utils.title
import java.util.function.Consumer

class WhiteBoardWidthDialog(
    private val context: Context,
    private var wbStrokeWidth: Int,
) {
    private var strokeWidthText: FixedTextView? = null
    var onStrokeWidthChanged: Consumer<Int>? = null
    private val seekBarChangeListener: OnSeekBarChangeListener =
        object : OnSeekBarChangeListener {
            override fun onProgressChanged(
                seekBar: SeekBar,
                value: Int,
                b: Boolean,
            ) {
                wbStrokeWidth = value
                strokeWidthText!!.text = "" + value
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {
                // intentionally blank
            }

            override fun onStopTrackingTouch(seekBar: SeekBar) {
                // intentionally blank
            }
        }

    fun showStrokeWidthDialog() {
        val layout = LinearLayout(context)
        layout.orientation = LinearLayout.VERTICAL
        layout.setPaddingRelative(6, 6, 6, 6)
        strokeWidthText = FixedTextView(context)
        strokeWidthText!!.gravity = Gravity.CENTER_HORIZONTAL
        strokeWidthText!!.textSize = 30f
        strokeWidthText!!.text = "" + wbStrokeWidth
        val params = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        layout.addView(strokeWidthText, params)
        val seekBar = SeekBar(context)
        seekBar.progress = wbStrokeWidth
        seekBar.setOnSeekBarChangeListener(seekBarChangeListener)
        layout.addView(
            seekBar,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ),
        )
        AlertDialog.Builder(context).show {
            title(CommonString.whiteboard_stroke_width)
            positiveButton(CommonString.save) {
                onStrokeWidthChanged?.accept(wbStrokeWidth)
            }
            negativeButton(CommonString.dialog_cancel)
            setView(layout)
        }
    }

    fun onStrokeWidthChanged(c: Consumer<Int>?) {
        onStrokeWidthChanged = c
    }
}
```
