# 姜易记账・JsEasyCount

纯 Java 原生 Android 记账应用。界面用 Android View + Material 3 自绘，数据层用 Room，状态用 LiveData + 轻量 `UiState` 总线，不依赖任何跨平台框架。



* 应用名：中文「姜易记账」/ 英文 `JsEasyCount`

* 包名 /namespace：`com.jseasycount`

* 版本：**V1.2.0**（versionName `1.2.0`，versionCode `3`，数据库 version `4`）

* 开发者：**Noname Jiang**・许可证：**MIT**

* 仓库：[https://github.com/noname-jiang/JsEasyCount](https://github.com/noname-jiang/JsEasyCount)

* 技术栈：Java 17、AppCompat + Material、ViewBinding、Room、LiveData、自绘 Canvas 图表

* 构建：AGP 9.4.0 / Gradle 9.6.0；minSdk 26 /targetSdk 37 /compileSdk 37

* 依赖：appcompat 1.7.0、material 1.12.0、recyclerview 1.3.2、lifecycle 2.8.7、room 2.8.5；无 work-runtime（定期备份用 AlarmManager）

* 规模：101 个 Java 文件约 15.2k 行、37 个布局、33 个 drawable、454 条中英字符串（每个 key 中英各一份）

## V1.2 更新

这一版把「钱」的口径补齐：一笔流水可以用不同币种记，账本按自己的币种汇总。



| 类别      | 变化                                                                                                                           |
| ------- | ---------------------------------------------------------------------------------------------------------------------------- |
| 多币种流水   | 记账页第二行第一个胶囊是币种，默认人民币；可为这一笔单独选币种。流水保留原币金额，另存一份折算到账本币种的金额，支出 / 收入 / 预算 / 余额都按折算金额统计 |
| 账本币种    | 「编辑账本」的币种改为单选，只列「币种管理」里的币种；换币种后自动重算该账本历史流水的折算金额                                                                          |
| 币种管理    | 「设置 → 账本 → 币种管理」：预设人民币、美元、欧元、英镑、日元、港元、澳元七种并固定排序；人民币/美元/欧元/英镑只显示符号，日元/港元/澳元用「国际代码 + 符号」避免重名；自建币种符号重复时也自动补代码 |
| 汇率      | 每行右侧显示「1 美元 ≈ 6.68 人民币」，统一两位小数；长按币种可编辑汇率或删除（预设只能编辑，删除置灰）；右上角三点菜单里的「更新汇率」联网拉取，失败提示且不改动旧值 |
| 添加币种    | 同一弹窗内输入名称 → 联网搜索（本地词库 + 在线币种名，支持模糊匹配多条）→ 点候选即添加；添加时顺手取一次汇率，取不到按 1:1 落库并提示 |
| 记账页调整   | 备注输入框移到金额下面；键盘上方胶囊分两行：第一行日期、时间，第二行币种、现金、标签、记入统计（可点开切换「记入统计 / 不记入统计」）                     |
| 账本入口    | 明细页左上角点账本名直接进「账本管理」，返回即回明细页，不再先弹选择框                                                                                        |
| 数据兼容    | Room v2 → v4 迁移：新增币种表、流水币种与折算金额；全量备份 / 恢复与 CSV 导入导出都带上币种                                                              |
| 代码整理    | 币种符号与标签收敛到 `Currencies`，汇率格式化、币种单选用同一份实现；清理重复 import、未使用的 DAO / 字符串资源                                                |

## V1.1 更新

这一版把「记账」做完整了：本机也能算账，不联网、不花钱。



| 类别      | 变化                                                                                                                           |
| ------- | ---------------------------------------------------------------------------------------------------------------------------- |
| 端侧模型    | 新增 `MNN-Pocket-0.3B`（约 173 MB）离线解析。智能记账页第一分区即「端侧模型」：总开关 + 模型行（名称 / 大小 / 下载或卸载）。模型资源不进 APK，点下载从官方仓库获取，支持断点续传、取消与卸载；模型没下完开关打不开 |
| 离线能力    | 开启端侧模型后，「基本信息」「模型」两段在线配置整段置灰；一句话记账与 AI 助手对话都改走本机规则引擎，飞行模式下可正常记账、查汇总、做四则运算                                                    |
| 导航改名    | 「我的」改为「设置」，底部 Tab 的图标换成与「分析」「AI」同风格的圆润实心齿轮；页头只显示「设置」，各分区标题增加左内边距                                                             |
| 明细菜单精简  | 右上角回到三点菜单，只保留「预算设置」「隐藏金额」；账本管理、账户管理、批量选择、清除筛选的重复入口移除                                                                         |
| 智能记账入口  | AI 助手页右上角新增三点按钮，单击直达「设置 → 智能记账」，返回键回到 AI 助手页                                                                                 |
| 未来流水区分  | 日期在今天之后的流水整行压暗（日期头、正文、金额一起降透明），当天算当前流水；置灰只影响观感，点击、编辑、删除照常                                                                    |
| 备份数量    | 定期备份新增「备份数量」（默认 5）：按 `jseasycount-yyyyMMdd-HHmm.zip` 的时间戳排序，每次备份先删超出数量的旧包再写新包；也可在数据管理页手动触发一次清理                               |
| 一句话记账背景 | 桌面快捷方式入口的透明窗口补上 `windowShowWallpaper`，桌面壁纸层不再被系统收起，弹窗真正浮在桌面之上；同时加了单实例守卫，连点不会叠出两个弹窗                                           |
| 返回栈修复   | 四个主页面改为同一实例复用，多入口进入后返回不再需要连按多次才能退出                                                                                           |
| 代码整理    | Toast 统一走 `UiKit.toast`、日期格式收敛到 `Dates`、备份文件名常量复用、清理已废弃的字符串与 import                                                          |

## 安装

从 [Releases](https://github.com/noname-jiang/JsEasyCount/releases) 下载 `app-release.apk`（约 3.2 MB，R8 压缩后），或本地 `./gradlew assembleRelease` 自行出包。



| 项          | 值                                                                                                 |
| ---------- | ------------------------------------------------------------------------------------------------- |
| 签名方案       | v1 + v2 + v3 全开（v3.1 /v4 关闭，兼容 Android 8–16）                                                      |
| 证书主体       | `CN=JsEasyCount, OU=Personal Developer, O=JsEasyCount, L=Shanghai, ST=Shanghai, C=CN`             |
| 证书 SHA-256 | `F7:89:22:7D:4F:78:FA:31:6A:CA:2A:50:1F:B2:FC:97:F1:BE:93:71:84:D2:AA:FF:2D:0C:99:BF:3C:3A:59:8D` |
| 证书有效期      | 10000 天（自 2026 年起）                                                                                |
| 私钥         | **不在仓库内**：`keystore/` 与 `keystore.properties` 已列入 `.gitignore`，仅保存在发布者本机                          |

验签命令（可选，确认下载的包未被改动）：



```
apksigner verify --print-certs app-release.apk
# 输出中的 SHA-256 应与上表一致
```

关于「未知来源」：这是 Android 对**所有非应用商店渠道**安装包的系统级策略，APK 自身无法去掉该提示，只能由分发方式规避 ——



1. 应用商店 / 企业 MDM 分发（系统视为可信来源）；

2. 侧载时由用户在「设置 → 应用 → 特殊权限 → 安装未知应用」里给文件管理器或浏览器授予权限，之后弹窗只出现一次；

3. 开发者调试用 `adb install -r -t app-release.apk`，adb 通道不弹该提示。

换签名证书会导致无法覆盖升级（签名不一致），正式发布后请妥善备份私钥。

## 功能



| 模块     | 内容                                                                                                                                                                                                                                                                                                |
| ------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 明细（首页） | 顶部第一行当前账本、第二行「年 + 月」（点各自切换）；汇总卡（支出 / 收入 / 结余）；按日分组流水，每条显示到秒的时间；**未来日期（按天判断，当天算当前）的日期头与流水整行压暗**，功能照常；向下滚动可无限回溯历史月份，年月标题同步跟随；点任意一行进流水详情；长按批量选择删除；搜索、筛选（类型 / 账户 / 分类 / 标签）、隐藏金额；右上角三点菜单只放「预算设置」与「隐藏金额」                                                                                               |
| 记账     | 支出 / 收入 / 转账分段；分类一行五个父分类，**点一次选中父分类、再点一次弹窗选子分类**（弹窗内每行小图标）；币种、账户、日期、时间、标签、记入统计 chip；备注；四则运算金额键盘                                                                                                                                                                                                           |
| 一句话记账  | 明细页右下角星形入口或桌面快捷方式；输入「今天午饭花了 20 现金」后停顿即自动解析，结果卡显示账本 / 分类 / 金额 / 日期 / 时间，**每一行都能点开直接改**；「记账」按钮任何时候都能点 —— 还没解析完就等后台解析回来再落库；记账完成 / 解析失败 / 保存失败都有一条 Toast 回报；原文作为备注；无标题无多余文案，弹窗可整体滚动                                                                                                                   |
| 分析     | 月 / 年 / 全部 / 自定义账期；支出 / 收入 / 结余切换；汇总卡（合计、笔数、日均）；趋势柱状图（可点柱子看数值、含均值虚线）；分类占比环形图                                                                                                                                                                                                                      |
| AI 助手  | 底部第 3 个 Tab；OpenAI 兼容协议对话，用 12 个工具操作整个应用（查汇总 / 查流水 / 记账 / 建分类 / 建标签 / 查改预算 / 列账本账户标签 / 跳转页面），不局限于单个账本；开启端侧模型后改为本机规则引擎应答，断网可用；标题栏显示当前「端侧模式 / 在线模型」；右上角三点按钮直达「设置 → 智能记账」，返回键回到对话；对话记录持久化，可清空                                                                                                        |
| 智能记账配置 | 「设置 → 功能管理 → 智能记账」：**端侧模型**（第一分区：开关 + 模型列表 + 下载 / 卸载）、基本信息（Base URL、API Key）、模型配置（模型、温度、最大长度），可一键测试连接；未配置时各 AI 入口统一弹窗引导                                                                                                                                                                           |
| 端侧模型   | 目前支持 MNN-Pocket-0.3B（约 173 MB）：**模型资源不进 APK**，点「下载」从官方仓库（ModelScope / Hugging Face 的 MNN 镜像）拉取到应用私有目录，支持断点续传、取消与卸载；开关只有在模型下载完成后才能打开，打开后「基本信息」「模型」两段在线配置整段置灰；启用后一句话记账完全在本机解析、不联网（解析器为内置离线规则引擎，接入 MNN 运行库后可换成本机模型推理）                                                                                |
| 设置     | 页头只显示「设置」；账本切换与管理（当前账本以行内小字显示）、币种管理（七种预设 + 自建币种、汇率编辑与联网更新）、账户管理、功能管理（智能记账 / 分类管理 / 标签管理 / 数据管理 / 外观设置）、关于（开发者、版本、许可证、隐私说明）                                                                                                                                                                                                    |
| 分类管理   | 支出 / 收入切换；两级分类树，父分类展开箭头向下、收起向右；右上角「新建父分类」，每行父分类左侧有 ＋ 直接加子分类；长按改名 / 换图标 / 排序 / 删除（有流水时三选：取消 / 标为未分类 / 迁移到其他分类）；默认五个父分类：餐饮、购物、娱乐、交通、其他                                                                                                                                                              |
| 标签管理   | 标签列表（配色圆点 + 使用笔数）、新建 / 改名换色（8 色两行）、删除（解绑流水但保留流水）、标签详情                                                                                                                                                                                                                                             |
| 预算     | 明细页右上角菜单进入；按账本 + 月份设置预算，可选「结余结转到下月」并自动叠加到下一月；汇总卡显示预算进度与结余口径；可删除某月预算                                                                                                                                                                                                                               |
| 数据管理   | ① 账单导入 / 导出：导入 CSV（表头别名识别、UTF-8/GBK 自动判别、识别「账本」「币种」列、导入前预览与校验）、导出 CSV（UTF-8，日期时间按手机时区精确到秒，含币种列）；② 备份：全量备份 ZIP（所有账本、流水、分类、标签、预算、币种与设置打包）、全量恢复（覆盖全部数据含设置、AI 配置与对话）、定期备份（设定目录、周期天数与**备份数量**：默认保留 5 份，每次备份先按 `jseasycount-yyyyMMdd-HHmm.zip` 命名排序、删掉超出的旧包再存新包）；③ 其他：清空数据（红色、二次确认，币种与 AI 相关设置、对话一并清空） |
| 外观     | 深色模式三档（跟随系统 / 浅色 / 深色）、字号四档、界面语言（跟随系统 / 简体中文 / English）；资源以英文为默认、中文为翻译                                                                                                                                                                                                                            |
| 桌面快捷方式 | 长按图标：普通记账、一句话记账；一句话记账走独立透明入口，点开就直接弹窗，不加载主页，关掉弹窗即回到桌面，弹窗底下看到的是桌面壁纸而不是黑底；两个入口图标风格统一（灰底 + 主题色内容）                                                                                                                                                                                                     |
| 导航     | 底部胶囊导航浮在面板之上（不是把面板挡在上面），选中时同时圈住图标与文字；四项：明细、分析、AI、设置（圆润实心齿轮，与其余三项同粗细、同尺寸）                                                                                                                                                                                                                          |

## 一句话记账与 AI 对话

这两个功能共用同一套解析思路：端侧模型开着就在本机算，关着就走你自己填的在线接口。账目数据始终留在本机，在线模式下离开设备的只有你打的那一句话。

### 一句话记账

三个入口：明细页右下角的星形按钮、桌面长按图标选「一句话记账」、或者在 AI 对话里顺口说一句。输入「今天午饭花了 20 现金」，停顿一下即自动解析，结果卡逐行列出账本 / 分类 / 金额 / 日期 / 时间，**每一行都能点开直接改**—— 解析偏了不用重来；原文整句作为备注保存。

「记账」按钮任何时候都能按：还没解析完就等后台解析回来再落库；成功、解析失败、保存失败各有一条 Toast 回报。桌面快捷方式走的是独立透明窗口，弹窗直接浮在桌面上而不是黑底，关掉即回桌面，连点也不会叠出第二个。


<p align="center">
  <img src="https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/03_quick.png"
       width="320" alt="一句话记账">
</p>


### AI 对话

底部第三个 Tab。在线模式走 OpenAI 兼容的 `/chat/completions`，模型手里有 12 个工具，能查汇总、查流水、记账、建分类、建标签、改预算、列账本账户标签、跳转页面 —— 可操作的范围是整个应用，不局限当前账本。

开启端侧模型后同一页切换为「端侧模式」：标题栏标签跟着变，请求不出设备，断网可用。飞行模式下问「这个月花了多少」「预算还剩多少」、说一句「午饭 35 记在餐饮」都能正常应答并落库。右上角三点按钮直达「设置 → 智能记账」，返回键回到对话页。


<p align="center">
  <img src="https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/05_ai.png"
       width="320" alt="AI 助手">
</p>



### 端侧模型 MNN-Pocket-0.3B

智能记账页的第一分区就是它：一个总开关加一行模型（左名称与大小，右「下载」/「卸载」）。**模型资源不进 APK**，点下载才从官方仓库拉取（约 173 MB），支持断点续传与取消；没下完开关打不开。开关打开后，「基本信息」「模型」两段在线配置整段置灰 —— 既然不用在线模型，就不该还能改它。


<p align="center">
  <img src="https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/06_ondevice.png"
       width="320" alt="智能记账 · 端侧模型">
</p>


## 截图

全部取自真机（OPPO Find x9spro / Android 16），浅色模式、标准字号、简体中文，已裁掉系统状态栏。



| 明细（未来流水压暗）                                                                                    | 记账                                                                                              | 分析                                                                                                |
| --------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| ![明细](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/01_home.png) | ![记账](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/02_record.png) | ![分析](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/04_insights.png) |

第一张里 12 月 16 日与 12 月 9 日两条未来流水整行压暗，今天（12 月 8 日）及以前保持正常亮度，点击、编辑、删除都不受影响。



| 设置                                                                                                | 数据管理                                                                                            | 定期备份                                                                                              |
| ------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| ![设置](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/07_settings.png) | ![数据管理](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/08_data.png) | ![定期备份](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/09_backup.png) |



| 分类管理                                                                                                  | 外观设置                                                                                                  | 流水详情                                                                                              |
| ----------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------- |
| ![分类管理](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/10_categories.png) | ![外观设置](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/11_appearance.png) | ![流水详情](https://raw.githubusercontent.com/noname-jiang/JsEasyCount/main/shots/v1.1/12_detail.png) |

流水详情页没有「编辑」按钮：点任意一行直接改（日期、时间拆成两行分别编辑，备注单独一行），改完自动保存，底部只有一个红色「删除」。

## 构建

前置：JDK 17+（Android Studio 自带 JBR 即可）、Android SDK Platform 37。



```
# 必须在当前会话显式指定 JAVA_HOME，否则 gradle 报 "JAVA_HOME is not set"
$env:JAVA_HOME = "D:\Program Files\Android Studio\jbr"

./gradlew.bat assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew.bat assembleRelease   # app/build/outputs/apk/release/app-release.apk（已签名）
./gradlew.bat lint              # 静态检查（发布构建不跑 lintVital，见 build.gradle.kts 注释）
```

`local.properties` 里的 `sdk.dir` 指向本机 SDK；换机时改这一行即可。首次构建需联网拉取 Room / AppCompat（Room 只在 Google Maven 提供）。签名参数从根目录 `keystore.properties` 读取，缺失时 release 退回 debug 签名，因此 clone 后不改任何配置也能编译出可安装的包。

装机小贴士：ColorOS 下直接 `adb install` 会弹确认页，改用下面的方式可静默安装。



```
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
│   ├── db/AppDatabase.java      Room 数据库（version 4，schema 输出到 app/schemas）
│   ├── repo/                    Transaction / Stats / Category / Account / Ledger / Tag / Budget 仓库
│   ├── SeedData.java            默认分类与账户种子
│   └── DataReset.java           清空数据（数据表 + 偏好 + AI 对话）
├── ui/
│   ├── MainActivity + UiState + UiKit + BaseActivity   壳、当前账本、刷新信号、通用视图构造与配色（Toast 也统一在 UiKit）
│   ├── widget/                  PillNavBar（自绘胶囊导航）、MaxHeightScrollView
│   ├── home/                    明细页：Fragment + ViewModel + Adapter + 筛选面板 + 预算/月份弹窗
│   ├── record/                  记账页：金额键盘、分类网格、标签选择
│   ├── insights/                分析页：BarChartView / DonutChartView 自绘图表
│   ├── ai/                      智能记账配置、一句话记账（含透明入口 QuickRecordActivity）、AI 助手对话
│   ├── detail/ search/          流水详情（逐行内联编辑）、搜索
│   ├── ledger/ account/         账本管理、账户管理
│   ├── category/ tag/           分类管理（两级树、排序、删除迁移）、标签管理
│   ├── data/                    数据管理、CSV 导入
│   └── settings/                设置页（SettingsFragment）、外观设置
├── ai/                          AiConfig（配置与密钥）、AiClient（OpenAI 兼容 HTTP）、
│                                AiAgent/AiTools（12 个工具）、QuickRecordService（一句话解析）、
│                                OnDeviceModel + OnDeviceDownloader（端侧模型状态/单例下载器）、
│                                LocalQuickParser（一句话离线解析）、LocalAgent（对话离线规则引擎）、
│                                OnDeviceModelPanel（端侧分区 UI）、AiChatStore（对话持久化）
├── export/                      FullBackup（全量 ZIP 打包/恢复）、CsvWriter、PeriodicBackup + BackupAlarmReceiver
├── importx/CsvParser            CSV 解析 + 文本解码（UTF-8/GBK）+ 导入行模型，集中在一个文件
└── util/                        Prefs（偏好）、L10n（中英切换）、Dates（日期格式与解析）、AppExecutors（磁盘/查询双线程池）
```

数据流：UI → Repository → Room（LiveData / 同步查询）→ 写入后 `UiState.bumpData()` 发信号 → 各页观察者重查。所有数据库访问都在 `AppExecutors` 的后台线程执行，主线程只做渲染。一次性弹窗与编辑器（分类、标签、预算、月份、AI 引导）就近放在各自的宿主类里，不再单独占文件。

## 数据约定



* **金额一律用&#x20;**`long`**&#x20;分**存储与计算，只在格式化边界转 `BigDecimal`；`Money.parse / format / signed` 是唯一出入口。

* 账期统一半开区间 `[start, end)`，支持自定义月起始日（1–28），集中在 `Period`。

* 统计口径：剔除 `excludeFromStats = 1` 的流水与 `transfer` 类型；平均分母按账期天数（年视图固定 12、全部视图取系列长度）。

* 预算：`base`（本月设定）+ `carryIn`（上月结转，按开关累积）= `total`；`remaining = total - used`，超额时显示超出金额。

* 备份：ZIP 里的 `backup.json` 包含全部数据表与偏好设置（含 AI 配置与对话）；全量恢复是**覆盖**式，CSV 导入是**追加**式，两者不混用。

## 实现取舍



1. 底部导航四项（明细 / 分析 / AI / 设置），记账改为右下 FAB 进入全屏编辑页；明细页两个圆形入口等大，图标沿用桌面快捷方式的设计。

2. 数据库结构自行设计，不做旧数据迁移；数据交换只走 CSV / ZIP。

3. 图表用自绘 View，不引入第三方图表库；主题色固定为琥珀金，不提供换色。

4. CSV 导入不做去重，重复导入会产生重复流水（页面已明示）；导入的「转账」行按支出落库。

5. AI 只走 OpenAI 兼容 `/chat/completions`，不含流式输出、语音与图片输入；服务商不做预设，全部由用户填写。

6. 定期备份用 AlarmManager（不引入 work-runtime），周期以「天」为单位，写入用户经 SAF 选定的目录。

7. 一句话记账的透明窗口依赖 `android:windowShowWallpaper`：只有让系统保留壁纸层，弹窗底下才不会是黑的。冷启动最初约 1 秒仍由系统启动动画接管，这一段应用改不了；不为此去申请读壁纸权限（Android 13+ 需要相册权限，代价不划算）。

8. 端侧模型目前只做到「下载管理 + 内置规则引擎」：模型文件按官方仓库清单下载、校验、落盘，对话与一句话解析走本机规则（意图映射到 `AiTools`，含自写四则运算解析器），**尚未加载 0.3B 权重做推理**；接入 MNN 运行库后可直接替换这一层，接口已按「`OnDeviceModel.ready()` 为真就走本机」预留。

9. 四个主页面共用同一 Fragment 实例（`hide/show`，不 `replace` 重建），多入口跳转后返回键一次即可退出，不会出现「连按多次才退出」。

10. V1.0 / V1.1 均不附带自动化测试工程：单元测试与 instrumentation 测试已从源码树移除，功能验收全部在真机手工完成（记录见 VERIFICATION.md）。

## 验证状态

V1.1：`assembleRelease` 通过（R8 全量压缩），签名 release 包以覆盖安装方式装回同一台真机（OPPO PME110 / Android 16，API 37，`firstInstallTime` 未变，数据无损）后逐项核验 —— 端侧模型下载与卸载、开关置灰联动、飞行模式下 AI 对话与一句话记账、设置页改名与图标、明细三点菜单、AI 页三点直达、未来流水置灰、备份数量、快捷方式透明背景、多入口返回栈。V1.0 的历史验收项（记账闭环、两级分类、标签、预算与结转、全量备份恢复、CSV 导入导出、清空数据）一并复测通过。细节见 [VERIFICATION.md](VERIFICATION.md)。

已知限制：定期备份的「超出数量自动删除旧包」逻辑只做了代码走查与空目录场景验证，未在设备上真删过历史备份包（避免动到用户的真实备份）。

## 文档



* [VERIFICATION.md](VERIFICATION.md) —— 逐批改动、真机验证记录、踩坑与取舍

* [LICENSE](LICENSE) —— MIT 许可全文

  
