# 姜易记账 · JsEasyCount

本地优先的 Android 记账 App：账目只存在手机里，一句话就能记一笔。

- 应用名：中文「姜易记账」/ 英文 `JsEasyCount`
- 包名：`com.jseasycount`　版本：**1.5.0**（versionCode 7）
- 开发者：Noname Jiang　许可证：MIT
- 仓库：https://github.com/noname-jiang/JsEasyCount
- 下载：https://github.com/noname-jiang/JsEasyCount/releases/latest
- 技术栈：Java 17、AppCompat（不依赖 Material）、Room、LiveData、自绘 Canvas 图表
- 构建：AGP 9.4.0 / Gradle 9.6.0；minSdk 26 / target 37 / compileSdk 37
- 签名包：**1,184,877 字节（约 1.2 MB）**

## 一句话记账

这是本 App 最主要的特点：不用翻分类、不用点加号，**打一句话就成一条流水**。

首页右下角闪光按钮 → 输入「今天午饭花了 20 现金」→ 自动拆出金额、收支方向、日期、分类、账户，生成一条待确认的草稿；原句作为备注保存，任何一个字段都能改完再存。

解析有两种模式，在「设置 → 其他 → 智能记账」切换：

- **在线模型**（默认）：走自己填的 OpenAI 兼容接口，理解能力更强，能处理口语化长句。
- **本地规则解析**：完全在本机跑，不联网、不上传、不需要下载任何模型，只认「金额 + 时间 + 分类 + 账户 + 备注」这类记账句式。

英文界面下叫 *Quick record*，入口、逻辑、文案与中文一致。

<img src="shots/09_quick.png" width="300" alt="一句话记账">

## 功能

| 模块 | 说明 |
| --- | --- |
| 记账 | 类型、金额（支持 `12+3.5` 这类算式）、分类网格（默认 10 个支出父分类 / 5 个收入父分类，各带子分类）、账户、标签、时间精确到秒 |
| 明细 | 按日分组、日小计、月汇总卡、预算进度、搜索、筛选、多选批量删除、点击进详情 |
| 分析 | 月 / 年 / 全部 / 自定义周期，支出收入结余切换，分类占比环图 + 趋势柱图 |
| AI 助手 | 底部第 3 个 Tab；OpenAI 兼容对话，可调用工具查汇总、查流水、记账、建分类标签、查改预算；标题栏显示「在线模型 / 本地规则」 |
| 预算 | 总预算按周期滚动，首页显示进度与结余 |
| 组织 | 账本、账户（现金 / 银行卡 / 信用卡…）、两级分类、标签，均可增删改排序 |
| 数据 | 本地备份与恢复、定时备份、CSV 导入导出 |
| 外观 | 深色 / 浅色 / 跟随系统、四档字号、中英双语 |

## 预设分类

首次启动写入两级分类，父分类末尾统一带子分类「其他」：

- **支出（10）**：餐饮、购物、娱乐（旅游置首）、交通、居家、医疗、人情、学习、通讯、其他
- **收入（5）**：工资、奖金、礼金、投资、其他

预设项带 `seedKey`，切语言时名称跟着变（Dining / Cash / Daily ledger）；用户自建的分类不翻译。

## 截图

深色 · 简体中文（首页、一句话记账、记一笔、分析、AI 助手、智能记账、设置、数据管理、分类、关于）：

<table>
<tr>
<td><img src="shots/01_home.png" width="180"></td>
<td><img src="shots/09_quick.png" width="180"></td>
<td><img src="shots/10_record.png" width="180"></td>
<td><img src="shots/02_insights.png" width="180"></td>
</tr>
<tr>
<td><img src="shots/03_ai.png" width="180"></td>
<td><img src="shots/05_ai_settings.png" width="180"></td>
<td><img src="shots/04_settings.png" width="180"></td>
<td><img src="shots/06_data.png" width="180"></td>
</tr>
<tr>
<td><img src="shots/07_categories.png" width="180"></td>
<td><img src="shots/08_about.png" width="180"></td>
<td></td>
<td></td>
</tr>
</table>

浅色 · English：

<img src="shots/11_home_en_light.png" width="260" alt="Home (light, English)">

## 代码结构

`app/src/main/java/com/jseasycount/`

```
ai/       AiClient · AiTools · AiAgent · AiConfig · LocalAgent · LocalQuickParser · QuickRecordService
data/     entity · dao · repo · db · model（查询结果行）
domain/   Money · AmountExpression · Period · Currencies · AccountTypes
export/   FullBackup · CsvWriter · PeriodicBackup
importx/  CsvParser
ui/       home · record · insights · ai · search · settings · data · category · tag · account · currency · ledger · widget
util/     Prefs · Dates · L10n · AppExecutors
```

依赖只有五项：appcompat、recyclerview、lifecycle（livedata / viewmodel）、room；测试用 junit。

样式收口在 `res/values/`：`colors.xml`（画布 / 文字 / 品牌 / 收支四组）、`dimens.xml`（间距阶梯、页面边距、44dp 触控）、`styles.xml`（标题层级、通用列表行 `Widget.Js.Row`、顶栏、空态）。页面布局只引用这些令牌，不重复写 dp 与字号。

