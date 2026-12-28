# 删除归档：`common/android/src/main/res/values-pt-rPT`
- 源目录现路径：`common/android/src/main/res/values-pt-rPT`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `10-preferences.xml`

- 日期：2026-12-29
- 基线版本：e629c5ed05e2（26.12.29-00003R）
- 状态：已归档
- 原位置锚点：位于字符串 `<!-- preferences.xml entries-->` 之后、`use_input_tag` 之前
- 删除原因：仅被已同批归档删除的孤儿类 `WhiteBoardWidthDialog.kt` 引用；全仓 `git grep -Fn whiteboard_stroke_width` 无其他引用，同批删除防 `UnusedResources`。
- 原文字节数：87 B

```xml
    <string name="whiteboard_stroke_width" maxLength="41">Espessura do traço</string>
```
