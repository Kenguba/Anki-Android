# diff_通用逻辑与设计模式 — Anki-Android

- CF-LOG-01 分层返回与插件化预返回部分实现:NavigationDrawerActivity 抽屉优先拦截 + 设置页 onBackPressedDispatcher,无预返回偷看插件,阶段二按需评估
- CF-LOG-02 三区存储隔离与页面缓存 x-豁免:偏好走 Prefs,核心学习集合强绑定上游 libanki SQLite,仅应用偏好区参与设置导入导出,不强套 cache.* 改写 libanki
- CF-LOG-03 设置导入导出四入口与自适应增量备忘录已实现:SettingsPortCore.kt + SettingsPortUi.kt + HeaderFragment.kt + preference_headers.xml,AdaptiveSettingsMemento 20步(<30%增量/>=30%全量)
- CF-PAT-01 四项通用设计模式与六大原则部分实现:shareStyle 策略抽屉/触控热区与设置20步增量备忘录已落地,插件化预返回待评估
- x-anki-libanki-boundary:libanki 集合引擎 FSRS 排程 AnkiWeb 同步 .apkg/.colpkg 备份不纳入通用前端缓存/设置规范,严禁破坏集合数据与上游 rebase 兼容