预设分类、账户、账本带 `seedKey`（值等于文案资源名，如 `cat_dining`），每次启动按当前语言同步名称，因此同一份数据在中英文界面下各显示各的文案；用户自建项 `seedKey` 为空，永不被翻译。

## 构建

```bash
./gradlew :app:assembleDebug          # 调试包
./gradlew :app:assembleRelease        # 签名包（读取 keystore.properties）
./gradlew :app:testDebugUnitTest      # 48 个 JVM 单测
./gradlew :app:lintRelease            # 静态检查
```

## 验证

每次发包前的最小回归（真机 1216×2640 / 560dpi，深色 + 简体中文，再切一次 English）：

1. 首页：切月份；长按进多选，勾 3 条标题显示「3 selected」，取消到 0 条自动退出。
2. 一句话记账：输入「今天午饭花了 20 现金」，取出金额 20 / 现金 / 今天，原句存为备注。
3. 本地规则解析开着、飞行模式下同一句话仍能出草稿。
4. 搜索：关键词 280ms 防抖；筛选选「支出」后结果金额全为负，返回首页状态不变。
5. 数据：导入 2000 行 CSV，日分组与小计正确，账户余额与 CSV 汇总一致。
6. 外观：深色下箭头与分隔线可见；字号 1.30 时分析页轴标签随 sp 放大；切 English 后设置页、AI 报错、空态无中文残留，预设分类/账户/账本**立即**变成 Dining / Cash / Daily ledger（无需重启，切回中文同样即时）。

- 单测 48 项：`Money 9 / AmountExpression 7 / Period 10 / Currencies 9 / CsvParser 13`，命令 `./gradlew :app:testDebugUnitTest`。
- lint 基线 67 项、0 error。其中 `ContentDescription ×12`（`contentDescription` 写在样式里，lint 不解析样式）、`PluralsCandidate ×20`（多数是百分比、时间的误报）、`SetTextI18n ×7`、`RtlSymmetry`、`UselessParent` 等已判定不必处理，动手前先确认为新问题。
- 已知限制：筛选面板无下滑关闭手势（点遮罩、返回键、Apply/Reset 仍可关）；本地规则解析是确定性规则引擎，不加载任何模型权重。

## 开发术语表（中英对照）

给人和 AI 共用同一套叫法：**英文贴近代码里的标识符**，方便按名字检索；中文是英文的映射，AI 用中文检索不到时，用这张表换成英文再搜。

| 中文 | English | 代码里的位置 |
| --- | --- | --- |
| 账本 | Ledger | `Ledger` · `LedgerRepository` · `LedgerManageActivity` |
| 流水 / 交易 | Transaction | `TransactionEntity` · `TransactionRepository` · `TransactionDao` |
| 分类 / 子分类 | Category / Subcategory | `Category` · `CategoryRepository` · `CategoryGridAdapter` |
| 账户 | Account | `Account` · `AccountRepository` · `AccountManageActivity` |
| 标签 | Tag | `Tag` · `TagRepository` · `TagManageActivity` · `TagDetailActivity` |
| 预算 | Budget | `Budget` · `BudgetRepository` · `BudgetStripView` |
| 币种 | Currency | `Currency` · `Currencies` · `CurrencyRepository` |
| 周期 | Period | `Period` · `HomeQuery` |
| 金额 / 分 | Money / cents | `Money`（一律以分为单位存 `long`） |
| 算式输入 | Amount expression | `AmountExpression` |
| 一句话记账 | Quick record | `QuickRecordService` · `QuickRecordDialog` · `QuickRecordActivity` |
| 本地规则解析 | Local rule parsing | `LocalQuickParser` · `OfflineParsePanel` |
| 在线模型 | Online model | `AiClient` · `AiConfig` |
| AI 助手 | AI assistant | `AssistantFragment` · `AiAgent` · `AiTools` |
| 明细 / 流水列表 | Records | `HomeFragment` · `JournalAdapter` |
| 汇总 | Summary | `SummaryRow` · `HomeViewModel` |
| 分析 | Insights | `InsightsFragment` · `InsightsData` |
| 筛选面板 | Filter sheet | `FilterSheet` · `HomeQuery` |
| 多选态 | Selection mode | `JournalAdapter`（`setSelectionMode`） |
| 数据管理 | Data management | `DataManagementActivity` · `FullBackup` |
| CSV 导入导出 | CSV import / export | `CsvParser` · `CsvWriter` · `ImportActivity` |
| 定时备份 | Periodic backup | `PeriodicBackup` · `BackupAlarmReceiver` |
| 外观设置 | Appearance | `AppearanceActivity` · `Prefs` |
| 通用控件 | UI kit | `UiKit`（row / column / title / body / dp） |
| 顶部栏 | Top bar | `Widget.Js.TopBar`（样式） |
| 胶囊导航 | Pill nav bar | `PillNavBar` |
| 环图 / 柱图 | Donut / bar chart | `DonutChartView` · `BarChartView` |
| 文案 / 多语言 | Strings / L10n | `L10n` · `values/strings.xml` · `values-zh/strings.xml` |

## 许可

MIT License，见 `LICENSE`。
