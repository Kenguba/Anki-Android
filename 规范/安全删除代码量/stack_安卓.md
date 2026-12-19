# 安全删除代码量 · 安卓差异

通用流程见同夹 `README.md`，本文件只写安卓删除不同点。

- 资源引用扫描是第一风险：布局 `@id`、菜单 id、`R.id`/`R.string`/`R.array`、字符串与各语言译文、constants 数组成员、样式与 drawable，删前逐类扫引用者。
- 删整套界面先搬齐独有功能进保留外壳，老用户偏好一次性映射，集合数据库不动；Manifest 注册、设置键、路由入口同批清。
- 合入前跑 lintVital 与 release 打包，UnusedResources 报错即残留未清；批量删资源逐文件核 diff，constants 等常量文件重点核。
- 验收覆盖升级、冷启动、核心流程真机终验。

> - `role`: `stack`（仅分发含 Android 原生源码仓：`Anki-Android`、`jpdict-android`、`jpcard-mix`、`useful-all`、`draft-test`）
> - `spec-version`: `v2.0.0` · `source-of-truth`: `useful-all` · `updated`: `2026-12-19`

## 真实教训（2026-12-19 anki 删经典整套，连败五次）

1. 漏删布局引用 `bottom_area_layout`，资源链接失败——删布局/id 前扫全部布局引用。
2. 删经典菜单连带删现代仍用的 `action_bury`/`action_suspend` id，编译未解析——被删文件定义的 id 先查保留代码引用者。
3. lint UnusedResources 残留 70 项——删功能同批删专属资源与各语言译文，合入前跑 lint。
4. 清理脚本正则误删 constants 同步媒体常量与数组——批量脚本逐文件核 diff，禁贪婪匹配。
5. 未用样式文件成孤儿被 lint 拦——孤儿文件与孤儿资源同批扫。

共同根因：合入前没跑完整 lint/打包验证与跨模块引用图扫描。按本规范执行即可避免。
