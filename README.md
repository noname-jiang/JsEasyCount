# 姜易记账 · JsEasyCount

本地优先的 Android 记账 App：账目只存在手机里，一句话就能记一笔。

- 应用名：中文「姜易记账」/ 英文 `JsEasyCount`
- 包名：`com.jseasycount`　版本：**1.6.8**（versionCode 14）
- 开发者：Noname Jiang　许可证：MIT
- 仓库：https://github.com/noname-jiang/JsEasyCount
- 下载：https://github.com/noname-jiang/JsEasyCount/releases/latest
- 技术栈：Java 17、AppCompat（不依赖 Material）、Room、LiveData、自绘 Canvas 图表
- 构建：AGP 9.4.0 / Gradle 9.6.0；minSdk 26 / target 37 / compileSdk 37
- 签名包：**1,093,063 字节（约 1.04 MB）**（主包不含任何识别模型，R8 全量优化 + 混淆）

## 一句话记账

这是本 App 最主要的特点：不用翻分类、不用点加号，**打一句话就成一条流水**。

首页右下角闪光按钮（或桌面长按「一句话记账」快捷方式）→ 输入「今天午饭花了 20 现金」→ 边输入边实时自动解析出金额、收支方向、日期、分类、账户，用一排可点的胶囊展示；点「记账」即保存并落库，原句作为备注保存。

- **实时解析优先**：输入停顿 700ms 自动发起解析（至少 2 个字符），结果直接更新到胶囊；已解析好再点「记账」直接保存，不再发请求。
- **后台解析是补充，不阻塞前台**：实时解析还没回来就点「记账」，弹窗立刻收起，这一轮解析结果回来自动交给 `RecordRunner` 在后台落库并发通知（不重复请求模型），前台该退就退、该继续用就继续用。
- **手动直达**：在弹窗里点任意胶囊改过金额 / 账本 / 分类 / 日期 / 时间后，点「记账」按手填内容直接保存，实时解析结果不再覆盖手填内容；改过标签则保留标签。
- **解析失败点通知补全**：后台解析没听出金额、没听懂或接口报错时，通知原地换成「没记上，点此手动补全 / 失败原因」；点通知拉起同一个弹窗并带回原文，补全后点「记账」直接保存（不再走模型）。

解析有四种识别方式，在「设置 → 智能记账」第一张卡里用四个胶囊切换：

- **只用在线**（默认）：走自己填的 OpenAI 兼容接口，理解能力更强，能处理口语化长句。
- **只用本地**：完全在本机跑，不联网、不上传、不需要下载任何模型，只认「金额 + 时间 + 分类 + 账户 + 备注」这类记账句式。
- **本地优先**：先在本机按规则解析，接不住再交给在线模型，成不成都给同一张草稿，不再额外弹一句解释。
- **在线优先**：先走在线模型，没网或请求失败时退回本机规则，飞行模式下照样能记。

英文界面下叫 *Quick record*，入口、逻辑、文案与中文一致。

<img src="shots/09_quick.png" width="300" alt="一句话记账">

## 图片记账

明细页底部一排三个等大按钮：**图片记账**（相册选图）、**一句话记账**（闪光）、**记一笔**（加号）。选一张账单截图后不弹进度窗也不弹确认卡：后台直接识别并落库，进度与结果统一走系统通知；失败时点通知回来补全，弹窗顶部带原图缩略图方便对照。

