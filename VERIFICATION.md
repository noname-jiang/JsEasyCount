# 验证基线

本文件只保留「怎么验、验到哪」的当前有效信息。逐批开发流水已移除，历史细节看 `git log`。

## 1. 构建环境

| 项 | 值 |
| --- | --- |
| JDK | Android Studio 自带 JBR（Java 17） |
| Gradle / AGP | 9.6.0 / 9.4.0 |
| SDK | compileSdk 37 / targetSdk 37 / minSdk 26 |
| 签名 | `keystore.properties` + `keystore/jseasy-release.jks`，debug 与 release 同一证书 |

```powershell
$env:JAVA_HOME = "D:\Program Files\Android Studio\jbr"
& E:\Gitworkspace\JsEasyCount\gradlew.bat -p E:\Gitworkspace\JsEasyCount :app:assembleDebug :app:testDebugUnitTest --console=plain
```

Release 包与 lint：

```powershell
& .\gradlew.bat -p . :app:assembleRelease :app:lintRelease
# 产物：app/build/outputs/apk/release/app-release.apk
# 报告：app/build/reports/lint-results-release.xml
```

## 2. 单元测试（JVM，48 项）

`app/src/test/java/com/jseasycount/`

| 用例类 | 数量 | 覆盖 |
| --- | --- | --- |
| MoneyTest | 9 | 分/元换算、四舍五入、格式化、负数 |
| AmountExpressionTest | 7 | 金额键盘求值（含除零、连续运算） |
| PeriodTest | 10 | 账期起止、月起始日不为 1、跨月跨年 |
| CurrenciesTest | 9 | 币种符号、小数位、未知币种回退 |
| CsvParserTest | 13 | 表头识别、引号/逗号转义、非法行、GBK 解码 |

`CsvParser` 只在解析失败时调用 `L10n.s()`，因此单测不依赖 Android 运行时；`MoneyTest` 在 `@Before` 固定 `Locale.US`。

## 3. 包体与 lint 基线

| 指标 | 当前值 |
| --- | --- |
| Release APK | 1,188,425 字节（关 v1 签名 + 只保留 zh/en 资源 + 移除 Material 依赖，较重构前减少 64.9%） |
| resources.arsc | 607,724 字节 |
| META-INF | 11,364 字节 |
| lint（release） | 92 项，无 error |

已确认不必处理的 lint 项：

- `ContentDescription`：12 处返回键统一用 `Widget.Js.TopBar.Back`，`contentDescription` 写在样式里，lint 不解析样式，TalkBack 实际可读。
- `RtlSymmetry` / `UselessParent` / `DisableBaselineAlignment`：只影响 RTL 或层级噪音，改动需重验弹窗，收益低于风险。
- `NotifyDataSetChanged`：记账列表已改局部刷新，剩余出现在整体替换数据（`submit`）与分类网格（不超过 40 项）处，属合理用法。

## 4. 冒烟路径（模拟器 emulator-5554 / 1216x2640 / density 480）

1. 首页：切换月份；长按进入多选，勾选 3 条后标题显示「3 selected」，取消到 0 条自动退出多选。
2. 搜索页：输入关键词（280ms 防抖）；打开筛选面板选「支出」，结果金额全为负；返回首页状态不变。
3. 数据管理：导入 `/sdcard/Download/import2000.csv`（2000 行），提示「Imported 2000 records」，首页日期分组与日小计正确。
4. 账户页：导入后「钱包」余额与 CSV 汇总一致（1,702,589.00）。
5. 外观：深色模式下箭头与分隔线可见；系统字号 1.30 下分析页坐标轴文字随 sp 放大。
6. 中英文：系统语言切英文，设置页、AI 报错、空态文案无中文残留（种子分类名属用户数据，不随语言变化）。

## 5. 已知未做

- Material 依赖（`com.google.android.material`）未替换，仍是 arsc 与 dex 的最大单一来源。
- `values` 里仍有 `PluralsCandidate`（英文单复数）与少量 `HardcodedText`。
- 三份零引用文件待手工删除：`res/drawable/bg_danger.xml`、`res/drawable/ic_calendar.xml`、`assets/seed_categories.tsv`。