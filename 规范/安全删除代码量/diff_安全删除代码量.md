# 安全删除代码量 · 本仓差异（Anki-Android）

通用流程见同夹 `README.md`，本文件只写本仓不同点。

- 资源引用扫描是本仓删除的第一风险：布局 `@id`、菜单 id、`R.id`/`R.string`/`R.array`、字符串与 83 个语言区域译文、constants 数组成员、样式与 drawable，删前逐类扫引用者。
- 删整套界面（如经典学习界面）先搬齐独有功能进保留外壳，老用户偏好走 PreferenceUpgrade 一次性映射，集合数据库不动。
- 合入前跑 lintVitalFullRelease 与 release 打包；UnusedResources 报错即残留未清，不许靠 CI 失败逐个试。
- 批量删资源脚本逐文件核 diff，constants 等常量文件重点核，禁贪婪正则。