- **记账即通知**：所有记账成功提示都是同一条系统通知，标题「已记账」，正文是 `金额 · 父分类-子分类 · 日期时间 · 账本`，比如 `-¥1.00 · 餐饮-午餐 · 2025年12月15日 01:33 · 日常账本`；点通知回明细页。四条记账路径（记一笔、一句话、图片选图、图片分享）统一用通知，不会「有的看得见、有的看不见」。
- **统一进度通知**：一句话解析与图片识别共用同一条「记账解析中」通知（`NOTIFY_ID 3201`，不可划掉、不出声）；结束后原地换成「已记账」或失败通知，通知栏里始终只有一条。
- **失败点通知补全**：没认出图、没找到金额、接口报错时，通知换成「图片没记上，点此补全 / 失败原因」；点通知拉起的弹窗顶部显示当时那张图（缩略图），金额 / 分类 / 账本 / 标签 / 时间照常可改，补全后点「记账」直接保存。失败通知不受「记账通知」开关影响，免得失败信息石沉大海。
- **分享即记账**：在相册或微信里把账单截图「分享」给姜易记账，解析全程在后台，**不留任何窗口**、也不进最近任务，前台还停在原来那个 App；识别完直接落库，进度与结果只由通知回报（`记账解析中 / 正在识别截图…` → 上面的「已记账」那条），失败同样点通知带图补全。
- **图片不落盘**：选中的图在内存里长边压到 1280、JPEG 质量 80（超过 700 KB 再压一档），解码后立即 `recycle`；成功路径全程不写缓存，识别完除了解析结果什么都不留。两个例外：① 分享给的读权限绑在任务上，任务一移除就失效，所以关闭页面前会把图整份读进私有缓存（`cache/share_bill`，下次分享覆盖）；② 识别失败时为了点通知回来能对照原图，会把压缩后的 JPEG 写到 `cache/pending_bill.jpg`，弹窗收起（保存成功或取消）即删除，下次失败覆盖。
- **失败上下文可跨进程**：待补全的原文、失败草稿与失败原因存在独立的 `record_fix` prefs（不进 `jseasy_prefs`、不随全量备份走），系统回收进程后再点通知也能正常带上下文打开弹窗。
- **只走在线**：本地 OCR 已下线（资源包方案识别效果不稳定，还得让用户多装一个 APK），图片记账统一交给在线多模态模型；「只用本地」这一档会直接说清不支持识图，不会偷偷联网。
- **能力前置判断**：设置页「测试」会顺手用运行时画的一张探针图（不打包图片）确认模型识不识图；结论落库，换模型/地址自动失效。已知不支持识图时，图片记账直接提示「需要在线多模态模型」，不白传图、不白等超时。
- **在线请求**：OpenAI 兼容接口，默认关闭思考（`enable_thinking` → `reasoning_effort` → 不带思考字段三级降级），实测单步约 1.5 秒。

## 识别方式：本地规则与在线模型并存

两者各有取舍，所以不做「一个开关 + 一个兜底」，而是四个并列的档位，在「设置 → 智能记账」第一张卡里选：

| 档位 | 一句话记账 / AI 对话 | 图片记账 |
| --- | --- | --- |
| 只用本地 | 只在本机按规则解析，零请求、零上传 | 直接提示不支持（本地没有识图能力） |
| 只用在线 | 全部走配置的接口 | 走在线多模态模型 |
| 本地优先 | 先本地，接不住转在线 | 直接用在线模型 |
| 在线优先 | 先在线，没网或失败退回本地规则 | 仍需联网，无本地兜底 |

- 档位只存一个 `int`（`AiMode`），老用户原来那个「本地规则解析」布尔开关在首次读取时自动迁移：开着 → 只用本地，关着 → 只用在线，迁移后删旧键。
- 「只用本地」时「在线模型」整块置灰并禁止编辑（这一档不会发在线请求），配置本身保留，切回其它档立刻恢复；`本地优先` 不强制要求填 Key，没 Key 也能记账。
- 换挡静默：本地接不住转在线、在线失败退回本地，都不弹「已改用哪条路」的提示——档位是用户自己选的，结果出来就说明成了；四档的实际差别写在档位说明那一行里。
- 附件（图片 / 文本文件）只有在线模型能吃：带附件时直接压到在线，「只用本地」这一档会先拦一句。
- 「测试」一次验两件事：文本通不通、看不看得懂图（探针图运行时生成，不占包体）。结果分段着色（成功绿、不支持红）并落库，回页面照样显示「此为历史测试结果，可重新测试」；地址或模型换了会标「模型已更换」，旧结论不再拿来拦功能。

## 功能

