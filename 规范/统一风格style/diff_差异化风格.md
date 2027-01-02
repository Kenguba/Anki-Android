# diff_差异化风格（本仓差异）

所属：Kenguba/Anki-Android

本文件是本仓规范/统一风格style 目录里的「diff_差异化风格.md」：只记本仓与通用规范不同的取值、默认风格包登记值、实现载体、收编状态与具名特殊登记。通用规矩以同目录 `README.md` 为准，本文件不复述。

## 现行值与默认风格包登记

以下为本仓默认风格包（浅色 / 深色 / 纯黑）对 `README.md` 中「各项目登记」与「登记」槽位的落地取值，单源定义在 `:common:android`（`ShareStyleTokens.kt`、`share_style_tokens.xml` 与 `theme_*.xml`）：

- `clBg` 浅色：#EEF3F1（定版记录第 5 项，本项目身份色）；深色：#000000；纯黑：#000000；Plain 主题保留 #FFFFFF。
- `clBg2`（次页底）：浅色 `#E6EEEC` / 深色 #1C1C1E。
- `clCard2`（`colorSurfaceContainer`）：浅色 `#F5F8F7` / 深色 #2C2C2E / 纯黑 #1C1C1E。
- `clCard3`（`colorSurfaceContainerHigh`）：浅色 `#E6EEEC` / 深色 `#3A3A3C` / 纯黑 `#252525`。
- `clPriSoft`（`colorPrimaryContainer`，满足 `ThemeAttributesTest` 实色 `alpha == 0xFF` 不变量）：浅色 `#E2F0EC` / 深色 `#192F29` / 纯黑 `#162420`。
- `clOnPri`（`colorOnPrimary`）：浅色 #FFFFFF / 深色 #000000（保证亮鼠尾草 `#8CD5BF` 对比度）/ 纯黑 #000000。
- `clBar`（栏底）：跟随 `clBg`（无影平铺）。
- `clInput` / `clChip`（输入框底 / 胶囊底）：输入框跟随 `clCard`，胶囊跟随 `clCard2`。
- `clTxInv` / `clLink` / `clLn2`：反色文字跟随 `colorOnSurfaceInverse`，链接色跟随 `clPri`，强线跟随 `colorOutline`。
- `clOk / clWarn / clErr / clInfo` 及浅底：复用现有语义主题属性（`reminderTroubleshootingOk` / `reminderTroubleshootingWarning` / `colorError` / `colorTertiary` 与对应 Container）。
- `clChart1～clChart4`：统计页 4 态图表沿用 Anki 后端既有语义色（见具名特殊 #6）。
- `rd28` 本仓落点：仅顶部账号身份卡（`AccountHeaderPreference`）与弹窗保留 `rd28`；无身份含义的零散 `28dp`（如 `PreferenceSwitchCard`、`RecorderCard`）已收敛至 `rd24`。
- `dlgFullPct`：`80`（学习界面内下级选项自适应弹窗：复用 `createUnified` 统一弹窗入口，内容高度 `< 80%` 可用视口时居中留边 `pd16` + `rd28`，`>= 80%` 时切全屏贴满无圆角壳）。
- `fsCap / fsHead / lhTight`：`12sp` / `24sp` / `1.25`。
- `htBtn / htInput`：`48dp` / `48dp`。
- `opDis / opGhost / opMask`：`0.38` / `0.10` / `0.32`（`OP_MASK` / `@dimen/share_style_op_mask`，纯黑 32% 蒙版单源，全仓弹窗、底部抽屉、下拉/溢出菜单、FAB 与书架遮罩统一引用，侧边栏导航抽屉除外）。
- `bdFocus`：`2dp`。
- `sh3 / ezIn / ezOut / ezInOut`：暂不启用，登记前仅用 `sh0~sh2` 与 `ezMain / ezSpring`。

## 三层背景

|层|属性|Light|Dark|Black|Plain|E-Ink D/N|
|---|---|---|---|---|---|---|
|L1|`clBg`|#EEF3F1|#000000|#000000|#FFFFFF|#FFFFFF/#000000|
|L2|`clCard`|#FFFFFF|#1C1C1E|#151515|#FFFFFF|#FFFFFF/#000000(2dp)|
|L3|`dialogBackground`|#FFFFFF|#2C2C2E|#1C1C1E|#FFFFFF|#FFFFFF/#000000(2dp)|

