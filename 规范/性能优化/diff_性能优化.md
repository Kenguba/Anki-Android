# diff_性能优化 — Anki-Android

本仓性能差异落点：
- 学习界面设置页经典/现代双预览 `INVISIBLE` 叠放占位、切模式跳过冗余重建、分隔胶囊拖拽 `ACTION_MOVE` 仅改 `translationY`（零 `requestLayout`）松手单次提交高度：`AnkiDroid/src/main/java/com/ichi2/anki/preferences/ReviewerOptionsFragment.kt`
- 现代学习界面预览原地更新（不重建 Fragment）：`AnkiDroid/src/main/java/com/ichi2/anki/ui/windows/reviewer/ReviewerFragment.kt`
- 预览 WebView 固定尺寸容器隔离缓存与按集合路径隔离回收：`AnkiDroid/src/main/java/com/ichi2/anki/preferences/StudyScreenPreviewCache.kt`
- 偏好行内连体分段单选 `PillIndicatorView` `onDraw` 绘圆角矩形（`LayoutParams(0, 0)` 不参与父测量、零 `requestLayout`）与粗体宽度占位：`AnkiDroid/src/main/java/com/ichi2/utils/AnchoredPreferenceDropdown.kt`
