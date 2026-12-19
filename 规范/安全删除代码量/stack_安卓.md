# 安全删除代码量 · 安卓差异

通用流程见同夹 `README.md`，本文件只写安卓删除不同点。

- 资源引用扫描是第一风险：布局 `@id`、菜单 id、`R.id`/`R.string`/`R.array`、字符串与各语言译文、constants 数组成员、样式与 drawable，删前逐类扫引用者。
- 删整套界面先搬齐独有功能进保留外壳，老用户偏好一次性映射，集合数据库不动；Manifest 注册、设置键、路由入口同批清。
- 合入前跑 lintVital 与 release 打包，UnusedResources 报错即残留未清；批量删资源逐文件核 diff，constants 等常量文件重点核。
- 验收覆盖升级、冷启动、核心流程真机终验。
