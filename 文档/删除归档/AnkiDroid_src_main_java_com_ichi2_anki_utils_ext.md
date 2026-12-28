# 删除归档：`AnkiDroid/src/main/java/com/ichi2/anki/utils/ext`
- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/anki/utils/ext`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `MutableStateFlow.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.anki.utils.ext` 包内）
- 删除原因：`26adb38` 删除 `InsertFieldDialogViewModel` 漏扫残留，全仓 `git grep -Fn MutableStateFlowKt`、`StateFlowVarDelegate`、`.asVar(` 零引用。
- 原文字节数：775 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.utils.ext

import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.reflect.KProperty

/**
 * Syntactic sugar to expose a [MutableStateFlow] as a `var`
 *
 * ```kotlin
 * var flow = savedStateHandle.getMutableStateFlow<String>("tag", "default")
 * var prop by flow.asVar()
 * ```
 */
fun <T> MutableStateFlow<T>.asVar(): StateFlowVarDelegate<T> = StateFlowVarDelegate(this)

class StateFlowVarDelegate<T>(
    private val flow: MutableStateFlow<T>,
) {
    operator fun getValue(
        thisRef: Any?,
        property: KProperty<*>,
    ): T = flow.value

    operator fun setValue(
        thisRef: Any?,
        property: KProperty<*>,
        value: T,
    ) {
        flow.value = value
    }
}
```
