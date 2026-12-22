# Anki-Android 规范路由

> 向上:[`../AGENTS.md`](../AGENTS.md);上游英文`README.md` 0B不改。
> P0:[`../AI_POLICY.md`](../AI_POLICY.md)(`Assisted-by:`);线性历史禁merge;禁改`README.md`/`SECURITY.md`/`CLAUDE.md`/`docs/`;修Bug先写失败测试;[`../仓根目录地图.md`](../仓根目录地图.md)。
> 停手:下钻≤1支1层;上冒≤1层;横向`hop<=1`;总跳≤3;`SHA8`去重;`>5KB`切片。

| 索引词汇 | 文件全名 | 类别 | 技术栈 | 适用范围 | 必读/按需 | 方向 | 停手 |
|---|---|---|---|---|---|---|---|
| 多Agent | [协作与效率](协作与效率/README.md) | 通用 | 跨栈 | 七仓同步 | 多Agent必读 | 向下 | 单Agent禁 |
| 删代码 | [安全删除代码量](安全删除代码量/README.md) | 通用 | Android | +stack_安卓 | 删改必读 | 向下 | 非删禁 |
| 性能 | [性能优化](性能优化/README.md) | 通用 | Android | +界面+diff | 性能必读 | 向下 | 纯文禁 |
| 风格 | [统一风格style](统一风格style/README.md) | 通用 | UI | +4表+diff | UI必读 | 向下 | 非UI禁 |
| 网盘 | [网盘同步](网盘同步/README.md) | 通用 | 跨栈 | 七仓同步 | 同步必读 | 向下 | 非同步禁 |
| 模型 | [设计模型](设计模型/README.md) | 通用 | Android | +diff | 按需 | 向下 | 小改禁 |
| 前端 | [通用前端](通用前端/README.md) | stack | 移动端 | +4本+diff | 改端必读 | 向下 | 非端禁 |
| 文档 | [文档](../文档/README.md) | 通用 | 跨栈 | 科普地图 | 按需 | 横向 | hop<=1 |
| 搜索框、光标、视觉中心 | [`搜索框统一风格.md`](搜索框统一风格.md) | 通用 | Web/Android | 全部搜索框统一风格 | 改搜索必读 | 向下 | `规范/搜索框统一风格.md`（即停） |
