# diff_通用页面 — Anki-Android

- CF-PAGE-01 侧边栏模式页已实现:DrawerMode.kt + DrawerSettingsFragment.kt + SpringDrawerLayout.kt,绿点标题动态交互预览底部按钮20dp/#006BFF/700ms唤起
- CF-PAGE-02 滑动分界线与手感页已实现:TouchZoneConfig.kt + TouchZoneSettingsFragment.kt + SpringDrawerLayout.kt + DrawerMotionController.kt + NavigationDrawerActivity.kt + Prefs.kt
- x-eink-fallback:墨水屏 2dp 高对比边线静默关闭动画
- x-storage-adapter:底层 AnkiDroid Prefs 读写,TouchZoneConfig/SettingsPortCore 映射统一 JSON 键名
- x-experience-route:立即体验返回 DeckPicker 并自动展开导航抽屉
- x-sl-pages:TouchZonePage 锁定 deck_picker/reviewer/card_browser,偏好键 swipe_zone_page_<key>
