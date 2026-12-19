# diff_设计规范UI-UX-IxD — Anki-Android

- CF-UI-01 shareStyle 风格变量代码化与策略风格包已实现:ShareStyleTokens.kt + 6套 XML 主题 + 9项具名特殊,规范/统一风格style/diff_差异化风格.md 完整,ShareStyleTokensTest.kt 校验
- CF-UI-02 弹窗圆角动态取设备屏幕圆角已实现:ShareStyleTokens.dialogCornerPx + DialogOutline.applyDynamicCornerRadius(AlertDialogFacade.kt)+ BottomSheetDialogFragment.applyDynamicTopCornerRadius(5处子类),API31+动态取屏角低版本回退 RD_DLG=28dp
- CF-UX-01 全应用滚动不显示滚动条部分实现:20处布局/视图收口(SafeWebViewLayout.kt/SettingsFragment.kt/18处XML),CardBrowser 快速滚动条 x- 豁免见 diff_踩坑清单.md
- CF-UX-02 触控热区下限与底部安全留白已实现:TP_48=48dp,设置页 BOTTOM_SAFE_PADDING_DP=PD_48
- CF-IXD-01 长按抑制非线性缓动删除先撤回已实现:ezMain/ezSpring 入 ShareStyleTokens.kt
- CF-IXD-02 平台差异部分实现:当前仅 Android 工程,仅维护 Android 栏预留 iOS 对照
