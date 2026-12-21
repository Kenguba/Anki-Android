# 删除归档：AnkiDroid/src/main/java/com/ichi2/anki/ui/topbar

- 源目录现路径：`AnkiDroid/src/main/java/com/ichi2/anki/ui/topbar`

## MyTopAppBarView.kt

### 2026-12-22 · 基线 d762a3d（id521）· 状态：已归档

- 原位置锚点：位于 `MyTopAppBarView.companion object` 中 `alignOpticalCenter`（L280-L293）与 `applySearchIconAligned`（L295-L316），`styleSearchView` 之前。
- 删除原因：`alignOpticalCenter` 中基于 `tv.layout` 的分支在 `SearchAutoComplete` 首次布局时会产生 9 px 垂直漂移，统一改为 `tv.paint.fontMetricsInt.let { it.ascent + it.descent }`；旧 `applySearchIconAligned` 缺少字体绑定光标与空态提示词水平间距，替换为公共方法 `applySearchBar` 供主页与卡牌浏览页复用；全仓 `git grep applySearchIconAligned` 零引用。
- 原文字节数：1716 B

```kotlin
        fun alignOpticalCenter(tv: TextView, sample: CharSequence? = tv.text): Int {
            val s = sample?.toString()?.ifEmpty { "搜" } ?: "搜"
            val r = android.graphics.Rect()
            tv.paint.getTextBounds(s, 0, s.length, r)
            val lay = tv.layout
            val lineSpan = if (lay != null && lay.lineCount > 0) {
                lay.height - 2 * lay.getLineBaseline(0)
            } else {
                tv.paint.fontMetricsInt.let { it.ascent + it.descent }
            }
            val dy = lineSpan - r.top - r.bottom
            tv.setPaddingRelative(tv.paddingStart, maxOf(dy, 0), tv.paddingEnd, maxOf(-dy, 0))
            return dy
        }

        fun applySearchIconAligned(
            tv: TextView,
            sample: CharSequence?,
            tint: Int,
            padDp: Int = ShareStyleTokens.SP_6,
            onDy: ((Int) -> Unit)? = null,
        ) {
            val d = tv.resources.displayMetrics.density
            val ic = (ShareStyleTokens.IC_16 * d + 0.5f).toInt()
            tv.includeFontPadding = false
            tv.setElegantTextHeight(false)
            if (Build.VERSION.SDK_INT >= 28) tv.isFallbackLineSpacing = false
            tv.compoundDrawablePadding = (padDp * d + 0.5f).toInt()
            val icon = tv.context.getDrawable(CommonR.drawable.ic_search_white)?.mutate()?.apply { setTint(tint) } ?: return
            tv.doOnLayout {
                val dy = alignOpticalCenter(tv, sample)
                onDy?.invoke(dy)
                val iy = Math.round(ic * 1.413f / 24f - dy / 2f)
                icon.setBounds(0, iy, ic, ic + iy)
                tv.setCompoundDrawablesRelative(icon, null, null, null)
            }
        }
```