| 模块 | 说明 |
| --- | --- |
| 记账 | 类型、金额（支持 `12+3.5` 这类算式）、账户、标签、时间精确到秒；金额行最左是币种（与金额同色、垂直居中），点一下换币种；纯数字时金额下面不再重复一遍小字，只有算式结果（`= ¥8.00`）和非法输入才补一行；备注下方一行显示已选分类（未选时提示「请选择分类，二次点击选择子分类」），分类网格（默认 10 个支出父分类 / 5 个收入父分类，各带子分类）占两行高度、超出才在网格内滚动；数字键盘是 4×5 网格，底行「再记 / 保存 / 等号」（保存占两格）——等号把算式结果落成金额，再记保存后原地清空接着记下一笔；编辑已有流水时金额区带出原金额（按数字重输、按退格删一位）；页面不再整页滚动；另有图片记账与分享图片自动记账 |
| 明细 | 按日分组、日小计、月汇总卡、预算进度、搜索、筛选、多选批量删除、点击进详情；每行大字是分类（父分类-子分类，无子分类时只显示父分类），小字是备注 |
| 分析 | 月 / 年 / 全部 / 自定义周期，支出收入结余切换，分类占比环图 + 趋势柱图 |
| AI 助手 | 底部第 3 个 Tab；OpenAI 兼容对话，可调用工具查汇总、查流水、记账、建分类标签、查改预算；标题栏显示「在线模型 / 本地规则」；输入框左侧「+」可附带一张图或一个文本文件随消息发送（图片转 data URL、文本读成字符串，直接从 Uri 读，不写缓存、不留副本，「清空对话」后什么都不剩） |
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
app/src/main/java/com/jseasycount/
ai/       AiClient · AiTools · AiAgent · AiConfig · AiMode · AiChatService
          LocalAgent · LocalQuickParser · QuickRecordService · BillImage