## 实现载体（轻三层策略模式）

本仓采用 **轻三层策略模式**（不引入抽象工厂类体系）：

1. **令牌层**：`:common:android` 中 `ShareStyleTokens.kt`（Kotlin 数值与主题解析单源）+ `share_style_tokens.xml`（XML `@dimen/share_style_*` 单源）+ `theme_attrs.xml`（补 `shareStyleTextTertiary` 对齐 `clTx3`）。
2. **风格包层**：6 套原生 Android XML 主题（Light / Dark / Black / Plain / E-Ink Day / E-Ink Night）直接充当风格包；Compose 经 `AnkiDroidTheme`（`Theme.kt` / `Colors.kt`）桥接，WebView（如统计页）由宿主从 `ShareStyleTokens` 动态注入 `:root` CSS 变量。
3. **特殊层**：按文件/目录级隔离实现，在本文件「具名特殊登记」备案，不另起平行样式体系。

## 已定裁决与实现注意项（2026-12-09 用户 批复落地）

- **命名与编码**：保留 `clLn` 命名、保留 `bd05` 小数编码规则（`<1` 零开头两位，`>=1` 直写）、保持 `pd / mg / sp` 分立且同一处视觉间隔只由一种令牌承担。
- **触控热区 `tp48`**：作为热区下限，紧凑控件（32~44dp）视觉尺寸维持不变，在对应业务批次中通过 `TouchDelegate` 或透明外扩补足 `48dp` 热区。
- **正文 `fs16`**：用于阅读型与常规界面；高密度卡片浏览器主行 `15sp` 保留并登记在具名特殊 #5。
- **分组间距 `sp24`（净值口径）**：扣除平台组件自带内边距后取净值（如 `PreferenceCategory` 自带约 `16dp` 顶部内边距，装饰器 `groupTopGapPx` 取 `8dp`）。
- **字重 `fw600` 平台兼容**：通过 `ShareStyleTokens.semiboldTypeface()` 统一封装——API 28+ 使用 `Typeface.create(DEFAULT, 600, false)`，API <28 回退 `sans-serif-medium`。
- **零散圆角收编**：零散 `12dp` 收敛至 `rd16`，无身份含义的 `28dp` 收敛至 `rd24`，顶部账号身份卡保留 `rd28`。

## 收编进展与全线收官台账（第 0 期 + 第 1–8 批）

