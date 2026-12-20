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
