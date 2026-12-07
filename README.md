# 姜易记账 · JsEasyCount

纯 Java 原生 Android 记账应用。界面用 Android View + Material 3 自绘，数据层用 Room，状态用 LiveData + 轻量 `UiState` 总线，不依赖任何跨平台框架。

- 应用名：中文「姜易记账」/ 英文 `JsEasyCount`
- 包名 / namespace：`com.jseasycount`
- 版本：**V1.0.0**（versionName `1.0.0`，versionCode `1`，数据库 version `2`）
- 开发者：**Noname Jiang** · 许可证：**MIT**
- 仓库：<https://github.com/noname-jiang/JsEasyCount>
- 技术栈：Java 17、AppCompat + Material、ViewBinding、Room、LiveData、自绘 Canvas 图表
- 构建：AGP 9.4.0 / Gradle 9.6.0；minSdk 26 / targetSdk 37 / compileSdk 37
- 依赖：appcompat 1.7.0、material 1.12.0、recyclerview 1.3.2、lifecycle 2.8.7、room 2.8.5；无 work-runtime（定期备份用 AlarmManager）
- 规模：86 个 Java 文件约 13.7k 行、31 个布局、32 个 drawable、400 条中英字符串（每个 key 中英各一份）

## 安装

从 [Releases](https://github.com/noname-jiang/JsEasyCount/releases) 下载 `app-release.apk`（约 3.1 MB，R8 压缩后），或本地 `./gradlew assembleRelease` 自行出包。

| 项 | 值 |
| --- | --- |
| 签名方案 | v1 + v2 + v3 全开（v3.1 / v4 关闭，兼容 Android 8–16） |
| 证书主体 | `CN=JsEasyCount, OU=Personal Developer, O=JsEasyCount, L=Shanghai, ST=Shanghai, C=CN` |
| 证书 SHA-256 | `F7:89:22:7D:4F:78:FA:31:6A:CA:2A:50:1F:B2:FC:97:F1:BE:93:71:84:D2:AA:FF:2D:0C:99:BF:3C:3A:59:8D` |
| 证书有效期 | 10000 天（自 2026 年起） |
| 私钥 | **不在仓库内**：`keystore/` 与 `keystore.properties` 已列入 `.gitignore`，仅保存在发布者本机 |

验签命令（可选，确认下载的包未被改动）：

```powershell
apksigner verify --print-certs app-release.apk
# 输出中的 SHA-256 应与上表一致
```

关于「未知来源」：这是 Android 对**所有非应用商店渠道**安装包的系统级策略，APK 自身无法去掉该提示，只能由分发方式规避——

1. 应用商店 / 企业 MDM 分发（系统视为可信来源）；
2. 侧载时由用户在「设置 → 应用 → 特殊权限 → 安装未知应用」里给文件管理器或浏览器授予权限，之后弹窗只出现一次；
3. 开发者调试用 `adb install -r -t app-release.apk`，adb 通道不弹该提示。

换签名证书会导致无法覆盖升级（签名不一致），正式发布后请妥善备份私钥。

## 功能

| 模块 | 内容 |
| --- | --- |
| 明细（首页） | 顶部第一行当前账本、第二行「年 + 月」（点各自切换）；汇总卡（支出 / 收入 / 结余）；按日分组流水，每条显示到秒的时间；向下滚动可无限回溯历史月份，年月标题同步跟随；点任意一行进流水详情；长按批量选择删除；搜索、筛选（类型 / 账户 / 分类 / 标签）、隐藏金额、清除筛选 |
| 记账 | 支出 / 收入 / 转账分段；分类一行五个父分类，**点一次选中父分类、再点一次弹窗选子分类**（弹窗内每行小图标）；账户、日期、时间、标签 chip；备注；四则运算金额键盘 |
| 一句话记账 | 明细页右下角星形入口或桌面快捷方式；输入「今天午饭花了20现金」后停顿即自动解析，结果卡显示账本 / 分类 / 金额 / 日期 / 时间，**每一行都能点开直接改**；「记账」按钮任何时候都能点——还没解析完就等后台解析回来再落库；记账完成 / 解析失败 / 保存失败都有一条 Toast 回报；原文作为备注；无标题无多余文案，弹窗可整体滚动 |
| 分析 | 月 / 年 / 全部 / 自定义账期；支出 / 收入 / 结余切换；汇总卡（合计、笔数、日均）；趋势柱状图（可点柱子看数值、含均值虚线）；分类占比环形图 |
| AI 助手 | 底部第 3 个 Tab；OpenAI 兼容协议对话，用 12 个工具操作整个应用（查汇总 / 查流水 / 记账 / 建分类 / 建标签 / 查改预算 / 列账本账户标签 / 跳转页面），不局限于单个账本；对话记录持久化，可清空 |
| 智能记账配置 | 「我的 → 功能管理 → 智能记账」：基本信息（Base URL、API Key）+ 模型配置（模型、温度、最大长度），可一键测试连接；未配置时各 AI 入口统一弹窗引导 |
| 我的 | 账本切换与管理（当前账本用主题色标记）、账户管理、功能管理（智能记账 / 分类管理 / 标签管理 / 数据管理 / 外观设置）、关于（开发者、版本、许可证、隐私说明） |
| 分类管理 | 支出 / 收入切换；两级分类树，父分类展开箭头向下、收起向右；右上角「新建父分类」，每行父分类左侧有 ＋ 直接加子分类；长按改名 / 换图标 / 排序 / 删除（有流水时三选：取消 / 标为未分类 / 迁移到其他分类）；默认五个父分类：餐饮、购物、娱乐、交通、其他 |
| 标签管理 | 标签列表（配色圆点 + 使用笔数）、新建 / 改名换色（8 色两行）、删除（解绑流水但保留流水）、标签详情 |
| 预算 | 明细页右上角菜单进入；按账本 + 月份设置预算，可选「结余结转到下月」并自动叠加到下一月；汇总卡显示预算进度与结余口径；可删除某月预算 |
| 数据管理 | ① 账单导入 / 导出：导入 CSV（表头别名识别、UTF-8/GBK 自动判别、识别「账本」列按账本追加数据、导入前预览与校验）、导出 CSV（UTF-8，日期时间按手机时区精确到秒，和明细列表显示一致）；② 备份：全量备份 ZIP（所有账本、流水、分类、标签、预算与设置打包）、全量恢复（覆盖全部数据含设置、AI 配置与对话）、定期备份（设定目录与周期天数，按周期自动全量备份）；③ 其他：清空数据（红色、二次确认，AI 相关设置与对话一并清空） |
| 外观 | 深色模式三档（跟随系统 / 浅色 / 深色）、字号四档、界面语言（跟随系统 / 简体中文 / English）；资源以英文为默认、中文为翻译 |
| 桌面快捷方式 | 长按图标：普通记账、一句话记账；一句话记账走独立透明入口，点开就直接弹窗，不加载主页，关掉弹窗即回到桌面；两个入口图标风格统一（灰底 + 主题色内容） |
| 导航 | 底部胶囊导航浮在面板之上（不是把面板挡在上面），选中时同时圈住图标与文字；四项：明细、分析、AI、我的 |

## 截图

全部截图取自真机（OPPO PME110，Android 16），浅色模式、标准字号、简体中文。

| 明细 | 记账 | 一句话记账 | 分析 |
| --- | --- | --- | --- |
| ![明细](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/01_home.png) | ![记账](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/02_record.png) | ![一句话记账](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/06_quick.png) | ![分析](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/03_insights.png) |

| AI 助手 | 分类管理 | 数据管理 | 流水详情 |
| --- | --- | --- | --- |
| ![AI 助手](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/04_ai.png) | ![分类管理](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/07_categories.png) | ![数据管理](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/08_data.png) | ![流水详情](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/10_detail.png) |

| 我的 | 外观设置 | 关于 |
| --- | --- | --- |
| ![我的](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/05_mine.png) | ![外观设置](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/09_appearance.png) | ![关于](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1/11_about.png) |

流水详情页没有「编辑」按钮：点任意一行直接改（日期、时间拆成两行分别编辑，备注单独一行），改完自动保存，底部只有一个红色「删除」。

## 构建

前置：JDK 17+（Android Studio 自带 JBR 即可）、Android SDK Platform 37。

```powershell
# 必须在当前会话显式指定 JAVA_HOME，否则 gradle 报 "JAVA_HOME is not set"
$env:JAVA_HOME = "D:\Program Files\Android Studio\jbr"

./gradlew.bat assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew.bat assembleRelease   # app/build/outputs/apk/release/app-release.apk（已签名）
./gradlew.bat lint              # 静态检查（发布构建不跑 lintVital，见 build.gradle.kts 注释）
```

`local.properties` 里的 `sdk.dir` 指向本机 SDK；换机时改这一行即可。首次构建需联网拉取 Room / AppCompat（Room 只在 Google Maven 提供）。签名参数从根目录 `keystore.properties` 读取，缺失时 release 退回 debug 签名，因此 clone 后不改任何配置也能编译出可安装的包。

装机小贴士：ColorOS 下直接 `adb install` 会弹确认页，改用下面的方式可静默安装。

```powershell
adb push app\build\outputs\apk\release\app-release.apk /data/local/tmp/app.apk
adb shell "pm install -r -t /data/local/tmp/app.apk"
```

## 代码结构

```
com.jseasycount
├── App.java                     启动装配：数据库、种子数据、语言与外观初始化
├── domain/                      纯逻辑：Money（分/元）、Period（账期）、AmountExpression（键盘求值）、AccountTypes
├── data/
│   ├── entity/                  Ledger、Account、Category、TransactionEntity、Tag、TransactionTag、Budget
│   ├── dao/                     LedgerDao、AccountDao、CategoryDao、TransactionDao、TagDao、BudgetDao
│   ├── model/                   TxRow、SummaryRow、CategoryTotal、BucketRow、BucketPoint、CatNode、InsightsData、BudgetState 等查询投影
│   ├── db/AppDatabase.java      Room 数据库（version 2，schema 输出到 app/schemas）
│   ├── repo/                    Transaction / Stats / Category / Account / Ledger / Tag / Budget 仓库
│   ├── SeedData.java            默认分类与账户种子
│   └── DataReset.java           清空数据（数据表 + 偏好 + AI 对话）
├── ui/
│   ├── MainActivity + UiState + UiKit + BaseActivity   壳、当前账本、刷新信号、通用视图构造与配色
│   ├── widget/                  PillNavBar（自绘胶囊导航）、MaxHeightScrollView
│   ├── home/                    明细页：Fragment + ViewModel + Adapter + 筛选面板 + 预算/月份弹窗
│   ├── record/                  记账页：金额键盘、分类网格、标签选择
│   ├── insights/                分析页：BarChartView / DonutChartView 自绘图表
│   ├── ai/                      智能记账配置、一句话记账（含透明入口 QuickRecordActivity）、AI 助手对话
│   ├── detail/ search/          流水详情（逐行内联编辑）、搜索
│   ├── ledger/ account/         账本管理、账户管理
│   ├── category/ tag/           分类管理（两级树、排序、删除迁移）、标签管理
│   ├── data/                    数据管理、CSV 导入
│   ├── settings/                外观设置
│   └── mine/                    我的
├── ai/                          AiConfig（配置与密钥）、AiClient（OpenAI 兼容 HTTP）、
│                                AiAgent/AiTools（12 个工具）、QuickRecordService（一句话解析）、AiChatStore（对话持久化）
├── export/                      FullBackup（全量 ZIP 打包/恢复）、CsvWriter、PeriodicBackup + BackupAlarmReceiver
├── importx/CsvParser            CSV 解析 + 文本解码（UTF-8/GBK）+ 导入行模型，集中在一个文件
└── util/                        Prefs（偏好）、L10n（中英切换）、AppExecutors（磁盘/查询双线程池）
```

数据流：UI → Repository → Room（LiveData / 同步查询）→ 写入后 `UiState.bumpData()` 发信号 → 各页观察者重查。所有数据库访问都在 `AppExecutors` 的后台线程执行，主线程只做渲染。一次性弹窗与编辑器（分类、标签、预算、月份、AI 引导）就近放在各自的宿主类里，不再单独占文件。

## 数据约定

- **金额一律用 `long` 分**存储与计算，只在格式化边界转 `BigDecimal`；`Money.parse / format / signed` 是唯一出入口。
- 账期统一半开区间 `[start, end)`，支持自定义月起始日（1–28），集中在 `Period`。
- 统计口径：剔除 `excludeFromStats = 1` 的流水与 `transfer` 类型；平均分母按账期天数（年视图固定 12、全部视图取系列长度）。
- 预算：`base`（本月设定）+ `carryIn`（上月结转，按开关累积）= `total`；`remaining = total - used`，超额时显示超出金额。
- 备份：ZIP 里的 `backup.json` 包含全部数据表与偏好设置（含 AI 配置与对话）；全量恢复是**覆盖**式，CSV 导入是**追加**式，两者不混用。

## 实现取舍

1. 底部导航四项（明细 / 分析 / AI / 我的），记账改为右下 FAB 进入全屏编辑页；明细页两个圆形入口等大，图标沿用桌面快捷方式的设计。
2. 数据库结构自行设计，不做旧数据迁移；数据交换只走 CSV / ZIP。
3. 图表用自绘 View，不引入第三方图表库；主题色固定为琥珀金，不提供换色。
4. CSV 导入不做去重，重复导入会产生重复流水（页面已明示）；导入的「转账」行按支出落库。
5. AI 只走 OpenAI 兼容 `/chat/completions`，不含流式输出、语音与图片输入；服务商不做预设，全部由用户填写。
6. 定期备份用 AlarmManager（不引入 work-runtime），周期以「天」为单位，写入用户经 SAF 选定的目录。
7. V1.0 不附带自动化测试工程：单元测试与 instrumentation 测试已从源码树移除，功能验收全部在真机手工完成（记录见 VERIFICATION.md）。

## 验证状态

`assembleDebug` / `assembleRelease` 均通过，`lint` 无未使用资源告警；release 包已用 `apksigner` 校验签名（v2 + v3 有效），并在真机（OPPO PME110 / Android 16，API 37）安装启动、逐功能核验：记账闭环、两级分类、标签、预算与结转、一句话记账、AI 对话、全量备份与恢复、定期备份、CSV 导入导出、清空数据、关于页信息。细节见 [VERIFICATION.md](VERIFICATION.md)。

## 文档

- [VERIFICATION.md](VERIFICATION.md) —— 逐批改动、真机验证记录、踩坑与取舍
- [LICENSE](LICENSE) —— MIT 许可全文
- `shots/v1/` —— V1.0 真机截图