data/     entity · dao · repo · db · model（查询结果行）
domain/   Money · AmountExpression · Period · Currencies · AccountTypes
export/   FullBackup · CsvWriter · PeriodicBackup
importx/  CsvParser
ui/       home · record · insights · ai · search · settings · data · category · tag · account · currency · ledger · widget
util/     Prefs · Dates · L10n · AppExecutors
```

单模块工程：本地 OCR 与资源包方案在 1.6.1 整体下线（`ocrpack` 模块、AIDL、同签名权限、包可见性声明一并删除），主包不再有第二个进程，也没有任何识别模型或 `.so`。

依赖只有五项：appcompat、recyclerview、lifecycle（livedata / viewmodel）、room；测试用 junit。

体积与速度：release 走 R8 全量优化，`optimization.packageScope` 里带上 `com.jseasycount.**`，应用代码本身也参与裁剪与改名；`packaging.resources.excludes` 去掉编译期元数据（`META-INF/*.kotlin_module`、`kotlin/**` 的 builtins）；`localeFilters` 只留 en / zh，签名只开 v2/v3 省掉 v1 清单。崩溃日志用 `app/build/outputs/mapping/release/mapping.txt` 反混淆。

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
2. 一句话记账：输入「今天午饭花了 20 现金」点「记账」，弹窗立刻收起回到桌面/原页面，通知栏出现「记账解析中 / 正在解析…」随后原地换成「已记账」，进入明细能看到这一条、原句存为备注；断网或输入「Hello」这类没金额的句子，失败通知点一下弹出带回原文的补全窗，手填金额与分类后点「记账」保存。
3. 识别方式切到「本地优先」+ 飞行模式：同一句话仍能出草稿，不提示在线失败。
4. 搜索：关键词 280ms 防抖；筛选选「支出」后结果金额全为负，返回首页状态不变。
5. 数据：导入 2000 行 CSV，日分组与小计正确，账户余额与 CSV 汇总一致。
6. 外观：深色下箭头与分隔线可见；字号 1.30 时分析页轴标签随 sp 放大；切 English 后设置页、AI 报错、空态无中文残留，预设分类/账户/账本**立即**变成 Dining / Cash / Daily ledger（无需重启，切回中文同样即时）。
7. 图片记账（在线）：明细页图片按钮选账单截图，前台不弹任何进度窗，通知栏「记账解析中 / 正在识别截图…」→「已记账 / -¥77.77 · 购物-日用品 · 2025年12月15日 00:58 · 日常账本」；在相册里把同一张图分享给 App，前台始终停在相册、无任何窗口，随后通知栏出现同样的「已记账」。识别失败（如非账单图）点失败通知弹出带原图缩略图的补全窗。设置 → 通知管理里「记账通知」关掉后成功/进度通知不再弹，账照记；失败通知仍会弹。
8. 四档回归：切「只用在线」断网记一句话应报错；切「在线优先」断网同一句应静默退回本地规则并照常出草稿；切「只用本地」点图片记账应提示不支持、不发请求；重启后四档选择保持，老版本升级上来的布尔开关按「开 → 只用本地、关 → 只用在线」迁移。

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
| 后台记账 | Record runner | `RecordRunner`（一句话与图片共用的解析 → 落库执行器） |
| 待补全上下文 | Pending fix | `RecordFix`（失败后的原文 / 草稿 / 原图缓存，通知点开手动补全） |
| 图片记账 | Image record | `BillImageRecord` · `BillImage` · `QuickRecordService.parseImage` |
| 记账通知 | Entry notification | `RecordNotify`（渠道 `record`，进度 / 成功 / 失败共用 `NOTIFY_ID 3201`） · `RecordNotice`（统一文案） |
| 通知管理 | Notification settings | `NotifySettingsActivity` |
| 识别方式 | Recognition mode | `AiMode`（LOCAL_ONLY / ONLINE_ONLY / LOCAL_FIRST / ONLINE_FIRST） · `AiModePanel` |
| 本地规则 | Local rules | `LocalQuickParser` · `LocalAgent` |
| 在线模型 | Online model | `AiClient` · `AiConfig` · `AiChatService` |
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

## 更新日志

**1.6.8**

- 修复 1.6.6 / 1.6.7 误删的一句话实时解析：恢复边输入边自动解析（700ms 防抖、至少 2 个字符），结果立刻更新到胶囊；已解析好点「记账」直接保存。
- 后台解析回到「实时解析的补充」定位：实时解析还没回来时点「记账」，弹窗立即收起，这一轮在途解析结果回来自动交给 `RecordRunner.adoptText` 在后台落库并发通知，不在弹窗里等待也不重复请求模型；实时解析结果回来时若弹窗已收起则按后台链路收尾（失败仍可点通知补全）。
- 手动编辑优先：点过金额 / 账本 / 分类 / 日期 / 时间后，实时解析结果不再覆盖手填内容，点「记账」直接按手填内容保存；手动选过的标签在输入变化时保留。

**1.6.7**

- 正式发布后台记账与通知补全链路（包含 1.6.6 全部改动）：一句话记账点「记账」即收起弹窗去后台解析并落库，图片记账选图后不再弹进度窗与确认卡；一句话与图片共用同一条「记账解析中」通知，结束后原地换成「已记账」或可点击的失败通知。
- 解析失败点通知手动补全：一句话带回原文，图片记账在弹窗顶部显示原图缩略图，补全后点「记账」直接保存；取消或保存后清理上下文与缓存图。
- 代码收口：`RecordRunner` 统一两条后台链路，`RecordNotify` 共用结果通知构造，`QuickRecordActivity` 的 `onCreate` / `onNewIntent` 共用 `dispatch`，`BillImageRecord` 合并为单一入口 `record`，`RecordFix` 改用对象序列化落盘。

**1.6.6**

- 记账进度统一改走系统通知，不再阻塞前台：一句话记账点「记账」后弹窗立即收起，图片记账选图后也不再弹不可取消的「正在识别截图…」进度窗，两条路径都把解析与落库交给后台的 `RecordRunner`，界面回到桌面或原来的页面。
- 新增统一进度通知「记账解析中」：一句话与图片（应用内选图、分享进来）共用 `RecordNotify.progress`，仍是同一个渠道与 `NOTIFY_ID 3201`，进度那条不可划掉、不出声，结束后原地替换成「已记账」或失败通知，通知栏不堆条。
- 一句话记账去掉输入时的自动预解析与「记账等解析」挂起逻辑：弹窗只负责输入，点「记账」直接后台解析并落库；另保留手动直达——在弹窗里点任意胶囊改过字段后就切到手动模式，点「记账」按手填内容直接保存，不再发解析请求。
- 解析失败可点击补全：新增 `RecordFix` 保存失败上下文（一句话原文、已识别到的部分草稿、失败原因；独立 `record_fix` prefs，不随备份走）。失败通知换成「没记上，点此手动补全 / 图片没记上，点此补全」，点一下拉起 `QuickRecordActivity` 的补全弹窗：一句话带回原文可改，图片记账**顶部显示当时那张原图的缩略图**，金额 / 账本 / 分类 / 标签 / 日期 / 时间都能改，点「记账」直接保存；取消或保存后清理上下文与缓存图。失败通知不受「记账通知」开关影响，避免后台失败完全无感。
- 图片记账成功路径也改为直接落库（与分享记账对齐），不再弹出确认卡；失败时为了回来能对照原图，才把压缩后的 JPEG 写到 `cache/pending_bill.jpg`，弹窗收起即删除，成功路径仍然不落盘。
- `QuickRecordActivity` 兼容同一入口页连续收到不同 intent（快捷方式 ↔ 失败通知）：`onNewIntent` 会静默收掉旧弹窗再按新 intent 弹对应内容，不叠两层，也不会误清新上下文。
- 通知管理页说明同步：关掉「记账通知」后成功 / 进度不再提示，但解析失败需要手动补全的提醒仍会弹出。
- 代码收口：`RecordRunner` 用 `Kind` 统一一句话与图片两条链路的解析 / 校验 / 落库 / 通知流程；`RecordNotify` 成功、失败、测试通知共用同一套结果构造；`QuickRecordActivity` 的 `onCreate` 与 `onNewIntent` 共用 `dispatch`；`BillImageRecord.edit/autoSave` 合并为 `record`；`RecordFix` 改用序列化（`Draft implements Serializable`）落盘，删掉手写 JSON 往返；补全弹窗的保存与清理逻辑合并复用。

**1.6.5**

- 所有「记账成功」提示从 Toast 换成系统通知：记一笔、一句话记账、图片确认、分享图片四条路径共用 `RecordNotify` 与 `RecordNotice`，标题「已记账」，正文 `金额 · 父分类-子分类 · 日期时间 · 账本`（例如 `-¥1.00 · 餐饮-午餐 · 2025年12月15日 01:33 · 日常账本`），点一下回明细页。父分类名由 `Category.parentId` 现查一次，账本名沿用保存时的那个，不额外拖慢落库。分享失败仍是通知，标题换成「图片记账」，免得误以为账已经记上。
- 明细页每行改为「分类优先」：大字显示 `父分类-子分类`（没有子分类时只显示父分类），小字显示备注；父分类名由 `TransactionDao` 自连接一次带出，不额外查库。
- 记一笔页重排：缩短金额与备注的间距；币种从底部胶囊移到金额行最左，点一下换币种；备注下方新增分类行，未选时提示「请选择分类，二次点击选择子分类」，选中后以正文色加粗显示 `父分类-子分类`（字号同底部胶囊）。
- 记一笔页不再整页滚动：上半部分固定，只有分类网格限高两行、超出时在网格内部滚动。
- 编辑已有流水时金额区带出原金额：按数字重输、按退格删一位，没动金额保存即沿用原值。
- 金额行收口：币种提到 15sp 并与金额同色、垂直居中，按下不再有水波纹（换币种的反馈由弹窗自己给出）；纯数字时不再在金额下面重复一遍小字，只有算式结果（`= ¥8.00`）与非法输入才补一行，且该行平时不占高度。
- 数字键盘改成 4×5 网格：原来底部那条通栏「保存」去掉，第 5 行改为「再记（1 格）/ 保存（2 格）/ =（1 格）」，五行同高、同间距、同圆角；保存保留品牌色底与粗体，作为主按钮的区分。等号把当前算式算成金额落进金额区，还能接着按运算符；再记存完留在本页，清空金额、备注、分类、标签与时间，账户和账本沿用。
- 分享图片记账改成纯后台：原来分享后会浮一张「正在识别截图…」的小卡，现在 `ShareImageActivity` 拿完图就 `finishAndRemoveTask`，不留窗口也不进最近任务，前台始终停在相册或聊天里。
- 分享结果改用系统通知：新增「记账通知」渠道与 `POST_NOTIFICATIONS` 权限，解析中挂一条进度，结束后原地换成「已记账」或失败原因，点一下回明细页——后台 Toast 会被系统直接丢掉（真机日志里就是 `Suppressing toast`），所以必须换成通知。
- 分享的图先落私有缓存再解析：分享给的读权限绑在任务上，任务移除后就失效，后台线程再读 `content://` 只会拿到「这张图打不开」。
- 设置页改成单行：账本当前名、币种说明、智能记账说明、关于的版本号、支持我的一句话全部去掉，只剩标题与箭头；同名说明已经写进各自页面，列表再挂一遍只是噪音。
- 「关于 姜易记账」换成自定义紧凑弹窗：应用名 + `版本 1.6.5（11）` 一行（版本号与构建号都取自安装包），下面开发者 / 许可证 / 隐私各一行，底部一个按钮；原来那段技术栈介绍删掉，`about_message`、`support_sub`、`currency_manage_sub`、`ai_smart_record_sub` 四条文案随之删除。
- 设置 → 其他新增「通知管理」：一行看系统通知是否开启（关着点进去就是系统的应用通知设置），一行「记账通知」开关（关掉后照常记账，只是不弹通知），再加一个「发一条测试通知」当场验证横幅。开关用 `SwitchCompat`，不用对勾；整行和开关都能拨，值存在 `Prefs.KEY_NOTIFY_RECORD`。
- 通知渠道收口：1.6.2 测试期的 `image_record` 渠道与 `ImageRecordNotify` 一起删掉，统一到 `RecordNotify`（渠道 `record`、`NOTIFY_ID 3201`，进度与结果原地替换不堆通知）；升级后启动时顺手删掉那条旧渠道，系统设置里不会留死项。
- 冗余清理：`quick_record_toast_done`、`image_record_notify_*`、`notify_image_record` 三条废弃文案与旧开关一起删除，`RecordNotice` 从「Toast + 文案」两份实现收成一份纯文案 + 一处 `RecordNotify` 调用。
- 图片记账的结果通知改为会弹出：去掉 `setSilent(true)`，走渠道高优先级 + 默认提示音弹出横幅；进度那条显式 `setSilent(true)` + `PRIORITY_LOW`，解析时不响。

**1.6.1**

- 识别方式从一个布尔开关改成四档：只用本地 / 只用在线 / 本地优先 / 在线优先。本地规则与在线模型不再是谁给谁兜底，而是并列可选，切档后设置页里在线模型那块会跟着置灰或恢复。
- 本地 OCR 下线：`ocrpack` 模块、AIDL 服务、同签名权限、包可见性、安装器与下载器全部删除，主包回到单进程；图片记账统一走在线多模态模型，不再需要单独安装资源包 APK。
- 图片记账先判可用性：当前档位不支持识图或模型不支持时，点按钮直接 Toast 一句短结论，不先拉起系统选图器，也不再指路去设置。
- 智能记账页瘦身：删掉三段重复说明（本地规则能干什么、改动即时保存、当前档位的在线状态），只留档位描述与「Key 仅存本机」。
- 包体与速度：R8 优化范围加上应用包自身，删掉未使用的 import、方法与打包元数据，签名包从 1.16MB 降到 1.04MB。
- 文案精简：切档不再弹「已改用哪条路」的降级 Toast（连同 `noticeRes` 机制一起删掉）；四档说明各压到一行；设置页 5 条自解释副标题、数据管理页 3 条说明、「关于」的长段落、清空数据确认与附件提示统一缩短；四句「模型不支持识图」合并成一句。
- 老用户的「本地规则解析」开关自动迁移到新档位（开 → 只用本地，关 → 只用在线）。

**1.6.0**

- 图片记账：明细页新增与「一句话记账」等大的入口，相册选图直接解析；也支持把图片分享给本 App，后台解析完再提示。
- 所有记账路径（普通记账、一句话记账、图片记账、分享图片）统一 Toast「已记录」。
- 智能记账设置页合并为「在线模型」一张卡：只填模型名称，参数按记账场景预置（关思考、低温度、短输出），改动即保存；「测试」内联在模型名右侧，一次验文本与识图，结果分色显示并记下历史结论。
- 本地 OCR 做成独立资源包，可在「本地规则」分区内下载 / 卸载，卡片注明来源 GitHub、装完即删安装包。
- AI 对话输入框左侧「+」可随消息附带一张图或一个文本文件；附件全程不写盘，清空对话后无残留。

## 许可

MIT License，见 `LICENSE`。