| 阶段 | 状态与基线 | 收编内容摘要 |
|---|---|---|
| 第 0 期 | 已合入 `d3194ce` | 落地 `:common:android` 令牌单源与 6 套全局主题（Light / Dark / Black / Plain / E-Ink Day / E-Ink Night）；消除 `MyTopAppBarTokens`、`BrowserMultiColumnAdapter`、`Statistics` 绕行硬编码；收编 `studyScreenElevation`、卡片浏览器 `pd16`/`sp6`/`bd05`、统计页 `bd05`/`sp24`、零散 `12dp->rd16`、`28dp->rd24`、`500->fw600` 与 `DeckPickerFloatingActionMenu` `op56`/`du150`/`ezMain` |
| 第 1 批 | 已合入 `fdee470` | `shareStyle v2` 令牌层瘦身并移除 `MyTopAppBarTokens` 中间层；全仓可滚动布局与 `SafeWebViewLayout` 隐藏滚动条全收口；设置分组卡、顶栏（View/Compose）、账号头与浏览器统一经 `ShareStyleTokens` 读取 |
| 第 2 批 | 已合入 `d51b020` | 牌组首页顶栏接入 `MyTopAppBarView.applyShareStyle`（`ht44`/`clBg`/`clTx`/`pd16`/`sp4`）；侧边栏设置页对齐 E-Ink 与单源令牌；新增 `ShareStyleTokens.dialogCornerPx`（API 31+ 动态取屏角、上限 `RD_36`、低版本回退 `RD_DLG`）经 `DialogOutline` 接入 `AlertDialogFacade` |
| 第 3 批 | 已合入 `6f41efa` | 圆角令牌收编（`ImageEditorToolbar`、`PreferenceCards`、`RecorderCard` 统一 `RD_24`/`RD_16`；`dialog_incrementer_preference`、`preference_theme_segmented`、`view_study_screen_card` 接入 `@dimen/share_style_rd16`）；5 处 `BottomSheetDialogFragment` 接入动态顶角圆角 |
| 第 4 批 | 已合入 `6f41efa` | 动画时长与缓动统一收编：`DeckPicker`、`ViewAnimations`、`AnimationUtil` 统一采用 `ShareStyleTokens.DU_150` 与 `ezMain()`，补齐 `AnimationUtilTest` |
| 第 5 批 | 已合入 `a38e018` | 输入框语义三件套首批收编：6 处对话框布局（`dialog_add_edit_reminder`、`dialog_browser_options`、`dialog_deck_description`、`dialog_incrementer_preference`、`dialog_new_note_type`、`dialog_tts_voices`）补齐 `inputType` / `imeOptions` / `importantForAutofill` |
| 第 6 批 | 本轮并行收官交付，待合入主干 | 3 处非特殊硬编码分隔线/描边色（`fragment_introduction`、`preference_widget_switch_with_separator`、`bg_preference_widget_text`）收编至 `?attr/colorOutlineVariant` 与 `@dimen/share_style_bd05`；5 处具名特殊/渐变投影经核验保留 |
| 第 7 批 | 本轮并行收官交付，待合入主干 | 剩余 12 处非特殊业务页与弹窗（24 个输入框，含 `fragment_my_account` 邮箱/密码 `autofillHints`、单行 `actionNext`/`actionDone` 与多行 `flagNoEnterAction`）输入框语义三件套收编；8 处具名特殊/纯装饰项经核验排除 |
| 第 8 批 | 本轮并行收官交付，待合入主干 | 全仓 `ShareStyleTokens` 与 `@dimen/share_style_*` 零引用审计（0 死符号、生产代码 0 改动）；`ShareStyleTokensTest.kt` 封顶补齐 XML↔Kotlin dimen 双向一致及 6 套主题 `clLn` 非透明契约测试；本台账更新至全线收官态 |

- `RecyclerFastScroller` 暂保持原状（既未移除也未入特殊），待后续确认。

## 具名特殊登记

1. **jpdict 1:1 抽屉移植**——界面与数值按 jpdict 原样保留，刻意照原样的移植，不纳入公共层收编。
2. **E-Ink 墨水屏双主题**——强制 `2dp` 边框（`widgetStrokeWidth`）、`0dp` 阴影、关闭高程叠色、纯黑白高对比；文字三档与卡片表面收敛时严防误伤其对比度。
3. **复习页**——4 档答案按钮语义色、答案区圆角与间距、用户自定义卡片 CSS 与 `flashcard.css`（含 `.typeGood/.typeBad/.typeMissed` 语义色）不可被全局覆盖、白板工具栏与录音浮窗尺寸。
4. **牌组首页**——用户自定义壁纸、三色计数、牌组名 `20sp` 粗体、左右非对称边距、底部渐隐遮罩。
5. **卡片浏览器**——`3dp` 左侧 7 色标记条、牌组路径胶囊、高密度主行 `15sp` 字号、用户百分比字体缩放、`1.5dp` 选中高亮描边、等宽数字（`tnum`）。
6. **统计页**——宿主从令牌动态注入 `:root` 样式变量、全页等宽数字（`tnum`）、原版 4 态图表语义色保留不动。
7. **设置页特化组件**——`56dp` 左侧缩进分隔线、三段主题滑块与 `32dp` 变体胶囊、`80dp` / `rd28` 顶部账号身份卡。
8. **笔记编辑器**——`52dp` 格式栏 / `44dp` 按钮、填空题色与重复提示色、多媒体画布/波形绘制区域。
9. **桌面小组件（`widgets/` RemoteViews）**——受 Android `RemoteViews` 与桌面宿主限制，独立保留静态布局与专用小组件配色。
10. **代码编辑器可拖动快速滚动条（`CodeEditorView`）**——豁免 `行为规矩与定版.md` 隐藏滚动条规则，仅限 `CodeEditorView` 生效并关闭系统竖向滚动条；全量复用 `ShareStyleTokens`（`clPri`、`SP_6`、`RD_FULL`、`TP_48`、`SP_8`、`OP_56`/`1.0f`、`DU_150`+`ezMain`），超一屏常驻，0 自创数值。
