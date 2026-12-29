# diff_性能优化 — Anki-Android

本仓性能差异落点（复习、编辑、浏览、抽屉与学习界面预览，位于 `AnkiDroid/src/main/java/com/ichi2/`）：
- 学习界面预览（自 `stack_界面.md` 迁入并按现行实况修正：经典学习界面已删，仅留现代单预览）：`anki/preferences/ReviewerOptionsFragment.kt` 仅维护单个 `modernHost: FragmentContainerView` 挂载 `ReviewerFragment.newPreviewInstance()`，更新走 `anki/ui/windows/reviewer/ReviewerFragment.kt` `applyPreviewSettings()` 原地刷新（不重建 Fragment）；分隔胶囊拖拽 `ACTION_MOVE` 仅改 `binding.listContainer.translationY`（零 `requestLayout`），松手单次 `syncBottomPad` 提交；偏好分段单选 `utils/AnchoredPreferenceDropdown.kt` `PillIndicatorView` `onDraw` 绘圆角矩形（`LayoutParams(0, 0)` 零父测量、零 `requestLayout`）加粗体宽度占位。
- 复习：`anki/ui/windows/reviewer/ReviewerFragment.kt`、`StudyScreenRepository.kt`，切卡复用容器与 WebView 不重建视图树。
- 编辑：`anki/NoteEditorFragment.kt`、`NoteEditorActivity.kt`，字段与工具栏局部更新不触整页重排。
- 浏览：`anki/CardBrowser.kt`、`anki/browser/CardBrowserFragment.kt`，固定行高复用，筛选与滚动不阻主线程。
- 抽屉：`anki/NavigationDrawerActivity.kt`、`DeckPicker.kt`，滑出与滚动仅动合成属性。
