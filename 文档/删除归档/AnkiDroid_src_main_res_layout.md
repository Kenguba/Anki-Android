# 删除归档：`AnkiDroid/src/main/res/layout`
- 源目录现路径：`AnkiDroid/src/main/res/layout`
- 归档依据：`规范/安全删除代码量/README.md`（先归档后删除，不参与运行、不计入生产代码量）

## `item_reviewer_menu_display_type.xml`

- 日期：2026-12-20
- 基线版本：`cd9ad9b`（`26.12.20-00001R`）
- 状态：已归档
- 原位置锚点：整文件归档（位于 `item_reviewer_menu.xml` 与 `view_reviewer_menu.xml` 同目录）
- 删除原因：工具栏自定义页改为三列固定列头后，原单列表分类头布局全仓零引用（已全仓 git grep 核验）。
- 原文字节数：1060 B

```xml
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools"
    android:layout_width="match_parent"
    android:layout_height="wrap_content"
    android:paddingStart="?android:attr/listPreferredItemPaddingStart"
    android:paddingEnd="?android:attr/listPreferredItemPaddingEnd"
    android:orientation="horizontal"
    android:baselineAligned="false"
    android:layout_marginTop="16dp"
    android:padding="8dp"
    tools:context=".preferences.reviewer.ReviewerMenuSettingsAdapter$DisplayTypeViewHolder">

    <com.google.android.material.textview.MaterialTextView
        android:id="@+id/title"
        android:layout_width="match_parent"
        android:layout_height="wrap_content"
        android:layout_gravity="start"
        android:textAlignment="viewStart"
        android:textAppearance="@style/TextAppearance.AppCompat.Body2"
        android:textColor="?attr/preferenceCategoryTitleTextColor"
        tools:text="Menu only"/>

</LinearLayout>
```
