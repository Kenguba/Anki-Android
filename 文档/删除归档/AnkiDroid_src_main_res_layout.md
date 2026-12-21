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
## `fragment_my_account.xml`

- 日期：2026-12-21
- 基线版本：`94b045f`（`26.12.21-00003R`）
- 状态：已归档
- 原位置锚点：位于 `MyAccountLayout` 起始标签之后、`login_logo` `ImageView` 之前
- 删除原因：历史注释掉的占位 `sign_in` 文本与 TODO 死代码，运行零加载、全仓零引用。
- 原文字节数：739 B

```xml
                <!-- TODO JS choose a standardized padding to use here -->

                <!--<com.ichi2.ui.FixedTextView-->
                <!--android:id="@+id/sign_in"-->
                <!--android:layout_width="fill_parent"-->
                <!--android:layout_height="wrap_content"-->
                <!--android:text="Sign in"-->
                <!--android:gravity="center"-->
                <!--android:textSize="@dimen/md_title_textsize"-->
                <!--android:textColor="?android:textColorPrimary"-->
                <!--android:layout_gravity="center"-->
                <!--android:layout_margin="@dimen/content_vertical_padding"/>-->
                <!--&lt;!&ndash; TODO JS - move into strings.xml &ndash;&gt;-->
```

### `no_account_not_affiliated` 及冗余水平包装容器（id506）

- 日期：2026-12-22
- 基线版本：`a15e6b8`
- 状态：已归档
- 原位置锚点：位于登录卡片外层 `LinearLayout` 结束标签之后、底部按钮行（含 `sign_up_button`）之前
- 删除原因：AnkiWeb 非关联说明移入点击 `AnkiWeb` 弹出的说明弹窗，原 `no_account_not_affiliated` 视图及单用途水平 `LinearLayout` 包装容器多余；全仓 `git grep` 核验 `R.id.no_account_not_affiliated` 零引用。
- 原文字节数：1176 B

```xml
                <LinearLayout
                    android:layout_width="match_parent"
                    android:layout_height="wrap_content"
                    android:layout_marginTop="12dp"
                    android:gravity="center">
                    <com.ichi2.ui.FixedTextView
                        android:id="@+id/no_account_text"
                        android:layout_width="wrap_content"
                        android:layout_height="wrap_content"
                        android:text="@string/sign_up_description"
                        android:textColor="?attr/colorOnSurfaceVariant"
                        android:textSize="11sp" />
                    <com.ichi2.ui.FixedTextView
                        android:id="@+id/no_account_not_affiliated"
                        android:layout_width="wrap_content"
                        android:layout_height="wrap_content"
                        android:layout_marginStart="4dp"
                        android:text="@string/sign_up_not_affiliated"
                        android:textColor="?attr/colorOnSurfaceVariant"
                        android:textSize="11sp" />
                </LinearLayout>
```
