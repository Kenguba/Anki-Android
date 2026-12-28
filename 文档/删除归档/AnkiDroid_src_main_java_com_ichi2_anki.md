# 删除归档：AnkiDroid/src/main/java/com/ichi2/anki

- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/anki`

## DeckPicker.kt

### 2026-12-21 · 基线 95d633b（id465）· 状态：已归档

- 原位置锚点：位于 `setupBookshelf()` 内 `b.bookshelfSearchInput.apply { ... }` 块中，`setCompoundDrawablesRelative(searchIcon, null, null, null)` 之后、`val defaultHint = hint` 之前。
- 删除原因：简化搜索框光标为原生 `GradientDrawable` 字体大小自动绑定（复用 XML 已设 `includeFontPadding="false"` / `fallbackLineSpacing="false"` / `elegantTextHeight="false"`），移除多余的 14 行匿名子类（原段 636 B，替换为 159 B 单行，净减 -477 B）；全仓零其他引用。
- 原文字节数：636 B

```kotlin
            if (Build.VERSION.SDK_INT >= 29) {
                val cw = (2 * d).toInt()
                val ch = (textSize * 1.15f + 0.5f).toInt()
                textCursorDrawable =
                    object : GradientDrawable() {
                        override fun setBounds(l: Int, t: Int, r: Int, b: Int) {
                            val cy = (t + b) / 2
                            super.setBounds(l, cy - ch / 2, r, cy + (ch + 1) / 2)
                        }
                    }.apply {
                        setColor(s.clPri(this@DeckPicker))
                        setSize(cw, ch)
                    }
            }
```

### 2026-12-22 · 基线 d762a3d（id521）· 状态：已归档

- 原位置锚点：位于 `setupBookshelf()` 内 `b.bookshelfSearchInput.apply { ... }` 块中，`val defaultHint = hint` 之后、`setOnFocusChangeListener` 之前（`modeShelfBtn`/`modeListBtn` 对齐行保留）。
- 删除原因：将主页与卡牌浏览页重复的搜索图标对齐与 API 29+ 字体绑定光标逻辑收敛为公共方法 `MyTopAppBarView.applySearchBar(this, defaultHint, mutedColor)`，保持主页视觉样式 100% 不变并消除重复实现；全仓零其他引用。
- 原文字节数：542 B

```kotlin
            var dy = 0
            MyTopAppBarView.applySearchIconAligned(this, defaultHint, mutedColor, s.SP_8) { dy = it }
            if (Build.VERSION.SDK_INT >= 29) {
                val ch = (textSize * 1.15f + 0.5f).toInt(); val cw = (2 * d).toInt()
                textCursorDrawable = object : GradientDrawable() { override fun setBounds(l: Int, t: Int, r: Int, b: Int) { val c = (t + b - dy) / 2; super.setBounds(l, c - ch / 2, l + cw, c - ch / 2 + ch) } }.apply { setColor(s.clPri(this@DeckPicker)); setSize(cw, ch) }
            }
```


## `NoteEditorFragment.kt`

### 2026-12-29 · 基线 e629c5ed05e2（26.12.29-00003R） · 状态：已归档（重复 import）

- 原位置锚点：位于 `import androidx.lifecycle.Lifecycle` 与 `import androidx.lifecycle.lifecycleScope` 之间（与 `import androidx.draganddrop.DropHelper` 上方的同名 import 完全重复）。
- 删除原因：重复 import 冗余行，零功能影响。
- 原文字节数：47 B

```kotlin
import androidx.core.widget.doAfterTextChanged
```
