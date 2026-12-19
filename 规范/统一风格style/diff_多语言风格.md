# diff_多语言风格（本仓差异，按需分包）

本文件是统一风格style 的本仓差异，与 `规范/统一风格style/README.md` 同目录；多语言是风格体系里独立的一包，按需才读，不读不影响通用规矩的执行。本文件记 Anki-Android 本仓语言包的机制与现状；通用风格变量与行为规矩仍以 README.md 为准。

## 机制：策略模式

多语言与风格包同构，走策略模式（Strategy）：

- 字段 = 文案键（字符串名），全语言包键集相同、含义相同
- 一种语言 = 一个语言包 = 一份完整的键值表；默认包为英语（`values/`）
- 界面只认键、渲染时读「当前语言包」；切换语言 = 换加载哪一个包，不改任何页面代码
- 新增一种语言只新增一个包，不改键名、不改代码；包的实现载体是平台资源系统

## 本仓现状：83 种语言

默认包英语（`values/`）+ 82 个翻译包，共 83 种语言。语言包全部落在公共模块 `common/android/src/main/res/values-<locale>/`；应用模块 `AnkiDroid/src/main/res` 只有默认 `values/` 与配置限定目录（land / night / sw360dp / sw600dp，非语言包），其余模块（anki-common、api、widgets）只有默认 `values/`。

翻译包 locale 代码（按代码字母序，含平台旧代码，原样记现行目录名）：

af、am、ar、az、be、bg、bn、ca、ckb、cs、da、de、el、eo、es-rAR、es-rES、et、eu、fa、fi、fil、fr、fy、ga、gl、got、gu、heb、hi、hr、hu、hy、ind、it、iw、ja、ka、kk、km、kn、ko、ku、ky、lt、lv、mk、ml、mn、mr、ms、my、nl、nn、no、or、pa、pl、pt-rBR、pt-rPT、ro、ru、sat、sc、sk、sl、sq、sr、sv、ta、te、tgl、th、ti、tr、tt、ug、uk、ur、uz、vi、zh-rCN、zh-rTW

其中简体中文包为 `values-zh-rCN`、繁体中文包为 `values-zh-rTW`；heb 与 iw 同为希伯来语的新旧代码目录，ind 为印度尼西亚语旧代码目录，均按现行目录原样保留。

## 包纪律

- 键集一致：任何语言包与默认包的键含义必须一一对应，不许在某个包里自创键或改键义
- 缺键回落：某包缺某个键时，按平台资源解析规则回落到默认包（英语）显示；缺键是待补的欠账，不许当作正常状态长期留着
- 新增文案同批落地：新增用户可见字符串，必须在同一次变更里同时落默认包（英语）与简体中文包（`values-zh-rCN`）；只交英语不算交付完整。其余语言按翻译流程跟进
- 可见文案的行末标点等行为规矩与 readme.md「行为规矩」节一致，语言包不另立规矩
