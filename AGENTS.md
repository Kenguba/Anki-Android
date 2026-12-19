用户=ken/风；下文「用户」即指本人，改名仍认，规矩不写死具体名。
- Follow the repository's [AI policy](AI_POLICY.md).
- Keep changes focused on the requested task. Avoid unrelated refactors, formatting, and settings changes.
- Keep branch history linear. Do not create merge commits.
- For bug fixes, write a regression test that fails for the expected reason before the fix, then confirm it passes with the fix.
- Follow the unified style spec in [规范/统一风格style/README.md](规范/统一风格style/README.md): all style values and style rules are governed by it.
- Follow mobile (iOS / Android) common frontend specs via [规范/通用前端/README.md](规范/通用前端/README.md) (mobile only, not web; entry point only, load sub-specs on demand).

## 通用层与本仓隔离（用户 2026-12-12 定）

根目录第一层的 `脚本/`、`规范/`、`文档/` 是全仓通用层，只放各仓通用的内容；本仓独有、与他仓隔离的内容不进这三处，放仓根或本仓专属目录。判断落位先问一句：这件东西换个仓还成立吗？成立进通用层，只对本仓成立就隔离在本仓。

引用关系四词（删改前分清）：引用＝A 用 B（A→B，运行依赖）；被引用＝B 被 A 用，删 B 先查全部引用者；指向＝入口/清单/声明指到文件，只导航不运行；双向指向＝两边互指（如清单↔文件头声明）。只有指向、查不到被引用，不等于可删。

## 双轨对账对照

适用范围：我每提到的一个 bug 或者开发的点，你都要去跟开发说一下；你这边也可以同步开发一份，然后对照着修改。

对账要求：同一件事我和开发都改了的，必须逐项对账、对照，分析谁对谁错；有冲突的逐条分析、说明原因与证据；判定他错或有冲突的，必须回信给他讲清为什么；同时把全量待开发事项整理成清单一并发给他、催他全部完成。

取舍标准：如果两个人都在改，先比方法，觉得谁的方法比较好就采用谁的；如果效果一样，谁的代码量比较少就采用谁的；如果代码量差不多，谁的性能高就采用谁的。

双方判断：Muse 与开发都要有主观判断、不完全相信对方结论，各自按客观证据独立复核；观点一起讨论对账，判定对方错须给证据与替代方案。

设计模型入口见 [`规范/设计模型/README.md`](规范/设计模型/README.md)：模式怎么用、有什么用、为什么这样用与本仓落点/缺口以它及同目录 `diff_设计模型.md` 为准，本文不重复。

未经 用户 允许，禁止使用、联想、提及谷歌文档；所有文档与谷歌文档无关，只用仓库 .md + 网盘同名文件。
- 性能优化：干性能活先读 `规范/性能优化/README.md` 并必同读同文件夹 `diff_性能优化.md`，再由 `diff_` 按需路由下一层

## 仓根目录地图（进仓先看，改哪进哪）

详细表见仓根 [`仓根目录地图.md`](仓根目录地图.md)。要点：`AnkiDroid/` 是安卓应用入口（启动 Activity、AndroidManifest、界面代码，打包 APK 主体，改界面进这里）；`common/` 字符串译文与共用工具（改译文进这里）；`api/` 给外部应用调用的接口（加卡、查牌组）；`gradle/`、`buildSrc/`、`.github/` 构建与打包流水线（改打包进这里）。其余模块是被主应用引用的库。模块化用途：通用模块可直接移植给另一个结构相同的程序共用一份（如日语版与英语版界面有变化但整体不变，改一次通用模块两边受益），故模块不合并、通用逻辑不写死进主模块、保持可移植边界；命名须标明管什么、通用还是专属，看名知哪些可直接拿走共用；不往上游目录塞我们的规范文档；规范在仓根 `规范/`（含 `规范/安全删除代码量/`），通用文档在 `文档/`。
