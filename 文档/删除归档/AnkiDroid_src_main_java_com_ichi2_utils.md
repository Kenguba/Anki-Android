# 删除归档：`AnkiDroid/src/main/java/com/ichi2/utils`
- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/utils`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `MenuItemUtil.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.utils` 包内）
- 删除原因：经典复习器删除（`0a5f3d5`）遗留孤儿扩展属性（含 `icon?.alpha!!` NPE 隐患），全仓 `git grep -Fn iconAlpha` 与 `MenuItemUtil` 零引用。
- 原文字节数：463 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import android.graphics.drawable.Drawable
import android.view.MenuItem

/**
 * Applies [Drawable.setAlpha] without affecting other drawables loaded from the same resource
 * Set-only property
 * @see Drawable.mutate
 */
@get:Deprecated("set-only property")
var MenuItem.iconAlpha: Int
    get() = this.icon?.alpha!!
    set(value) {
        this.icon?.let { it.mutate().alpha = value }
    }
```

## `HtmlUtils.kt`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `com.ichi2.utils` 包内，与 `com.ichi2.anki.backend.HtmlUtils` 同名重复）
- 删除原因：全仓 `git grep -Fn stripHtml(` 与 `HtmlUtilsKt` 零引用。
- 原文字节数：257 B

```kotlin
// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.utils

import androidx.core.text.HtmlCompat

/** Removes HTML tags from a string */
fun stripHtml(html: String): String = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY).toString()
```

## `TimeUtil.kt`

### 2026-12-29 · 基线 e629c5ed05e2（26.12.29-00003R） · 状态：已归档（`CheckResult` import）

- 原位置锚点：位于 `package com.ichi2.utils` 之后、`import com.ichi2.anki.common.time.TimeManager` 之前。
- 删除原因：仅被同批删除归档的 `Stopwatch.init` 使用，随 `Stopwatch` 一并清理以避免 `allWarningsAsErrors` 未使用 import 报错。
- 原文字节数：39 B

```kotlin
import androidx.annotation.CheckResult
```

### 2026-12-29 · 基线 e629c5ed05e2（26.12.29-00003R） · 状态：已归档（`Stopwatch`）

- 原位置锚点：位于 `coMeasureTime` 函数结束右花括号之后至文件末尾（保留仍在使用的 `measureTime` 与 `coMeasureTime`）。
- 删除原因：全仓 `git grep -Fn Stopwatch` 零外部引用。
- 原文字节数：988 B

```kotlin

/**
 * Used to time an operation across two function calls
 *
 * ```kotlin
 * private val renderStopwatch: Stopwatch = Stopwatch.init("page render")
 *
 * fun start() {
 *     renderStopwatch.reset()
 * }
 *
 * fun stop() {
 *     renderStopwatch.logElapsed()
 * }
 * ```
 *
 * -> `D/Stopwatch executed page render in 67ms`
 */
class Stopwatch(
    private val executionName: String?,
) {
    private var startTime = TimeManager.time.intTimeMS()

    fun logElapsed() {
        val endTime = TimeManager.time.intTimeMS()
        Timber.d(
            "executed %sin %dms",
            if (executionName.isNullOrEmpty()) "" else "$executionName ",
            endTime - startTime,
        )
    }

    fun reset() {
        startTime = TimeManager.time.intTimeMS()
    }

    companion object {
        /** initializes the stopwatch to ensure `stop()` before `start()` won't crash */
        @CheckResult
        fun init(executionName: String? = null) = Stopwatch(executionName)
    }
}

```
