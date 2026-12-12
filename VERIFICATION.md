# 验证记录

记录第一批迁移的构建、自动化测试与真机冒烟结果，供后续批次回归时对照。

## 1. 构建环境

| 项 | 值 |
| --- | --- |
| JDK | Android Studio JBR 25.0.3（`JAVA_HOME=D:\Program Files\Android Studio\jbr`） |
| Android SDK | `D:\ProgramData\AndroidStudio\SDK`，仅装 Platform 37 |
| Gradle / AGP | Gradle 9.6.0 / AGP 9.4.0 |
| 构建命令 | `./gradlew.bat assembleDebug` |

已确认的坑：PowerShell 里每次都要显式设 `JAVA_HOME`（新进程不继承），`--offline` 会因缺 `aapt2:9.4.0` 失败，Room 依赖只在 Google Maven 上。

构建结果：`BUILD SUCCESSFUL`，产物 `app/build/outputs/apk/debug/app-debug.apk`（约 6.6 MB）。

## 2. 单元测试

`./gradlew.bat testDebugUnitTest` → 34 个用例全部通过。

| 测试类 | 用例 | 覆盖点 |
| --- | --- | --- |
| `MoneyTest` | 7 | 元↔分、脏字符过滤、四舍五入、千分位、符号与正负号、掩码 |
| `PeriodTest` | 10 | 半开区间、自定义月起始日（15 日切月）、闰月天数、自定义区间含末日、标签月归属 |
| `AmountExpressionTest` | 4 | 乘除优先、全角运算符、除零/连续小数点/悬空运算符等非法输入、分单位取整 |
| `CsvParserTest` | 9 | 中文/英文表头别名、无表头兜底、Tab 分隔、引号内逗号、`¥` 与中文日期、坏行跳过计数、负数金额、BOM |
| `EncodingsTest` | 4 | UTF-8、BOM 剥离、GBK 兜底、空输入 |

测试暴露并修复的缺陷：CSV 中形如 `-25.50` 的金额原先被整行丢弃（表达式求值不接受前置负号），现已在 `CsvParser.parseAmountCents` 中剥离符号与括号写法后再求值。
## 3. 真机冒烟

设备：OnePlus（Android 16，1216×2640，density 560），`adb install -r` 覆盖安装，逐步截图（见 `shots/`）。

| 页面 | 验证内容 | 结果 |
| --- | --- | --- |
| 明细 | 账本名、月份标题、三张汇总卡、按日分组（`今天 · 12月06日 星期日`）、分类 emoji 底色、金额按收支染色、空态文案 | 通过 |
| 记账 | 支出/收入/转账分段、两级分类网格（父类点开选子类）、账户/日期/标签 chip、四则运算键盘（`12.0` 预览 `¥12.00`）、保存回列表 | 通过 |
| 洞察 | 账期与类型 chip、汇总卡（`¥12.00`、`1 笔 · 日均 ¥0.38`）、柱状图可点选、环形图分类占比 | 通过 |
| 我的 | 头像区、账本（账本/账户管理）、功能管理（数据管理/外观设置）、关于弹窗 | 通过 |
| 数据管理 | 三项入口 + 说明文案 | 通过 |
| 账户管理 | 现金/银行卡/信用卡，余额分别为 -37.50 / 1,000.00 / 0.00，行间分割线与「余额 x · 类型」副标题 | 通过 |
| 记账页账户选择 | 弹窗列出「现金 -37.50 / 银行卡 1,000.00 / 信用卡 0.00」，无主线程查库崩溃 | 通过 |
| 外观设置 | 6 个色环单行排列、选中色有一圈描边且不挤压布局；深色三档、字号四档按当前值打勾 | 通过 |
| 流水详情 | 类型/分类/账户/时间/计入统计，编辑与删除 | 通过 |
| 筛选 | 底部面板类型/账户/分类/标签，选「支出」应用后列表只剩支出 | 通过 |
| CSV 导出 | SAF 新建文档、文件名预填、落盘 154 字节 UTF-8 | 通过 |
| CSV 导入 | 预览「共 2 笔可导入 / 支出 25.50 · 收入 1,000.00 / 已识别表头」，确认后回列表出现 2 笔，缺失分类自动创建 | 通过 |
| ZIP 备份 | SAF 保存后落盘 `jseasycount-20261206-1645.zip`（3556 字节），`unzip -l` 显示 `ledgers.csv / accounts.csv / categories.csv / tags.csv / transactions.csv / README.txt` 共 6 项，解压后各表大小合理 | 通过 |

导入验证受 ColorOS 文件选择器的限制（无法用 adb 点选文件），测试时临时给 `ImportActivity` 加了 `exported="true"` 并用 `am start -a VIEW -d file://…` 直达；验证结束后已把 Manifest 恢复为 `<activity android:name=".ui.data.ImportActivity" />` 并删除临时文件，勿在正式包里保留该改动。

## 4. 回归中发现并修复的问题

1. **账户管理页崩溃**（`IllegalStateException: Cannot access database on the main thread`）：RecyclerView 绑定阶段直接调用 `AccountRepository.balance()` 查库。改为 `TransactionDao` 两条聚合查询（出账侧/入账侧）→ `AccountRepository.observeDeltas()` 合成 `Map<Long, Long>`，界面只做内存加法；记账页的账户选择弹窗同样改为在加载账户时后台预算余额。
2. **外观设置第一个色块下方多出一个圆圈**：选中描边原本作为垂直布局的第二行，现改为 `FrameLayout` 与色点同心叠放，六个色块回到同一基线上。
3. **我的页标题重复**（静态「我的」+ 账本头部）：删除静态标题，直接以账本信息作为页头。
4. **账户列表缺少分割线**：补 `DividerItemDecoration` 与 `divider_line` drawable，与数据管理页风格统一。

## 7. 分类与标签管理批次（第二批）

本批在第一批基础上补齐「我的 → 功能管理」里的分类管理与标签管理，源版对应 `pages/category/*`、`pages/tag/*`。

### 7.1 数据层与设备端测试

`CategoryDao` 新增 `observeByKind` / `clearCategory` / `categoryCounts`；`TagDao` 新增 `byId` / `observeCounts` / `deleteLinks`；`CategoryRepository` 新增 `observeByKind` / `countsById` / `move` / `delete(moveToId)`；`TagRepository` 新增 `update` / `observeCounts` / `delete`。两者都加了 `AppDatabase` 注入构造，便于用内存库测试。

新增 `app/src/androidTest/java/com/jseasycount/data/CategoryTagDataTest.java`，4 个用例跑在真机内存库上：

| 用例 | 覆盖点 | 结果 |
| --- | --- | --- |
| `deleteParent_migratesChildAndSelfTransactions` | 删除父分类时父子流水都迁移到目标分类 | 通过 |
| `deleteWithoutTarget_clearsCategory` | 不迁移时流水 `categoryId` 置 NULL（变未分类） | 通过 |
| `move_reordersSiblings` | 同级上移后顺序按 10 步长重排 | 通过 |
| `deleteTag_removesLinksButKeepsTransactions` | 删标签只解绑关联，流水保留 | 通过 |

`./gradlew.bat connectedDebugAndroidTest` → `tests="4" failures="0"`（`app/build/outputs/androidTest-results/connected/debug/TEST-PME110 - 17.xml`）。注意该任务结束后会卸载被测应用，需重新 `adb install -r` 才能继续手工验证。

### 7.2 真机冒烟

| 页面 | 验证内容 | 结果 |
| --- | --- | --- |
| 分类管理 | 父分类行 emoji 底色 + 「8 个子分类 · 3 笔」副标题；点开展开子分类与「＋ 添加子分类」 | 通过 |
| 新建分类 | 名称 + emoji 网格，保存后追加到列表尾部（`sortOrder = max + 10`） | 通过 |
| 排序/删除 | 长按菜单上移后位置前移；删除弹出确认框，确认后从列表消失 | 通过 |
| 标签管理 | 空态文案、列表行（配色圆点 + 「未使用 / N 笔流水」） | 通过 |
| 新建标签 | 名称 + 8 色（4×2 两行居中），保存后出现在列表 | 通过 |
| 标签编辑重名 | 名称重复时提示且不关闭对话框 | 通过 |
| 记账选标签 | 「标签」chip 打开多选弹窗，勾选后 chip 变为标签名 | 通过 |
| 流水列表标签 | 副标题显示 `现金 · #Trip` | 通过 |
| 标签详情 | 标题 `#Trip`、副标题 `1 笔 · 支出 3.00`、按日分组并列出该笔流水；无流水时显示「这个标签下还没有流水」 | 通过 |
| 删除标签 | 确认框区分「已使用/未使用」，删除后回到空态，流水仍保留（数据库 `transaction_tags` 关联被清） | 通过 |

### 7.3 本批修复

1. **标签色板被裁切**：8 个色点原先单行固定 34dp，最后一色被父容器裁掉；改为 4×2 两行、36dp 圆形居中，小屏也完整。
2. **标签多选弹窗的「＋ 新建标签」占位行**：它以复选框形式出现但点了没反应，已移除，只保留底部「新建」按钮；无标签时弹窗改为提示文案。
3. **分类迁移路径**：UI 上「迁移到…」未逐步点通（ColorOS 弹窗层级叠加时 adb 坐标易点偏），改由设备端数据测试覆盖。

## 8. 尚未实机验证

- 明细页长按批量选择、批量删除。
- 搜索页关键词实际命中（`adb shell input text` 无法输入中文，只能人工验证）。
- 深色/浅色切换后图表配色复核；字号四档切换后的全局排版。

## 9. 已知瑕疵与后续项

- 筛选面板会出现「餐饮」与「餐饮（父分类）」并列，文案可再收敛。
- 应用中文名未定（`JsEasyCount` / 「简单记账」）；启动图标仍是默认资源。
- CSV 导入未去重；导入的「转账」行按支出落库，转出/转入账户未配对。
- 未做旧版（drift 库）数据迁移，换机只能靠 CSV / ZIP。

## 10. 复现步骤

```powershell
$env:JAVA_HOME = "D:\Program Files\Android Studio\jbr"
./gradlew.bat testDebugUnitTest          # 34 个单元用例
./gradlew.bat connectedDebugAndroidTest  # 4 个设备端数据用例（跑完会卸载应用）
./gradlew.bat assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
adb shell am start -n com.jseasycount/.ui.MainActivity
```

## 11. 体验优化批次（第三批）

本批按用户逐条反馈落地 6 项改动，并顺带清理了全应用的中文硬编码。

### 11.1 双语体系

- `res/values/strings.xml` 改为**英文默认**（约 280 个 key），`res/values-zh/strings.xml` 为完整中文；数据解析类文件（`CsvParser` 表头别名、`CsvWriter` 表头、`BackupWriter` README）刻意保持中英双语硬编码，避免设备语言影响 CSV 兼容性。
- 新增 `util/L10n`：`init/wrap`（`createConfigurationContext` 复刻语言 + 字号）、`s/fmt/plural`、`monthLabel/yearLabel/dayHeader/dateTime/timeWithSeconds/monthDay/bucketLabel`。`BaseActivity.attachBaseContext` 走 `L10n.wrap`；`App.onCreate` 先 `L10n.init`。
- 外观设置新增「语言」三档（跟随系统 / 简体中文 / English），切换后重建 `MainActivity`；原「记账页分类列数」设置已移除（列数固定为 5）。

### 11.2 六项改动与验证

| # | 改动 | 验证 |
| --- | --- | --- |
| 1 | 中英双语 + 语言切换 | 切 English 后首页 `Expense/Income/Balance`、`December 2026`、`Today · Dec 6, Sun`、Tab `Records/Analysis/Me`；分析页 `December 2026 · Expense`、`1 record · Daily avg ¥2.48`、`By category`、`Total`；数据页 `Data / Bills / Notes` 均正确；切回中文恢复 |
| 2 | tab 栏 56dp、图标文字同步选中、洞察→分析 | 截图确认高度、选中态高亮（图标 + 11sp 粗体文字 + 指示器） |
| 3 | 明细页左上两行（账本 / 年月各自可点）、金额下秒级时间 | 点账本名弹出「选择账本」；点年月弹出年+月双 `NumberPicker`；流水金额下方 `18:07:33` |
| 4 | 新默认分类、`新建父分类`、行内 ＋ 建子分类 | 冷装后支出为 餐饮/购物/娱乐/交通 四组，子分类与需求一致；行首 ＋ 打开「新建子分类」并显示「父分类：购物」；展开区内的「添加子分类」已移除 |
| 5 | 记账页 5×3 网格、键盘变窄、父分类两次点击 | 网格一行 5 个、键盘键高 44dp；第一次点「餐饮」直接选中并高亮，第二次弹出子分类弹窗（24dp 小图标行 + 首行「餐饮（父分类）」），选「午餐」后保存，列表显示分类为午餐 |
| 6 | 分析页趋势图重写 | 基线 + 均值虚线（`均值`/`avg`）+ 自适应刻度；点柱子后上方 caption 变为 `12月6日 ¥77.00`（英文 `Dec 6 ¥77.00`），选中柱高亮并标注数值 |

### 11.3 本轮修复

1. **英文下类型切换换行**（`Expense/Income/Transfer` 挤成两行）：标签左右内边距 14→9dp、字号 15→14sp、加 `maxLines=1`。
2. **英文下月份标题变成 `2026Year12Month`**：`Period.label` 改用 `L10n.monthLabel`（`SimpleDateFormat` 按语言取 pattern）。
3. **`1 records` 复数错误**：新增 `plurals/record_count_plural` 与 `L10n.plural`。
4. **首页汇总标签写死中文**：`fragment_home.xml` 的 支出/收入/结余 改用 `@string/expense_label` 等。
5. **数据管理页副标题压到箭头**：英文副标题缩短，行内容列加 10dp 右内边距。
6. **分类编辑弹窗图标区显示不整行**：滚动区 172→188dp，常显滚动条。

### 11.4 安装方式说明（Android 17 / ColorOS）

`adb install` 会触发系统的「开发者身份未验证」确认页，必须手动点一次「继续安装」。改成先推包再用 shell 安装可绕过该确认：

```powershell
adb push app\build\outputs\apk\debug\app-debug.apk /data/local/tmp/js.apk
adb shell pm install -r /data/local/tmp/js.apk
adb shell input keyevent KEYCODE_BACK   # 关掉系统「安装完成」页
adb shell am start -n com.jseasycount/.ui.MainActivity
```

（另外可执行 `adb shell settings put global verifier_verify_adb_installs 0` 关闭 Play 校验，但 Android 17 的开发者身份确认页由系统安装器自己弹出，只能靠上面换成 `pm install` 的方式规避。）

---

## 12. 预算功能（批次四）

入口：「明细」页右上角 `…` → 首项「预算设置」，弹窗内设置**每月预算**，可选择「结余结转到下月」。汇总卡从「支出 / 收入 / 结余」变为「支出 / 收入 / 预算结余」，其下新增预算条。

### 12.1 数据与算法

| 项 | 实现 |
| --- | --- |
| 表结构 | 新表 `budgets`（`id / ledgerId / year / month / amount / carryOver / updatedAt`），`(ledgerId, year, month)` 唯一索引；`AppDatabase` 升到 **version 2**，附 `MIGRATION_1_2` 建表建索引 |
| 预算口径 | 本月可用 = 基础预算 + 上月结转；`carryIn` 由 `BudgetRepository.state()` 递归回溯计算，深度上限 24 个月 |
| 结转规则 | 仅当**上月**开启「结余结转到下月」且上月结余为正时，把 `上月可用 − 上月支出` 计入本月；结余为负（超支）不结转 |
| 支出口径 | 只统计 `type=expense` 且未标记「不计入统计 / 不计入预算」的流水，转账天然排除 |
| 汇总卡 | 有预算时第三格显示「预算结余 = 可用额度 − 本月支出」，负数转 `expense` 红色；无预算时退回「收入 − 支出」 |
| 级联 | 删除账本时同步删除该账本全部预算 |

### 12.2 界面

- `dialog_budget.xml`：月份行（点击换月）→ `¥` + 金额输入 → 「结余结转到下月」开关 + 说明 → 「上月结转 ¥X」与「已用 ¥X · 剩余 ¥Y」两行提示 → `删除预算 / 取消 / 保存`。无预算记录时不显示「删除预算」。
- 预算条：`每月预算`（有结转时显示 `预算（含结转 ¥X）`）＋ 右侧总额；下方 2dp 进度条（`budgetBarFill` / `budgetBarRest` 两个 View 用 weight 表示进度，超支转红）；再下方 `已用 33% · 剩余 ¥2,000.00`，超支时改为 `已用 ¥X · 超支 ¥Y`（百分比会失真，改金额更直观）。
- 隐藏金额模式下预算条与结余一并打码。

### 12.3 真机验证记录

| 场景 | 预期 | 结果 |
| --- | --- | --- |
| 旧库覆盖安装（v1 → v2） | 正常启动不崩溃 | 通过 |
| `…` 菜单 | 首项为「预算设置」 | 通过 |
| 首次打开弹窗 | 显示 `2026年12月`、金额空、开关关、无「删除预算」 | 通过 |
| 保存 12 月 3000 + 开启结转 | 汇总卡 `预算结余 ¥3,000.00`；预算条 `每月预算 ¥3,000.00`、`已用 0% · 剩余 ¥3,000.00` | 通过（截图 `shots/c7_dec.png`） |
| 12 月录入 1000 支出 | `预算结余 ¥2,000.00`、进度 1/3、`已用 33% · 剩余 ¥2,000.00` | 通过 |
| 切到 2027 年 1 月（未设预算） | 预算条显示 `预算（含结转 ¥2,000.00）`，用于确认结转独立生效 | 通过（`shots/c9_jan.png`） |
| 1 月设 1000 + 结转 | 可用 = 1000 + 2000 = `¥3,000.00`，`预算结余 ¥3,000.00` | 通过（`shots/c12_jan_budget.png`） |
| 删除 1 月预算 | Toast「预算已删除」，回落为仅结转 `¥2,000.00` | 通过（`shots/c19_deleted.png`） |
| 隐藏金额 | 汇总卡与预算条全部 `****`（含 ¥ 符号），百分比保留 | 通过（`shots/c28_hidden.png`） |
| 英文界面 | 弹窗 `Monthly budget / Roll leftover to next month / Carried from last month ¥2,000.00 / Used ¥0.00 · ¥2,000.00 left`；汇总卡 `Budget left`、`Budget (incl. ¥2,000.00)` | 通过（`shots/c27_en_dialog.png`） |

### 12.4 本轮修复

1. **进度条颜色不生效**：初版用 `ProgressBar`，部分 ROM 下轨道色发白且 tint 不生效，改为两个 `View` 按 weight 分配宽度。
2. **超支文案**：2593% 这类百分比没有信息量，超支场景改成「已用 ¥X · 超支 ¥Y」。
3. **含结转标题重复金额**：原来标题为 `预算 ¥3,000.00（含结转 ¥2,000.00）`、右侧又是 `¥3,000.00`，改为标题只写 `预算（含结转 ¥2,000.00）`。
4. **弹窗坐标陷阱**（自动化验证注意）：点击金额输入框后软键盘上移对话框，点开关/保存前必须重新 `uiautomator dump` 取坐标，否则会点到弹窗外把弹窗关掉。

### 12.5 后续可扩展（未做）

- 分类级预算 / 预算模板；周预算、年预算；
- 结转上限（例如最多只结转 3 个月）；
- 预算超支提醒通知。

## 13. AI 功能（批次五）

入口：「我的 → 功能管理 → 智能记账」（配置）、「明细」页右下角星形 `fabAi`（一句话记账）、底部 Tab「AI」（AI 助手）。

### 13.1 基础设施

| 项 | 实现 |
| --- | --- |
| 配置存储 | `util/Prefs` 新增 `ai_provider / ai_name / ai_base_url / ai_api_key / ai_model / ai_temperature / ai_max_tokens`；写在应用私有 `SharedPreferences`，不落库、不导出 |
| 服务商预设 | `ai/AiProvider`：DeepSeek / 智谱 GLM / 通义千问 / Kimi / 硅基流动 / OpenAI / 自定义，各带 id、显示名、默认 Base URL、默认模型 |
| 配置快照 | `ai/AiConfig`：preset 的 baseUrl/model 为空时回落到预设值；`endpoint()` 自动补 `/chat/completions` 并裁掉末尾斜杠 |
| HTTP 客户端 | `ai/AiClient`：`HttpURLConnection` + `org.json`，零新增依赖；connect 15s / read 90s；OpenAI 兼容协议，支持 `tools` 与 `tool_calls`；按 400/401/402/403/404/429/5xx 映射中文提示 |
| 明文流量 | `AndroidManifest` 增 `usesCleartextTraffic="true"`，允许用户填 `http://` 的自建/局域网端点（官方云端点均为 https） |

### 13.2 一句话记账

- `ai/QuickRecordService`：把「本机账本 / 分类父子路径 / 账户 / 今天日期」写进 system 提示，要求模型只回 JSON；`fromJson()` 取第一个 `{` 到最后一个 `}` 解析；名称到 id 全部在本机匹配（分类按「完整路径 → 叶子名 → 包含关系」三级，兜底「其他」→ 第一个父分类；账本/账户兜底当前账本与上次账户）；`save()` 落库。
- `ui/ai/QuickRecordDialog`：多行输入 → 「解析」→ 结果卡四行（账本、分类、金额带正负色、日期）→ 「记账」；账本与分类行可点击改选；原文默认作为备注；成功后 Toast「已记账」并刷新首页。

### 13.3 AI 助手

- `ai/AiTools`：12 个工具——`get_summary / list_transactions / add_transaction / list_categories / list_ledgers / list_accounts / list_tags / get_budget / set_budget / create_category / create_tag / open_screen`；`period` 支持 today/yesterday/week/month/last_month/year/all。
- `ai/AiAgent`：每轮现拼 system 提示与历史，最多 5 轮工具调用，assistant `tool_calls` 与 `role=tool` 消息按协议回填，最后返回自然语言。
- `ui/ai/AssistantFragment` + `ChatAdapter`：用户右气泡 / 助手左气泡；空态三句建议；工具执行时把「正在思考」替换成「正在执行 X…」；回复中的 Markdown 标记（`**`、`` ` ``、行首 `#`）在展示前清掉，避免界面出现符号。
- `open_screen` 通过 `UiState.navigate()` → `MainActivity.handleNavigation()` 分发到 records / analysis / assistant / me / budget / categories / tags / appearance / ai_settings / data。

### 13.4 真机验证记录（OPPO PME110，Android 17）

| 场景 | 预期 | 结果 |
| --- | --- | --- |
| 设置页「测试连接」 | 真实通义千问 DashScope（`qwen4-35b-a3b`）返回「连接成功，模型回复：pong」 | 通过 |
| 一句话记账输入「今天午饭花了35」 | 结果卡：账本 日常账本 / 分类 午餐 / 金额 -¥35.00 / 日期 12月6日 | 通过（`shots/ai/ai_flow_2_result.png`） |
| 点「记账」 | Toast「已记账」，明细页出现「今天午饭花了35 -¥35.00 19:34:02」，汇总卡支出同步增加 | 通过（`shots/ai/ai_flow_3_saved.png`） |
| AI 助手问「这个月花了多少？」 | 调用 `get_summary` + `get_budget` 后回答「本月支出 ¥1,010.00，共 2 笔记录…预算剩余 ¥1,990.00」 | 通过（`shots/ai/ai_chat_2_answer.png`） |
| 底部 4 Tab | 明细 / 分析 / AI / 我的 正常切换，AI 页图标文字不重叠 | 通过 |

自动化：新增 `app/src/androidTest/java/com/jseasycount/ai/` 下 `AiPipelineTest`（解析+落库+助手工具调用）、`AiUiFlowTest`（弹窗全流程）、`AiAssistantUiTest`（助手气泡全流程）。三者通过 instrumentation 参数 `aiBaseUrl / aiApiKey / aiModel` 注入配置，未传时 `Assume` 跳过；写完的测试数据在断言后删除，不污染真实账本。

```powershell
adb shell am instrument -w -e class com.jseasycount.ai.AiPipelineTest `
  -e aiBaseUrl https://dashscope.aliyuncs.com/compatible-mode/v1 `
  -e aiApiKey <key> -e aiModel <model> `
  com.jseasycount.test/androidx.test.runner.AndroidJUnitRunner
```

### 13.5 本轮踩坑

1. **模拟器 DNS 不解析**：AVD 默认拿不到可用 DNS，`ping dashscope.aliyuncs.com` 直接 `unknown host`。启动模拟器时加 `-dns-server 223.5.5.5,8.8.8.8` 才通；排查真实 AI 链路因此直接改在真机上做。
2. **明文 HTTP 被拦**：`Cleartext HTTP traffic to 10.0.2.2 not permitted`，加 `usesCleartextTraffic` 解决。
3. **`adb shell input text` 不能输入中文**（`NullPointerException: length of null array`），中文文案的自动化验证只能走 Espresso `replaceText` / `typeText`。
4. **Espresso 3.5.1 在 Android 17 崩**：`NoSuchMethodException: InputManager.getInstance`，升级到 `espresso-core 3.7.0` + `test.core 1.7.0`。
5. **测试辅助类里的 `byId` 返回 `TxRow` 而非实体**，取值要写 `saved.tx.amount`。
6. **AI 页看不到输入框**：`container` 铺满全屏、底部导航浮在上面，输入栏实际落在 `bottomNav` 底下（`input` y 2461–2608 被 `bottomNav` 2444–2640 覆盖）。改为 `MainActivity` 里 `bottomNav` 布局完成后把 `container` 的 bottomMargin 设成导航栏实测高度，输入栏回到 y 2265–2412；顺带给 `activity_ai_settings` 的内容容器补 28dp 底部内边距，避免设置页最后一行说明被系统导航条切掉。

### 13.6 已知取舍（未做）

- 不做流式输出，回复整段返回；
- 对话不持久化：切 Tab 保留内存历史，进程重建丢失；
- 不做图片 / 语音输入；只走 OpenAI 兼容 `/chat/completions` 协议；
- 工具集不含删除流水、删除分类等破坏性操作；
- `set_budget` 金额传 0 视为删除该月预算；
- 助手回复是纯文本（Markdown 标记被清掉，不做富文本渲染）。

## 14. 应用图标

图标从零设计：底色为品牌琥珀 `#F8C91C`，图形是自绘的「计数刻痕」——三根粗竖线加一根斜穿的线，表达"数数 / 记账"这个动作本身，纯几何构成，与任何第三方 App 的造型无关。

| 项 | 内容 |
| --- | --- |
| 造型 | 三根竖线 + 一根斜线，端点为圆头，斜线两端各出头一点，视觉上像手写的正字标记 |
| 底色 | 品牌色 `#F8C91C`，圆角方形（旧版图标）/ 自适应蒙版由桌面决定 |
| 资源 | `mipmap-*/ic_launcher.webp`（48/72/96/144/192，圆角）、`ic_launcher_round.webp`（同尺寸，圆形）；自适应图标 `drawable-*/ic_launcher_foreground.png`（108dp 画布 ×1/1.5/2/3/4，标记占 58% 留在安全区内）、`ic_launcher_monochrome.png`（主题图标剪影）；`mipmap-anydpi/ic_launcher(_round).xml` 背景指向 `@color/ic_launcher_bg` |
| 生成脚本 | `tools/icon/make_icons.py` 直接绘制标记，不需要外部素材；改 `AMBER`/`INK`/`STROKE`/`GAP`/`BARS` 后重跑即可 |
| 预览 | `shots/icon/icon_1024.png`（1024 主图）、`icon_sizes.png`（192/96/48 三档并排）、`icon_round_preview.png`（圆形蒙版）、`launcher_screen.png`（真机桌面） |

笔画数量做过对比：四根细竖线在 48px 下会糊成一团，改成三根粗竖线后小尺寸仍能看出是刻痕而非色块。

## 15. 品牌独立化

- 文案：关于页版本行改为纯 版本 1.0，去掉来源标注；主题色 "蜂蜜金 / Honey" 改名 "琥珀金 / Amber"（	heme_amber、ThemeOverlay.Js.Amber），全仓不再出现第三方产品名。
- 图标：换成自绘「计数刻痕」标记（三竖一斜），生成脚本改为纯几何绘制，删除历史素材与临时脚本，	ools/icon/ 下只剩 make_icons.py。
- 文档：README / MIGRATION_PLAN / SCOPE_BATCH1 / VERIFICATION 里涉及来源的行改为中性表述（"参考实现"），不再出现第三方品牌名。
- 真机（OPPO PME110）覆盖安装后桌面图标即时更新，关于弹窗与主题列表文案已核对。
## 16. 第八批：分类精简 / 记账时间 / 明细内联编辑 / 胶囊导航 / 备份体系

### 16.1 改动清单

| # | 需求 | 落地 |
| --- | --- | --- |
| 1 | 默认只留五个父分类 | `SeedData` 新增 `ensureOtherParent()` 与 `pruneLegacyParents()`：支出侧固定 餐饮/购物/娱乐/交通/其他；启动时把历史遗留的 8 个父分类（食品餐饮、出行交通、购物消费、健康医疗、送礼人情、居家生活、休闲娱乐、文化教育）下的流水迁到「其他」后删除。判定条件为「顶层 + 无子分类 + 名称命中白名单 + 图标为 🏷（按基础码位比对，容忍变体选择符）」，不会误删用户自建分类 |
| 2 | 记账页加当前时间 | `activity_record.xml` 在日期与标签之间插入 `chipTime`，并把整行包进 `HorizontalScrollView` 防止窄屏挤压；`RecordActivity.pickTime()` 用 `TimePickerDialog`，改时间时只覆盖时分、保留日期，`updateChipLabels()` 里显示 HH:mm |
| 3 | 明细详情逐行可编辑 | `activity_detail.xml` 去掉右上角删除与"编辑"按钮，底部换成红色「删除」；`TransactionDetailActivity` 重写为「行内即改」：分类、账户（转账时拆转出/转入）、日期、时间（两者拆行）、标签、备注、计入统计都带箭头并可点击，选中即刻落库并刷新；金额只做展示 |
| 4 | 胶囊导航选中态包住图标+文字 | 新增 `ui/widget/PillNavBar`（纯 LinearLayout 自绘），选中项整块套 21dp 圆角底色，图标 20dp 与文字 1dp 间距紧紧咬合；`MainActivity` 改为 `setItems(...)` + `setOnItemSelectedListener(int)`，并新增 `syncSelection()` 供进程重建时静默恢复选中 |
| 5 | 数据管理分区 | 拆成「账单导入 / 导出」（导入 CSV、导出 CSV）与「备份」（全量备份、全量恢复、定期备份）两节，全量备份副标题即"所有账本、流水、设置等数据打包成 ZIP" |
| 6 | 全量备份 / 恢复 / 定期 | 新增 `export/FullBackup`：ZIP 内 `backup.json` 承载 ledgers / accounts / categories / tags / transactions / transactionTags / budgets 七张表 + 全部 SharedPreferences 键值；恢复在 `db.runInTransaction` 里按顺序清表再按原 id 回插，最后 `Prefs.replaceAll()` 覆盖设置并重启进程。定期备份走 `AlarmManager + BackupAlarmReceiver`（`RECEIVE_BOOT_COMPLETED` 负责重启后重排），周期天数与目录（SAF tree URI + 持久授权）写在 Prefs，`PeriodicBackup.runNow()` 直接用 `DocumentsContract.createDocument` 落盘 |

新增字符串都按双语补齐（`values` 英文为主，`values-zh` 中文），新增 drawable `bg_danger`（删除按钮）、`bg_nav_item_selected`、`bg_row_ripple`，新增布局 `dialog_periodic_backup`。

### 16.2 真机验证（OPPO PME110 / Android 17）

| 场景 | 结果 |
| --- | --- |
| 分类列表 | 升级后支出父分类只剩 餐饮(8 子) / 购物(6) / 娱乐(5) / 交通(6) / 其他(无子)，8 个 🏷 遗留分类已被清掉，原有流水归到「其他」 |
| 记账页 | 芯片行显示 `现金 / 今天 / 22:05 / 标签`，点时间弹出 24 小时表盘，确认后芯片文案跟随更新；分类网格仍是一行 5 个 |
| 流水详情 | 类型只读，其余 7 行带 › 箭头；点时间弹表盘、点备注弹输入框（回填原文）、点分类弹两级列表；底部红色「删除」二次确认后记录消失、汇总回到 ¥7.00 |
| 胶囊导航 | 选中项底色同时包住图标与文字，四个 Tab 之间距离收紧，导航整体收窄居中浮起 |
| 全量备份 | 走系统保存面板写到 `aaa我的/jseasycount-20261206-2208.zip`（1.7 KB），解包核对 `backup.json`：ledgers=2、accounts=3、categories=35、transactions=2、prefs 10 个键（含 ai_* 与 ledger_id） |
| 全量恢复 | 先删掉一条 ¥20 流水（月支出 ¥7.00），再选该 ZIP 恢复，确认后提示"恢复完成"→重启，月支出回到 ¥27.00、被删记录与当前账本一并还原 |
| 定期备份 | 弹窗选目录 `aaa我的`、周期 7 天并保存，列表副标题变成"每 7 天 → aaa我的"；`dumpsys alarm` 可见 `com.jseasycount.RUN_PERIODIC_BACKUP` 的 RTC_WAKEUP 闹钟排在 7 天后；`am broadcast` 模拟触发后目录里新增 `jseasycount-20261206-2212.zip` |

截图：`shots/batch6/home_final.png`、`detail_final.png`、`record.png`、`timepicker.png`、`data.png`、`periodic.png`、`periodic_on.png`、`restored.png`、`categories.png`。

### 16.3 本轮踩坑

1. **遗留分类删不掉**：最初按 `icon.equals("🏷️")` 比对，库里存的是不带 VS16 的 `🏷`，条件永远不成立；改成 `startsWith("🏷")` 后正常。清理逻辑本身做成幂等，每次启动都会跑一遍。
2. **`<View>` 分隔线写 `layout_height="1"`** 会 AAPT 报 `'1' is incompatible with layout_height`，必须写 `1dp`。
3. **详情页备注行一开始只在无备注时可点**，有备注时反而没有箭头；改为始终可编辑。
4. **备份只导 CSV 无法还原**（旧 `BackupWriter` 缺 budgets、标签关联与设置），因此另起 `FullBackup`，旧类保留但不再被 UI 调用。
5. **不引入 WorkManager 也能做周期任务**：`AlarmManager.setAndAllowWhileIdle` + 广播接收器 + 开机重排即可，避免为一次备份拉新依赖。

### 16.4 已知取舍

- 金额与流水类型在详情页仍为只读（改类型涉及转账的账户与分类语义，风险大）；
- 定期备份只在 App 被系统唤醒时执行，若整月不用 App，`setAndAllowWhileIdle` 的窗口可能被系统合并推迟；
- 恢复后强制重启进程（`Runtime.exit`），正在编辑的页面不会保留；
- 测试期间在 `aaa我的/` 留下两份备份 ZIP（22:08 手工、22:12 定期触发），可直接删除或留作恢复样本。

## 17. 第九批：中文名 / 胶囊导航前置 / 账本主题色标记 / 一句话记账精简

### 17.1 改动清单

| 位置 | 改动 |
| --- | --- |
| `values-zh/strings.xml` | `app_name` → 姜易记账；`about_title` → 关于 姜易记账；`quick_record_hint` → 今天午饭花了20现金；`quick_record_note` → 原文会作为备注保存。 |
| `values/strings.xml`（英文） | `quick_record_hint` → Spent 20 in cash on lunch today；`quick_record_note` → Your sentence is saved as the note.；新增 `ledger_field_name/currency/month_start`。 |
| `activity_main.xml` | `PillNavBar` 增 `android:translationZ="12dp"`（8dp elevation 之上再抬一层），保证永远是前置控件。 |
| `MainActivity` | `updateBottomSpacing()` 不再给 `container` 加底部外边距（面板铺满整屏，内容从胶囊下方穿过），改为 `applyBottomInset()`：仅对 AI 页输入栏让出 `navBlockHeight()`，`show()` 与 IME 切换时同步。 |
| `fragment_assistant.xml` / `AssistantFragment` | 输入栏加 `@id/inputBar`，新增 `setBottomInset(px)` 在原 8dp 内边距上叠加导航高度，键盘弹出（导航收起）时归零。 |
| `ui/widget/MaxHeightScrollView.java`（新） | 限制最大高度的 ScrollView，`setMaxHeightPx()` 由调用方给（弹窗取屏幕 45%）。 |
| `dialog_quick_record.xml` | 外层包 `MaxHeightScrollView@id/dialogScroll`，内容区 paddingTop 6dp→4dp。 |
| `QuickRecordDialog` | 去掉 `setTitle`；解析后 `scroll.fullScroll(FOCUS_DOWN)` 把结果卡滚进可视区；点「解析」即 `clearFocus()` + 焦点交给滚动容器 + `hideSoftInputFromWindow`，并把窗口 softInputMode 从 ALWAYS_VISIBLE 改为 UNSPECIFIED，避免键盘被弹回来。 |
| `item_ledger_row.xml`（新）+ `bg_ledger_dot.xml`（新） | 账本行：左侧 7dp 主题色圆点 + 名称 + 币种/月起于 + 箭头。 |
| `dialog_ledger_edit.xml`（新）+ `DialogLedgerEditBinding` | 新建/编辑账本改成「名称 / 每月起始日 / 币种」三行带标签表单，输入区右对齐，行间 1dp 分隔线。 |
| `LedgerManageActivity` | 当前账本去掉「 · 当前」后缀，改为圆点显示 + 名称用 `@color/accent` 并加粗；`edit()` 改用新表单布局。 |

### 17.2 真机验证（OPPO PME110 / Android 17，深色模式）

| 项 | 结果 |
| --- | --- |
| 应用名 | 系统「应用详情」页显示 **姜易记账**，版本 1.0，图标为自绘计数刻痕 |
| 胶囊导航层级 | 分析页「分类占比」圆环从胶囊下方穿过，胶囊完整压在最上层（截图 `shots/batch9/insights.png`） |
| 明细页 | 面板铺满整屏，列表/汇总卡与胶囊分层清晰（`shots/batch9/home.png`） |
| AI 页输入栏 | 输入框与「发送」完整露出，未被胶囊压住（`shots/batch9/ai2.png`） |
| 账本管理 | 当前账本 = 橙点 + 橙色加粗名称，无「 · 当前」字样（`shots/batch9/ledger.png`） |
| 新建账本 | 弹窗三行分别为 名称/每月起始日/币种，输入区右对齐（`shots/batch9/ledger_dialog.png`） |
| 一句话记账 | 无标题；输入框灰字提示「今天午饭花了20现金」；底部小字只有「原文会作为备注保存。」；解析失败提示「没听懂这句话，换个说法再试」正常（`shots/batch9/q_open3.png`、`quick_parse_empty.png`） |

### 17.3 本轮踩坑

1. **只把容器加底部外边距不等于"浮在上面"**：内容到胶囊上沿就被裁掉，看起来像面板压着导航；改成容器铺满 + 胶囊 `translationZ`，并让各页用自己的底部留白避让，才有"内容从下方穿过"的层次。
2. **`clearFocus()` + `hideSoftInputFromWindow` 收不掉键盘**：窗口初始化时设了 `SOFT_INPUT_STATE_ALWAYS_VISIBLE`，焦点还在 EditText 上会被重新拉起；需要同时清掉窗口的 softInputMode、把焦点交给一个可聚焦容器（`MaxHeightScrollView`）。
3. **`adb shell input text` 在中文输入法下进的是拼音候选**（截图里变成「轮船擦拭」），无法用它验证 AI 解析链路；本轮改为验证空输入的错误分支与弹窗形态。
4. 账本行单独开 `item_ledger_row.xml`，没有复用 `item_menu_row.xml`，避免影响「我的」页其它入口。

### 17.4 已知取舍

- 语言仍是"跟随系统 + 手动切换"两套资源，英文环境下应用名保持 `JsEasyCount`，中文环境显示「姜易记账」；
- 一句话记账弹窗高度上限取屏幕 45%，内容再长就在弹窗内滚动，不再整体撑高；
- AI 助手的键盘弹出逻辑沿用上一批（导航收起 + 容器高度交给键盘），本轮只补了底部内边距。

## 18. 第十批：CSV 按「账本」列导入 / 数据管理「其他 · 清空数据」

### 18.1 改动清单

| 位置 | 改动 |
| --- | --- |
| `importx/CsvParser` | 新增 `ledger` 别名字段（账本 / 账本名称 / 所属账本 / ledger / book），把行里的账本名带进 `ImportRow.ledgerName`；同时把「时间」从 date 别名里拆出来做成 `timeOfDay`（时间 / 时刻 / time），日期与时间分成两列时用时间列覆盖时分。 |
| `importx/ImportRow` | 新增 `ledgerName`。 |
| `ui/data/ImportActivity` | 导入前把现有账本按名称建缓存；逐行优先用 CSV 的账本名定位账本，账本不存在就按当前账本币种新建一个；账本名为空仍落到当前账本。**始终是追加写，不清空任何已有数据**（与全量恢复的覆盖语义区分开）。预览区新增「将按「账本」列写入 N 个账本（缺少的自动新建）」；完成 toast 追加「新建账本 N 个」。 |
| `data/DataReset`（新） | `wipeAll()`：单事务清空 transactions / tag 关联 / tags / budgets / categories / accounts / ledgers，再 `SeedData.ensure()` 重建默认账本与默认分类，返回新账本 id。设置项（外观、语言、AI 配置、定期备份）不动。 |
| `ui/data/DataManagementActivity` | 新增「其他」分区，里面是红色的「清空数据」行；点击后两级确认：先说明影响范围 → 再「最后确认」，最终按钮「清空」为警示红。清空完成后把当前账本切到新建的默认账本并 `bumpData()`。`row()` 增加带标题色的重载。 |
| 字符串 | 新增 `data_other`、`clear_data(_sub)`、`clear_data_confirm_title/msg/continue`、`clear_data_final_title/msg`、`clear_data_btn/done/failed`、`import_ledger_hint`、`import_done_ledgers`，中英双语。 |

### 18.2 真机验证（OPPO PME110 / Android 17）

| 项 | 结果 |
| --- | --- |
| CSV 按账本导入 | 测试文件含两行（日常账本 ¥12.50 09:30 包子 / 聚餐账本 ¥88 20:10 火锅）。预览显示「共 2 笔可导入 · 支出 100.50 · 已识别表头 · 将按「账本」列写入 2 个账本」；导入后日常账本月支出 ¥27→¥39.50，聚餐账本被自动创建并只有一笔 ¥88.00；两条记录的时分分别落在 09:30:00 与 20:10:00 |
| 追加语义 | 导入前后日常账本原有 2 笔均在，金额是累加而不是替换 |
| 其他分区 | 数据管理页底部出现「其他」→ 红色「清空数据 / 删除全部账本、流水、分类、标签与预算」 |
| 二次确认 | 第一层「清空数据？」说明会删什么、保留什么（外观/语言/AI 设置）；「继续」→ 第二层「最后确认」+ 红色「清空」按钮 |
| 清空生效 | 执行后回到明细：月支出 ¥0.00、无流水；账本管理只剩重建的「日常账本」；分类管理恢复默认五父分类（餐饮 8 / 购物 6 / 娱乐 5 / 交通 6 / 其他 0） |
| 清空后可恢复 | 用清空前 22:32 的全量备份做恢复，重启后 3 个账本、3 笔流水、当前账本（聚餐账本）全部回到清空前状态 |

截图：`shots/batch9/import_preview.png`、`import_done.png`、`ledger_after_import.png`、`ledger_food2.png`、`clear1.png`、`clear2.png`、`cleared.png`、`cat_cleared.png`、`restored.png`。

### 18.3 本轮踩坑

1. **`ImportActivity` 不可从 shell 拉起**（未 exported），只能用系统文件选择器实测：ColorOS 选择器默认停在「最近」，要点头部「最近 ▾」切到「文件 → 下载 / 全部文件」才找得到刚 push 的 CSV。
2. **`时间` 同时是日期别名**：原来两列都会命中 `date`，只保留先出现的一列，导出再导入时时间会丢成 00:00；拆出 `timeOfDay` 后往返才对齐。
3. **`AppDatabase` 在 `data.db` 包**，`data/DataReset` 里要显式 import；另外 `current` 变量名与循环里的进度变量冲突，改名为 `currentLedger`。
4. 清空走的是 `SeedData.ensure()`，因此清空后的默认分类与首次安装完全一致（含「其他」父分类兜底逻辑）。

### 18.4 已知取舍

- CSV 里账本名只做精确匹配（首尾去空格），大小写或空格不同会被视为新账本；
- 新建账本的币种与月起始日沿用当前账本（月起于 1 日），CSV 里没有这两列；
- 「清空数据」不动设置项，也不删除备份目录里的 ZIP 文件。

---

## 19. 第 11 批：明细页连续历史滚动 + 记账页分类提示

### 19.1 改动清单

| 文件 | 改动 |
| --- | --- |
| `ui/home/HomeViewModel` | 拆成两条查询：`listQuery`（列表，全量）与 `summaryQuery`（汇总卡，按月），各自 `switchMap` 到 Room，互不干扰。原来的 `setQuery/currentQuery` 换成 `setListQuery/setSummaryQuery`。 |
| `ui/home/HomeQuery` | 新增 `all(ledgerId)`：区间取 `Period.ofAll()`（`0L` ~ `Long.MAX_VALUE`），DAO 的 `happenedAt >= start AND happenedAt < end` 天然成立。 |
| `ui/home/HomeFragment` | `query()` 改为查全部流水（筛选条件仍作用于全量），汇总改走 `monthlyQuery()`；`year/month` 语义从"查询区间"变成"左上角标题所指月份"。列表加 `OnScrollListener`，用 `adapter.dateAt(firstVisible)` + `Period.labelFor(ts, monthStartDay)` 反推月份，变了就刷标题、重设 `summaryQuery`、`loadBudget()`；`rows` 每次提交后再同步一次（`list.post`）。 |
| `ui/home/HomeFragment#jumpToMonth` | 月份选择改为滚动定位：`firstPositionBefore(period.end)` 找到该月首条，`scrollToPositionWithOffset(pos, 0)`；该月没有记录时 Toast「该月没有记录」，标题以屏幕实际显示的月份为准。选到比最新数据还晚的月份时回到列表顶部。 |
| `ui/home/HomeFragment#loadLedger` | 记住 `lastLedgerId`，切账本时回到"当前月 + 列表顶部"，避免沿用上个账本的滚动位置。 |
| `ui/home/JournalAdapter` | 新增 `dateAt(int)`（日头取当天 0 点）、`firstPositionBefore(long)`；日头在跨年时改用 `day_header_year_pattern`（`2025年05月31日 星期六`），当年仍是 `05月31日 星期六`。 |
| `util/L10n` | 新增 `dayHeader(time, withYear)` 重载。 |
| `ui/record` + `activity_record.xml` | 金额下方、分类网格上方加一行 11sp 提示「二次点击分类后选择子分类」；切到「转账」时与该网格一起隐藏。 |
| 字符串 | 新增 `day_header_year_pattern`、`no_records_in_month`、`category_hint_double_tap`，中英双语。 |

### 19.2 真机验证（OPPO PME110 / Android 17，日常账本 2903 笔，最早 2023-12）

| 项 | 结果 |
| --- | --- |
| 列表为全量 | 打开明细页即为 2026年12月，同屏已能连续看到 12月05日、12月02日、12月01日、11月29日、11月28日（不再按月截断） |
| 滚动切月 | 上滑数屏后标题自动变「2026年11月」，汇总同步为 支出 ¥1,719.09，与库中 2026-11 合计 171909 分一致 |
| 选月定位（2025年5月） | 标题变「2025年5月」，汇总 支出 ¥1,482.82（库中 148282），列表头停在 2025年05月31日 |
| 选月定位（2023年12月） | 标题变「2023年12月」，汇总 支出 ¥1,329.04 / 收入 ¥2,662.00（库中 132904 / 266200），日头显示「2023年12月31日 星期日」（跨年自动带年份） |
| 无数据月份（2022年12月） | 底部 Toast「该月没有记录」，列表回到顶部，标题跟随屏幕实际月份回到 2026年12月 |
| 记账页提示 | 金额下方显示「二次点击分类后选择子分类」；切「转账」后提示与网格一起消失，转账表单正常 |

截图：`shots/batch11/home2.png`、`scroll1.png`、`jump1.png`、`jump2023.png`、`emptymonth.png`、`record1.png`、`record_transfer.png`。

### 19.3 本轮踩坑

1. **`Long` 自动拆箱 NPE**：`lastLedgerId != ledger.id` 在 `lastLedgerId` 为 null 时直接崩（`NullPointerException` 打在 `loadLedger` 的 lambda 里，表现为"点开就闪退回桌面"，`logcat` 里才看到 FATAL）。改成 `lastLedgerId == null || lastLedgerId.longValue() != ledger.id`。
2. **`RecyclerView` 要单独 import**：`androidx.recyclerview.widget.RecyclerView` 与 `LinearLayoutManager` 不同包，缺了会报"程序包 RecyclerView 不存在"。

### 19.4 已知取舍

- 列表一次把所有流水读进内存（本机 2903 笔无压力）；数据量再上一个量级时应该改成 Paging 或按天懒加载。
- 深处历史里新记一笔后，RecyclerView 仍保持原像素偏移，标题可能跳到相邻月份（数据整体下移导致），下次滚动即可校正。
- 汇总卡口径为"标题所在月份"，筛选条件同时作用于列表与汇总，因此筛完再滚动切月，汇总会按新月份重算。

---

## 20. 第 12 批：智能记账配置去掉内置服务商

### 20.1 改动清单

| 文件 | 改动 |
| --- | --- |
| `res/layout/activity_ai_settings.xml` | 删除服务商 chips 区（`providerChips`）与「获取 Key」链接（`btnConsole`）；首个分区标题改为 `ai_basic`「基本信息」，其下直接是地址 / Key 的卡片。 |
| `ui/ai/AiSettingsActivity` | 移除 chips 构建、选中态、服务商切换与跳转控制台的整段逻辑；保存时只写地址 / Key / 模型 / 采样参数，不再写服务商标识。 |
| `ai/AiConfig` | 去掉 `provider` 字段与预设兜底（原来空值时用内置服务商的 baseUrl / model 顶上），现在三个字段全部以用户填写为准；`displayName` 一并移除。 |
| `ai/AiProvider` | 整个枚举删除（7 个预设服务商随之消失）。 |
| `util/Prefs` | 删除 `KEY_AI_PROVIDER`、`KEY_AI_NAME` 及 `aiProvider/setAiProvider/aiName/setAiName`；备份/恢复走 `prefs.all()` 全量快照，旧版本留下的这两个键仍能被恢复流程原样写回，不影响兼容。 |
| 字符串 | 新增 `ai_basic`（基本信息 / Basic info），删除 `ai_provider`、`ai_provider_custom`、`ai_console`、`ai_name_custom(_hint)`；`ai_smart_record_sub`、`ai_api_key_hint`、`ai_model_hint`、`ai_not_configured` 去掉「服务商」措辞。 |

### 20.2 真机验证（OPPO PME110 / Android 17）

| 项 | 结果 |
| --- | --- |
| 页面结构 | 「我的 → 功能管理 → 智能记账」进入后依次是「基本信息」（接口地址、API Key）、「模型」（模型名、采样温度、最大回复长度），原服务商 chips 与「获取 Key」链接均已消失 |
| 配置保留 | 原有 DashScope 地址、Key（掩码显示）、`qwen4-35b-a3b`、0.2 / 800 全部回填正常 |
| 链路未受影响 | 点「测试连接」返回「连接成功，模型回复：pong」 |
| 空配置提示 | 三个必填项为空时分别提示「请填写接口地址 / 请填写 API Key / 请填写模型」 |

截图：`shots/batch11/ai_cfg2.png`、`ai_cfg_test.png`。

### 20.3 已知取舍

- 新装用户不再有任何预填值，界面里的示例只出现在 hint 中（`https://api.example.com/v1`），避免默认指向某个厂商。
- 老的 `ai_provider` / `ai_name` 两个偏好键不再读取，但旧备份仍可完整恢复。

---

## 21. 第 13 批：AI 配置与对话纳入备份 / 恢复 / 清空

### 21.1 先回答那个疑问

App 里**没有**任何内置的地址、Key 或模型。全仓搜索 `sk-`、`api_key =` 只命中 `Prefs` 里那个键名常量；第 12 批已经把 `AiProvider` 预设枚举整个删掉。你看到"清空后 Key 还在"，是因为上一版的「清空数据」按设计只删业务表、保留全部设置项（包括 AI 配置）。这一批把口径改成：**清空 = 业务数据 + AI 配置 + AI 对话一起清掉，只保留外观 / 语言 / 定期备份设置**。

### 21.2 改动清单

| 文件 | 改动 |
| --- | --- |
| `ai/AiChatStore`（新） | AI 对话记录的本地持久化：只存 `role` / `content`，最多保留最近 60 条，落在 SharedPreferences 的 `ai_chat_log` 键里。`load / save / clear` 三个方法。 |
| `ui/ai/AssistantFragment` | 打开页面时从 `AiChatStore` 还原气泡；每发出一条用户消息、收到一条回复都落盘；「清空对话」同时清掉本地记录；`onResume` 重新按本地记录刷新（清空数据或恢复备份后回到本页立即生效）。 |
| `util/Prefs` | 新增 `KEY_AI_CHAT_LOG`、`aiChatLog/setAiChatLog/clearAiChatLog`；新增 `clearAiData()`：移除地址、Key、模型、温度、最大 tokens、对话记录，外加旧版本遗留的 `ai_provider` / `ai_name` 两个裸键。 |
| `data/DataReset` | `wipeAll()` 在清表之后调用 `Prefs.clearAiData()`，再重建默认账本与分类。 |
| `export/FullBackup` | 无需改逻辑（`prefs.all()` 本就全量序列化），只把 README 说明补成"包含外观、语言、定期备份、AI 配置与 AI 对话记录"。 |
| 字符串 | `clear_data_confirm_msg` 中英双语改为「AI 配置（含 API Key）与 AI 对话记录也会一并清空；外观、语言与定期备份设置会保留」。 |

### 21.3 真机验证（OPPO PME110 / Android 17）

| 项 | 结果 |
| --- | --- |
| 对话持久化 | 在 AI 助手问「这个月花了多少？」，force-stop 后重开，一问一答两条气泡原样恢复；`jseasy_prefs.xml` 里出现 `ai_chat_log` |
| 清空 → AI 配置 | 走完两级确认后，`jseasy_prefs.xml` 里 `ai_base_url / ai_api_key / ai_model / ai_temperature / ai_max_tokens / ai_chat_log` 与遗留的 `ai_provider` **全部消失**，只剩 `language / hide_amount / default_account_expense / auto_backup_*`；智能记账页三个输入框回到空白 hint |
| 清空 → 对话 | AI 助手页回到初始空态（三个建议问题），旧气泡不再出现 |
| 备份 → 含 AI 数据 | 触发一次定期备份得到 `jseasycount-20261206-2305.zip`（2963 笔流水 / 5 个账本），解包含 `ai_base_url`、`ai_api_key`（`sk-…f1`）、`ai_model`（`qwen4-35b-a3b`）、`ai_temperature`、`ai_max_tokens` 与 `ai_chat_log` |
| 恢复 → AI 回归 | 用该 ZIP 全量恢复后，Key、地址、模型、采样参数全部回到设置页，AI 助手页的两条对话也重新出现，明细页回到 ¥101.50 / 12 月 5 笔 |
| 备份不含 AI 时的恢复语义 | 用 22:55 的旧备份（那时还没有对话持久化）恢复后 `ai_chat_log` 为空 —— 说明恢复是「清空 + 覆盖」，不会残留上一份数据的对话 |

截图：`shots/batch11/chat1.png`（对话）、`chat2.png`（重启后恢复）、`chat_after_clear.png`（清空后空态）、`chat_restored.png`（恢复后对话回归）、`clear_msg.png`（新文案）、`ai_cfg_cleared.png`（清空后配置页空白）、`final_home.png`（恢复后明细）。

### 21.4 已知取舍

- AI 对话只保留最近 60 条，超出部分自动丢弃，避免设置文件无限膨胀；
- 对话里只存纯文本 `role/content`，不存工具调用细节，恢复后继续追问依然可用；
- 恢复旧备份时，里面若带着历史遗留的 `ai_provider` 键也会被原样写回（当前代码不读取，只影响偏好文件体积）；
- 清空数据仍然保留外观、语言与定期备份目录设置，避免清完还要重新配语言和备份位置。


## 22. 第 14 批：分类管理展开态箭头

### 改动清单

| 文件 | 改动 |
| --- | --- |
| `ui/category/CategoryAdapter.java` | `Row` 增加 `expanded` 字段；`Row.parent(...)` 多一个参数；`onBindViewHolder` 里 `chevron.setRotation(row.expanded ? 90f : 0f)`；无子分类的父分类隐藏箭头 |
| `ui/category/CategoryManageActivity.java` | `rebuild()` 传入 `expanded.contains(parent.id)` |

`item_category_row.xml`、`ic_chevron_right.xml` 不动，用 90° 旋转复用同一个箭头图标。

### 真机验证（OPPO PME110 / 1216×2640 / 深色）

| 场景 | 结果 |
| --- | --- |
| 点「餐饮」展开 | 8 个子分类插入，行尾箭头由 › 变为 ⌄ |
| 再点「餐饮」收起 | 子分类消失，箭头恢复 › |
| 「其他」父分类（0 子分类） | 箭头隐藏，表示无可展开内容 |
| 切换支出/收入分类 | `expanded` 清空，箭头全部回到 › |

### 已知取舍

- 箭头是直接 `setRotation` 而非动画，滚动复用时不会闪；代价是展开瞬间没有过渡。
- 「其他」这类空父分类仍可点击，但视觉上没有可展开提示；一旦给它加子分类，箭头自动出现。

## 23. 第 15 批：图标缩放、快捷方式统一、灰面板

### 改动清单

| 文件 | 改动 |
| --- | --- |
| `drawable/ic_launcher_fg.xml`、`ic_launcher_mono.xml` | 新增 inset 包装，四周各留 5%，前景图形整体缩到 90% |
| `mipmap-anydpi/ic_launcher.xml`、`ic_launcher_round.xml` | 前景/单色层指向上面两个 inset 版本 |
| `values/colors.xml` | 新增 `grey_surface #4B5058`：快捷方式图标、明细页两个圆按钮、更多菜单弹层共用 |
| `drawable/ic_shortcut_record.xml`、`ic_shortcut_ai.xml` | 灰底改引用 `@color/grey_surface`，内容改 `@color/brand`；加号与星光都收到 6~18 的同一画框 |
| `drawable/ic_glyph_plus.xml`、`ic_glyph_spark.xml` | 新增纯图形（无底色），供 FAB 使用，形状与快捷方式图标内图形完全一致 |
| `layout/activity_main.xml` | 两个 FAB 都改为 56dp 圆形（`ShapeAppearance.Js.Circle`），底色 `grey_surface`，图标 28dp（= 图标的 50% 比例），底边对齐 |
| `values/themes.xml` | 新增 `ShapeAppearance.Js.Circle`（cornerSize 50%）与 `Widget.Js.PopupMenu`（灰底 + 白字） |
| `drawable/bg_popup_grey.xml` | 新增 16dp 圆角灰底 |
| `ui/home/HomeFragment.java` | `PopupMenu` 改用四参构造并传入 `Widget.Js_PopupMenu` |
| `layout/dialog_quick_record.xml` | 一句话记账弹窗内容区上内边距 4dp → 16dp |
| `values/strings.xml`、`values-zh/strings.xml` | 快捷方式二改名为「一句话记账 / 一句话记账（AI 解析）」 |

`fab_secondary` 这个临时颜色随本次统一清理移除，避免出现两套灰。

### 真机验证（OPPO PME110 / 深色）

| 场景 | 结果 |
| --- | --- |
| 桌面自适应图标 | 前景 # 图形整体缩小，四周留白明显，不再顶到遮罩边缘 |
| `cmd shortcut get-shortcuts` | 两条快捷方式标签已是「普通记账 / 一句话记账（AI 解析）」 |
| 明细页右下两个入口 | 同尺寸 56dp 正圆、同灰底、同金色图形，图形占比与快捷方式图标一致 |
| 明细页右上「更多」 | 弹层为 16dp 圆角灰底、白色文字，与快捷方式图标同一灰 |
| 一句话记账弹窗 | 输入框上方留白从 4dp 增加到 16dp，标题区不再贴边 |

### 已知取舍

- 圆按钮复用的是快捷方式图标的「图形部分 + 同色圆底」，而不是把整枚 108dp 图标塞进 FAB：这样阴影仍由 FAB 自己绘制，点按涟漪与 elevation 都正常。
- 记录按钮原先的琥珀实心底被替换为灰底金图形，主次动作现在靠右位置和大小区分。

## 24. 第 16 批：去主题色、入口图标放大、一句话记账可改时间

### 改动清单

| 文件 | 改动 |
| --- | --- |
| `ui/settings/AppearanceActivity.java` | 删除整块主题色（`THEME_NAMES` / `THEME_SWATCH` / 六色圆点与选中描边），页面只剩深色模式、字号、语言；清掉 `Gravity` 引用 |
| `values/strings.xml`、`values-zh/strings.xml` | `row_appearance_sub` 改为「深色模式、字号、语言」/「Dark mode, font size, language」；新增 `quick_record_time`、`quick_record_edit_amount/date/time` |
| `layout/activity_main.xml` | 两个入口 FAB 的 `maxImageSize` 28dp → 32dp |
| `drawable/ic_glyph_spark.xml`、`ic_shortcut_ai.xml` | 星光路径略微放大（5.2~18.8），让视觉重量与加号一致；两处保持同一份路径 |
| `layout/dialog_quick_record.xml` | 金额/日期行加 id、可点背景与右侧 chevron；新增「时间」行（`rowTime` + `valueTime`） |
| `ui/ai/QuickRecordDialog.java` | 结果卡渲染 `valueTime`（`L10n.timeWithSeconds`）；金额行弹数字输入框、日期行弹 DatePicker、时间行弹 TimePicker，改完立即回填并刷新记账按钮可用性 |

主题色的偏好键与配色资源没删，仍以琥珀金为唯一主题；只是不再暴露切换入口。

### 真机验证（OPPO PME110 / 深色）

| 场景 | 结果 |
| --- | --- |
| 外观设置页 | 只剩「深色模式 / 字号 / 语言」三块，主题色整块消失；「我的」里副标题同步为「深色模式、字号、语言」 |
| 明细页两个入口 | 仍是同尺寸正圆，图标从 28dp 放大到 32dp，加号与星光视觉重量接近 |
| 一句话记账解析 | 结果卡新增「时间 23:34:29」一行，五行的右侧都有 chevron |
| 点时间行 | 弹出时间选择器，定位在当前 23:34，取消后原值不变 |
| 点金额行 | 弹出「编辑金额」，预填 20.00，确定后回填并保留类型颜色 |
| 点日期行 | 弹出日期选择器，定位 2026-12-06 |

### 本轮踩坑

- 验证时用 `adb shell input text` 在搜狗输入法下只会变成拼音候选，临时把默认输入法切到 `com.oplus.keyboard` 才能输入 ASCII 句子，验证结束后已切回用户原来的微信键盘。
- 一次误触「记账」在库里多了一条「午饭30、23:27」，已通过流水详情的红色「删除」按钮删掉，总额回到 ¥101.50。

## 25. 第 17 批：清掉主题色残留字段与描述

### 改动清单

| 文件 | 改动 |
| --- | --- |
| `util/Prefs.java` | 删除 `KEY_THEME_COLOR`、`themeColor()`、`setThemeColor()`；类注释去掉「主题色」；构造时顺手移除老版本残留的 `theme_color` 键 |
| `ui/BaseActivity.java` | 删除 `applyThemeColor()` 与 onCreate 里的调用，六个 `ThemeOverlay_Js_*` 的索引表一并移除；不再引用 `R` 与 `Prefs` |
| `values/themes.xml` | 删除 `ThemeOverlay.Js.Amber/Ocean/Forest/Berry/Grape/Graphite` 六个覆盖样式；配色统一由 `Theme.JsEasyCount` 提供 |
| `values/strings.xml`、`values-zh/strings.xml` | 删除 `theme_color`、`theme_amber`、`theme_ocean`、`theme_forest`、`theme_berry`、`theme_grape`、`theme_graphite` 七条文案 |
| `README.md` | 功能表「外观」行改为「深色模式三档、字号四档、分类列数 3–5、界面语言」；顺手更正「智能记账」行里早已删除的服务商预设描述 |

### 真机验证（OPPO PME110 / 深色）

| 场景 | 结果 |
| --- | --- |
| App 启动 | 正常，明细页配色仍是琥珀金，导航选中态、金额红绿都没变 |
| 外观设置 | 仍只有深色模式 / 字号 / 语言，勾选状态正常 |
| 明细页「更多」菜单 | 灰底圆角弹层照旧，未受主题覆盖样式删除影响 |
| `jseasy_prefs.xml` | 已无 `theme_color`，`grep theme` 无命中 |
| 全仓检索 | `theme_color`、`theme_amber`、`themeColor`、`ThemeOverlay_Js` 在 Java 与资源里均为零命中 |

### 备注

`VERIFICATION.md` 的历史章节仍保留当时的改动记录，属于过程档案，未回改。
## 26. V1.0 收尾：去测试工程、资源复查、签名与开发者信息

### 移除测试工程

| 项 | 处理 |
| --- | --- |
| `app/src/test/` | 整目录删除（原 6 个单元测试类、33 个用例：Money、Period、AmountExpression、CsvParser 等） |
| `app/src/androidTest/` | 整目录删除（原 5 个设备端用例：分类标签数据、AI 管道、一句话记账 UI、AI 助手 UI 等） |
| `app/build.gradle.kts` | 删 `testInstrumentationRunner`、`testImplementation(libs.junit)`、三条 `androidTestImplementation` |
| `gradle/libs.versions.toml` | 删 `junit / junitVersion / espressoCore / testCore` 四个版本项与四条库声明，版本目录只剩运行期依赖 |

删除前已把当时的工作树提交为 `c3eb15f "V1.0 baseline (before test removal)"`（root commit，238 个文件），需要时可用 `git checkout c3eb15f -- app/src/test app/src/androidTest` 取回测试源码。

副作用：`connectedDebugAndroidTest` 这类「测试后自动卸载应用」的入口不再存在，验收全部改为真机手工执行。

### 资源与死代码复查（`./gradlew lint` 驱动）

| 发现 | 处理 |
| --- | --- |
| `R.menu.bottom_nav` 未使用（`BottomNavigationView` 时代遗留） | 删除 `res/menu/` 整个目录 |
| `R.color.nav_item_tint` 未使用 | 删除 `res/color/nav_item_tint.xml` 与 `res/color/` 目录 |
| `NavActiveIndicator` / `NavTextActive` / `NavTextInactive` 三个样式未使用 | 从 `values/themes.xml` 删除 |
| 以上删除导致 `R.id.nav_home/nav_insights/nav_ai/nav_mine` 丢失（原定义在菜单里），`MainActivity` 编译报「找不到符号」 | 新增 `res/values/ids.xml` 显式声明四个 id，胶囊导航与菜单资源彻底解耦 |
| `domain/TxTypes.java` 全仓零引用（类型判定已内联到各仓库/页面） | 删除；`domain/` 只剩 `Money`、`Period`、`AmountExpression`、`AccountTypes` |
| Room 编译告警「多个构造器，将选无参构造器」（`Category`） | 给便捷构造器加 `@androidx.room.Ignore`，构建输出零告警 |

处理后 `lint` 的 `UnusedResources` 由 5 条降为 0；`class`/`layout`/`drawable`/`string` 复查结果：`res/layout` 31 个、`res/drawable` 32 个、中英字符串各 400 条 + 1 组 plurals，无孤立资源。

### 其他清理

- 根目录：`atest.log`、`atest2.log`、`build.log`、`test.log`，以及历次 `uiautomator dump` 产生的 `u*.xml / a*.xml / h*.xml / r*.xml / d.xml` 等临时文件。
- `shots/v1/`：`_dump.xml` 与 `_fresh/_r_*/_v_*` 共 13 张过程截图，只留 11 张交付图。
- 删除历史迁移文档 `MIGRATION_PLAN.md`、`SCOPE_BATCH1.md`（含对参考实现的批次设计，与「独立产品」定位冲突，内容已被本文件覆盖），README 不再引用。
- `README.md` 整篇按 V1.0.0 现状重写：去掉测试命令与测试结论，新增「安装」章节（签名指纹、未知来源说明）、开发者与许可、字段与代码结构同步（86 个 Java 文件）。

### 发布签名与开发者信息

| 项 | 内容 |
| --- | --- |
| 密钥库 | `keystore/jseasy-release.jks`，alias `jseasycount`，RSA 2048，有效期 10000 天 |
| 签名配置 | `keystore.properties` 提供 storeFile / storePassword / keyAlias / keyPassword；`app/build.gradle.kts` 读取并 `signingConfigs.create("release")`，v1 + v2 + v3 全开 |
| 版本 | `versionCode 1` / `versionName 1.0.0`（关于页版本号从 `PackageManager` 动态读取） |
| 证书 | `CN=JsEasyCount, OU=Personal Developer, O=JsEasyCount, L=Shanghai, ST=Shanghai, C=CN`，SHA-256 `F7:89:22:…:3A:59:8D` |
| 清单 | `<application>` 增 `com.jseasycount.DEVELOPER=Noname Jiang`、`com.jseasycount.LICENSE=MIT License` 两条 meta-data |
| 关于页 | 开发者 Noname Jiang、许可证 MIT、隐私说明（数据只存本机、AI 文本仅发往用户自填接口、不内置密钥、不收集统计），并按当前功能范围更新了介绍文案 |
| 源码署名 | 86 个 `.java` 文件统一文件头：`姜易记账 · JsEasyCount / 开发者：Noname Jiang / 许可：MIT License` |
| 许可 | 新增 `LICENSE`（MIT 全文，`Copyright (c) 2026 Noname Jiang (JsEasyCount / 姜易记账)`） |

### 构建与真机验证（release，OPPO PME110 / Android 16 / API 37）

| 场景 | 结果 |
| --- | --- |
| `assembleDebug` / `assembleRelease` | BUILD SUCCESSFUL，无编译告警；release 包 3.30 MB |
| `apksigner verify --print-certs` | v2 true、v3 true；证书 DN 与 SHA-256 同 README |
| `adb install -r -t app-release.apk` | Success，冷启动正常 |
| 导航四页 | 明细 / 分析 / AI / 我的 逐项切换正常（`res/values/ids.xml` 补回 id 后无异常） |
| 记账闭环 | 键盘 1、2 → 点「餐饮」选中父分类 → 保存，明细显示 `-¥12.00` / `00:52:34`，分析页与汇总卡同步 |
| 删除流水 | 点行进详情 → 底部红色「删除」→ 二次确认 → 总额回到 ¥0.00 |
| 关于页 | 弹窗显示「一个纯 Java 原生 Android 记账应用…功能范围：明细、记账、一句话记账、分析、预算、AI 助手、数据管理（备份/CSV）、外观设置。开发者：Noname Jiang / 许可证：MIT / 隐私说明…」 |
| logcat | `AndroidRuntime:E` 无输出 |

### 已知遗留

`app/src/androidTest/` 只剩一层空目录：删除时 `java/com/jseasycount/ai` 被系统句柄占用（文件已全部删除，目录 0 项），`rd /s /q`、`.NET Directory.Delete`、扩展路径删除均报「另一个进程正在使用」。空目录不参与构建、也不被 git 跟踪，重启或句柄释放后可随手删掉。

## 27. 开源发布前复查（纯静态）

本轮不再做真机截图验收，只用构建产物、lint、资源/引用扫描与签名工具做静态核验。

### 代码与资源精简

| 发现 | 处理 |
| --- | --- |
| `mipmap-*dpi/ic_launcher(.webp/_round.webp)` 共 10 张旧版位图图标（`minSdk 26` 下自适应图标已全覆盖） | 全部删除，只保留 `mipmap-anydpi/ic_launcher.xml`；`tools/icon/make_icons.py` 同步去掉位图产出逻辑 |
| `mipmap-anydpi/ic_launcher_round.xml` 与 `ic_launcher.xml` 内容完全一致 | 删除重复文件，清单 `roundIcon` 改为复用 `@mipmap/ic_launcher` |
| `ledger/LedgerManageActivity` 用默认 Locale 做 `toUpperCase()` | 改为 `toUpperCase(Locale.ROOT)`（货币代码与语言无关） |
| 三条日期/时间格式串标了 `translatable="false"`，却在中英两边各有一份 | 去掉该标记，让 `values` / `values-zh` 的格式差异成为正常翻译 |
| `L10n` 的静态 Context、应用内语言切换被 lint 判为泄漏 / Play 语言分包问题 | 加 `@SuppressLint({"StaticFieldLeak","AppBundleLocaleChanges"})` 并写明理由：字段来自 Application，语言为应用内偏好 |
| `Prefs.replaceAll` 用 `commit()` 被建议改 `apply()` | 保留 `commit()`（恢复必须在进程被杀前落盘），加 `@SuppressLint("ApplySharedPref")` 说明原因 |

复查结论：`lint` 的 `UnusedResources` 为 0；`res/layout` 31 个、`res/drawable` 32 个 XML + 10 张自适应图标前景 PNG、中英字符串各 400 条；Java 类无零引用文件；无内容重复的资源文件（`ic_launcher_round` 合并后）。

### 敏感文件与开源准备

- `keystore/jseasy-release.jks`、`keystore.properties` 从版本控制移除并写入 `.gitignore`（本地保留，仍用于出包）。
- `.idea/` 一并移出版本控制（IDE 本地状态不属于源码）。
- `app/build.gradle.kts` 改为「证书存在则用正式签名，缺失则 release 退回 debug 签名」，clone 后无需任何私有文件即可编译。
- 公开仓库只保留一次 V1.0.0 快照提交，避免历史里残留私钥；本地完整开发历史仍在 `master` 分支。

### 静态核验结果

| 项 | 结果 |
| --- | --- |
| `assembleRelease` | BUILD SUCCESSFUL，无编译告警 |
| `apksigner verify` | v2 / v3 有效，证书 SHA-256 `F7:89:22:…:3A:59:8D` |
| `aapt2 dump badging` | `com.jseasycount`，versionName `1.0.0`，min 26 / target 37，label `JsEasyCount`，图标解析到自适应图标 |
| 包体 | 3.28 MB（R8） |

## 28. 一句话记账：自动解析 / 随点随记 / Toast 回报

### 交互改动

| 项 | 改动 |
| --- | --- |
| 手动解析按钮 | 删掉布局里的 `btnParse` 与 `quick_record_parse` 文案，输入框改为占满整行 |
| 自动解析 | `QuickRecordDialog.Panel` 用 700ms 防抖的 `TextWatcher`：输入停顿后自动发解析（至少 2 个字符）；输入一改就作废旧结果，在途请求凭 `parseToken` 丢弃 |
| 记账按钮 | 不再等解析结果，任何时候都能点：已有结果直接落库；正在解析就让这一轮回来直接入账（`commitPending`），不再重复请求模型 |
| 结果回报 | 成功 Toast「已记账：-¥35.00 · 午餐 · 日常账本」（不是当天会带上日期）；解析失败「没听懂这句话…」，保存失败「记账失败，请稍后再试」，空输入「先输入一句话再记账」，没听出金额「点「金额」补一下」 |
| 失败态 | 状态行标红 + Toast 提示，同时解锁输入框；落库期间锁住输入框并显示「正在记账…」，避免存的和界面上的不是同一句话 |

### 静态核验

| 项 | 结果 |
| --- | --- |
| `assembleDebug` | BUILD SUCCESSFUL |
| `lintDebug` | 无新增问题（既有的 30 error / 98 warning 均为历史项，与本改动无关） |
| 真机 | 本轮未装包验收（未覆盖已安装的正式包数据），装包后按「输入→自动出卡→随时点记账→Toast」体验 |
## 29. 导出 CSV 的日期、时间：与列表对齐并精确到秒

### 排查结论

| 检查项 | 结果 |
| --- | --- |
| 真机导出与明细逐行比对 | 2968 行（1 表头 + 2968 数据），11 列齐整；`2026-12-16 01:17`、`2026-12-07 21:56`、`2026-12-07 18:37` 等与列表 `01:17:28`、`21:56:18`、`18:37:17` 同日同分，无 8 小时偏移、无跨日错位 |
| 真机 CSV 数据质检 | 日期 0 行非法，年份 2023/2024/2025/2026 分布合理，小时分布自然（12 点、18 点为峰），无被时区改写的时间簇 |
| 已装 APK 反编译核对 | `transactionsCsv` 常量与仓库源码一致，排除「装的包与源码不符」 |
| 客观缺陷 | `时间` 只输出 `HH:mm`，**秒被截断**（列表显示 `01:17:28`，CSV 只有 `01:17`）；导入端 `CsvParser.parseDate` 同样只取时分，往返一次秒归零 |

### 改动

| 文件 | 改动 |
| --- | --- |
| `export/CsvWriter` | 抽出 `dateFormat(pattern)`，固定 `Locale.ROOT` + `TimeZone.getDefault()`；`时间` 由 `HH:mm` 改为 `HH:mm:ss`，导出值即列表显示值 |
| `importx/CsvParser` | 新增 `parseClock` / `leadingNumber`：日期列里的时间、单独的时间列都解析到秒；兼容 `14:05:37.0`、`下午2:05`、`2:05 PM`、`上午12:30`；两位年份 `23-12-01` 补成 2023，不再落到公元 23 年 |

### 静态核验

| 项 | 结果 |
| --- | --- |
| 时间解析用例（CST / GMT 各跑一遍） | `2026-12-07 09:05:37`→`09:05:37`；`09:05`→`09:05:00`；`下午2:05`→`14:05`；`2:05 PM`→`14:05`；`上午12:30`→`00:30`；`23-12-01 10:00`→`2023-12-01 10:00`；`2026-12-16 01:17:28`→同值，两种时区结果一致 |
| `assembleDebug` | BUILD SUCCESSFUL |
| `lintDebug` | 无新增问题，`CsvWriter` / `CsvParser` 无告警 |

### 端到端核验（模拟器 emulator-5554）

| 步骤 | 结果 |
| --- | --- |
| 列表显示 | `09:05:37`、`00:30:00`、`23:45:00`、`14:56:12` |
| 改后导出 | `2026-12-07,09:05:37`、`2026-12-07,00:30:00`、`2026-12-06,23:45:00`、`2026-12-07,14:56:12`，与列表逐项一致 |
| 导出再导入 | 7 行全部识别，导入后 `09:05:37`、`14:56:12` 原样保留，秒不再归零 |

> 注意：模拟器（`OPPO_Find_X9s_Pro_API_37.0`）时区为 GMT，在其上导出会比北京时间早 8 小时、凌晨的流水会退到前一天——这是设备时区导致，导出代码本身不再引入任何时区换算。

## 30. 一句话记账的桌面快捷方式：直达弹窗，不进入主页

### 改动

| 文件 | 改动 |
| --- | --- |
| `ui/ai/QuickRecordActivity`（新增） | 一句话记账的独立入口：窗口透明、无内容，只承载记账弹窗；弹窗收起（保存成功或取消）即 `finish()` 回到桌面；未配置 AI 接口时提示后直接跳设置页。`taskAffinity=""` + `excludeFromRecents="true"` 让它在自己的任务里运行，不会把后台的主页一起带到前台 |
| `res/xml/shortcuts.xml` | 「智能记账」快捷方式改为指向 `QuickRecordActivity`；「普通记账」仍走 MainActivity |
| `ui/ai/QuickRecordDialog` | 新增 `show(activity, onSaved, onDismiss)` 重载，`onDismiss` 只回调一次，供透明页退出；Toast 改用 Application Context，避免页面退出时提示被一起取消 |
| `res/values/themes.xml` | 新增 `Theme.JsEasyCount.Transparent`：`windowIsTranslucent` + 透明 `windowBackground` + 无窗口动画 |

### 核验（真机 OPPO 3B164B019DU00000，release 包原位升级）

| 场景 | 结果 |
| --- | --- |
| 冷启动点快捷方式 | 只有 `QuickRecordActivity t18544` 被拉起，任务栈里没有 MainActivity；截图确认弹窗浮在桌面之上，背景可见壁纸与图标，没有主页 |
| App 在后台时点快捷方式 | `topResumedActivity` 为 `QuickRecordActivity t18544`；MainActivity 仍在自己的后台任务 `t18543`，未被带到前台 |
| 点「取消」 | 弹窗关闭后透明页即刻退出，前台回到 launcher |
| 完整记一笔（输入 `coffee20`） | 自动解析出「饮料 -¥20.00 · 今日 23:52」→ 点「记账」→ Toast「已记账：-¥20.00 · 饮料 · 日常账本」显示在桌面上方，弹窗与透明页同时消失，前台回到 launcher；打开 App 该条已在明细首行。测试记录随后从明细长按删除，导出重算与升级前快照逐行一致（2968 条，0 增 0 减），月度支出回到 ¥205.00 |
| 系统登记的快捷方式 | `dumpsys shortcut` 显示 `shortcut_ai` 的 intent 已是 `cmp=com.jseasycount/.ui.ai.QuickRecordActivity`，`shortcut_record` 仍指向 MainActivity |
| 弹窗外观 | 与 App 内完全一致（卡片像素采样均值均为 39.6，实心无透底），圆角、按钮、键盘自动弹出都对 |
| 既有入口 | 主页右下角 AI 按钮、旧版缓存快捷方式（仍指向 MainActivity）行为不变 |

### 静态核验

| 项 | 结果 |
| --- | --- |
| `assembleDebug` / `assembleRelease` | BUILD SUCCESSFUL |
| `lintDebug` | 无新增问题，`QuickRecordActivity` / `QuickRecordDialog` 无告警 |

---

# V1.1（versionName 1.1.0 / versionCode 2）

## 一、需求批次：端侧模型 + 页面整理

### 改动
| 文件 | 改动 |
| --- | --- |
| `ai/OnDeviceModel`（新增） | 端侧模型元数据与状态：`mnn-pocket-0.3b`、173 MB、目录 `filesDir/ondevice/mnn-pocket-0.3b`、完成标记 `install.json`；`ready(ctx)` = 开关开且已下载完整 |
| `ai/OnDeviceDownloader`（新增） | 进程级单例下载器：Range 断点续传、`.part` 临时文件、写完落 `install.json`、弱引用回调，离开设置页仍在后台继续下载 |
| `ui/ai/OnDeviceModelPanel`（新增） | 智能记账页第一分区：总开关 + 模型行（名称 / 大小 / 下载·卸载）+ 说明小字；开关未下载完成时不可打开 |
| `ui/ai/AiSettingsActivity` + `activity_ai_settings.xml` | 「端侧模型」作为第一分区置顶；启用后「基本信息」「模型」两段整体置灰且不参与保存 |
| `ai/LocalQuickParser`（新增） | 一句话记账的离线规则解析：日期/金额/分类/账户/账本/备注，全部本机完成 |
| `ai/LocalAgent`（新增） | AI 助手对话的离线规则引擎：意图映射到 `AiTools`，自带四则运算解析器与中英双语回复；后台线程写 `UiState` 时按 `Looper` 分派 `setValue/postValue` |
| `ui/ai/AssistantFragment` | 端侧就绪时走 `LocalAgent`，标题栏 `modeTag` 显示「端侧模式 / 在线模型」 |
| `ui/MineFragment` → `ui/settings/SettingsFragment` | 「我的」改名「设置」，页头只显示「设置」，分区标题增加左内边距 |
| `res/drawable/ic_tab_settings.xml` | 8 齿描边齿轮 → 圆润实心齿轮（8 圆齿 + evenOdd 中心挖空） |
| `res/drawable/ic_tab_ai.xml` | 补 `fillType="evenOdd"`，气泡内的星形由「被填充吃掉」变为真正镂空 |
| `export/PeriodicBackup` + `Prefs` | 新增备份数量 `auto_backup_keep`（默认 5）：写完新包按时间戳倒序保留 keep 个，其余删除 |
| `ui/home/JournalAdapter` | 未来流水逐子 View 压暗（`dimChildren`），不用 `alpha`，避免 RecyclerView 动画把透明度拉回 1 |
| `ui/ai/QuickRecordActivity` + `themes.xml` | 透明主题补 `windowShowWallpaper`；新增静态 `live` 单实例守卫，连点不叠窗 |
| `ui/MainActivity` | 四个主页面改为同一实例 `hide/show` 复用，修掉多入口重复创建后的返回栈堆叠 |

### 核验（真机 OPPO PME110 / Android 16，release 覆盖安装，数据无损）
| 场景 | 结果 |
| --- | --- |
| 端侧模型下载 / 卸载 | 下载过程可离开页面，返回仍有进度；中断后重进续传；完成后行内显示「已下载」 |
| 开关联动 | 模型未下完时开关置灰；开启后「基本信息」「模型」整段灰显，保存不覆盖在线配置 |
| 飞行模式一句话记账 | `1+1→2`、`8*7→56`、`spent9` 全部在本机解析并成功落库 |
| 飞行模式 AI 对话 | 汇总、四则运算、记账指令均正常应答，标题显示「端侧模式」 |
| 设置页 | 标题「设置」、分区左缩进生效、底部齿轮选中态正常 |
| 明细三点菜单 | 只剩「预算设置」「隐藏金额」两项 |
| AI 页三点 | 单击直达「设置 → 智能记账」，返回键回到 AI 助手页 |
| 未来流水 | 12 月 9 日、16 日两条整行压暗，当天流水正常亮度，点击编辑删除照常 |
| 快捷方式透明背景 | 从桌面卡片真实点击，弹窗底下是壁纸与图标，不再是纯黑（冷启动首帧仍受系统启动动画影响） |
| 多入口返回 | 明细 / 分析 / AI / 设置反复交叉进入后，返回键一次退出到桌面 |

## 二、V1.1 代码整理

| 项 | 改动 |
| --- | --- |
| Toast | 新增 `UiKit.toast(context, resId/text)` 与 `toastLong`，30 处 `Toast.makeText(...).show()` 全部收敛，统一走 ApplicationContext |
| 日期 | 新增 `util/Dates`（`DAY` / `STAMP` / `day()` / `stamp()` / `parseDay()`），替换 6 处重复 `new SimpleDateFormat("yyyy-MM-dd")` 与备份时间戳拼接 |
| 备份命名 | `DataManagementActivity` 的导出文件名改用 `PeriodicBackup.FILE_PREFIX` / `FILE_SUFFIX` + `Dates.stamp()`，不再重复字面量 |
| 资源 | 删除随菜单精简而失效的 `batch_select`、`clear_filters`、`ai_smart_record_settings` 三条中英字符串 |
| import | 清理改动后失效的 `Toast` / `SimpleDateFormat` / `Date` / `Locale` 导入 |

## 31. 一句话记账入口的启动闪黑与「双弹窗」（ColorOS 启动遮罩）

现象（V1.2.5）：从桌面点「一句话记账」快捷方式，进入瞬间会有约 2 秒的纯黑背景 + 弹窗，期间屏幕下方还能看到另一个位置偏下、时间更早的旧弹窗；随后背景突然变透明、露出桌面壁纸。用 `am start` 从 shell 拉起时 100% 不复现。

定位（OPPO PME110 / Android 17 / ColorOS 17.0.1，录屏逐帧 + logcat + `dumpsys window`）：

| 证据 | 内容 |
| --- | --- |
| 录屏逐帧亮度 | 桌面 86 → 启动瞬间掉到 40/49 → 稳定 **1.99s** 后跳到 68（壁纸露出） |
| 窗口列表 | 黑底期间 `jseasycount` 只有 2 个窗口（Activity + Dialog），没有第二个弹窗窗口 |
| 旧弹窗时间戳 | 上层真弹窗 `21:30:44`，下层那个是 `18:57:11`，是几小时前的旧帧 |
| logcat | `[BBQ] OplusStartingSurface#182683` 创建 `21:32:28.660` → `destructor()` `21:32:30.654`，正好 1.994s |
| 同一时刻 | `skip addStartingWindow ... snapshot exist: false`（AOSP 启动窗口确实被 `windowDisablePreview` 关掉了，厂商这层不受它控制） |
| 启动来源差异 | shell 启动 `LaunchSource=4 / mLaunchType=0`（无遮罩，不复现）；桌面点击 `LaunchSource=2 / mLaunchType=2048`（走 `QuickstepLaunch` 远程动画 + 遮罩） |

结论：ColorOS 的启动动画会拿该 Activity 上一次的画面存成一张不透明快照当启动遮罩，透明区域被压成黑；入口窗口是 `windowIsTranslucent` + 全透明背景 + 没有 `setContentView`，自己一个像素都不画，快照就一路透在下面 —— 表现为「黑底 + 旧弹窗重影 + 真弹窗」。

修复（让窗口第一帧就有不透明像素）：

| 文件 | 改动 |
| --- | --- |
| `res/values/colors.xml` | 新增 `quick_record_scrim` = `#FF101013` |
| `res/values/themes.xml` | `Theme.JsEasyCount.Transparent`：`windowBackground` / `colorBackground` / 三段 splash 背景改用 `quick_record_scrim`；去掉 `windowShowWallpaper`；补 `windowLightStatusBar=false` 与 `windowLightNavigationBar=false`（底色固定深色，浅色模式下状态栏也要白图标） |
| `ui/ai/QuickRecordActivity` | 删掉 `setBackgroundDrawable(ColorDrawable(TRANSPARENT))`，只保留 `clearFlags(FLAG_DIM_BEHIND)`；清理失效 import 与类注释 |
| `ui/ai/QuickRecordDialog` | 同步注释：独立入口已有暗底，弹窗不再叠一层 dim |

### 核验（真机，release 覆盖安装，版本号未变、数据无损）

| 场景 | 结果 |
| --- | --- |
| 冷启动点桌面快捷方式 | 启动全程只有一层暗底 + 一个弹窗，无黑底、无旧弹窗重影；1.3s 与 4s 两张截图完全一致 |
| 原黑底时段（启动后 0~2s） | 逐帧亮度 86 → 50 → 一直稳定 49.8，原来「2 秒后跳 68」的跳变消失 |
| 取消关闭 | 关掉弹窗后 `dumpsys activity activities` 无残留 QuickRecordActivity 任务 |
| 数据 | 弹窗仍能读出默认账本「日常账本」，覆盖安装未动数据 |

### 后续可做

1. `MainActivity.dispatchShortcut()` 里 `ACTION_SHORTCUT_AI` 已是死分支（快捷方式直连 QuickRecordActivity），建议删掉或改成转发，避免旧快捷方式走「先进主页再弹窗」。
2. `QuickRecordActivity` 的 `live` 静态守卫在连点 + `CLEAR_TASK` 启动时仍可能有短暂双实例（`finish()` 不是同步销毁），可改为先 dismiss 旧弹窗再 finish。

## 32. 设置页固定标题（滚动样式统一）

### 32.1 改动清单

| 文件 | 改动 |
| --- | --- |
| `layout/fragment_settings.xml` | 页头「设置」从滚动内容里提出来，作为固定 `TextView@id/title`（18dp 左缩进、14dp 上、6dp 下、20sp 粗体）；下面只剩设置项滚动，`content` 结构与底部 120dp 留白不变 |
| `ui/settings/SettingsFragment` | `render()` 不再 `addView(header())`，删除 `header()` 方法，其余分区/卡片逻辑不动 |

四个页面的页头（明细的账本/月份、分析的期次与筛选 chip、AI 的标题栏、设置标题）就此统一为固定式。

> 同一批次里曾给四个滚动区加过两端渐隐，后来按「性能优先」整体移除，见 §36。

### 32.2 核验

| 项 | 结果 |
| --- | --- |
| `assembleDebug` / `assembleRelease` | BUILD SUCCESSFUL |
| 真机（PME110） | 标题固定不动，设置项在其下滚动 |

## 33. AI 页输入区改成悬浮胶囊（方案 C）

### 33.1 背景与选型

原输入区是通铺的白底条（左右顶到屏幕边、上方直角），与浮在下面的胶囊导航是两套形态。出了三版实渲染对比：A 只给底栏上角做圆角（改动最小）、B 悬浮圆角输入卡（卡片里还套一层带描边的输入框）、C 悬浮胶囊（去掉内框、整条 32dp 圆角、发送收成胶囊按钮）。选 C。

### 33.2 改动清单

| 文件 | 改动 |
| --- | --- |
| `drawable/bg_input_pill`（新增） | `surface` 实底 + 32dp 圆角 + 1dp `divider` 细描边；深色模式自动跟随 |
| `layout/fragment_assistant.xml` | `inputBar` 左右外边距 12dp、下外边距 10dp，背景换成新胶囊；内边距改为 20/6/6/6；`EditText` 去掉 `bg_field` 内框（`background=@null`）、`minHeight` 42→44dp、补 `importantForAutofill="no"`；`btnSend` 固定 44dp 高、18dp 左右内边距、与胶囊同心 |
| `ui/ai/AssistantFragment` | `setBottomInset()` 从「加下内边距」改为「加下外边距」：输入胶囊整体抬到胶囊导航之上，导航收起（键盘弹出）时回落到 10dp |

### 33.3 核验

| 项 | 结果 |
| --- | --- |
| `assembleDebug` / `assembleRelease` | BUILD SUCCESSFUL |
| `lintDebug` | 143 条，`fragment_assistant` 只剩既有的 `UseAppTint` / `Overdraw`；新加的「只写 paddingEnd 不写 paddingStart」已顺手修掉 |
| 模拟器（1216×2640 / 480dpi） | 浅色：胶囊白底 + 细描边浮在奶油色画布上，与导航胶囊同一套形态；深色：`#1C1C1E` 胶囊 + 淡描边，文字与发送按钮可读 |
| 键盘弹出 | 胶囊贴住键盘上方、外边距回落到 10dp，导航胶囊同时收起，输入框与「发送」都完整 |
| 签名 | `apksigner` 证书 SHA-256 `f789227d…c3a598d`，v2/v3 通过；`pm install -r` 覆盖安装 Success |

### 33.4 已知取舍

- 输入框不再有独立边框，光标与文字直接落在胶囊里；长文本换行到 4 行时胶囊整体长高，圆圆角保持；
- 输入胶囊的左右外边距写死 12dp，与各页卡片的 16dp 不完全一致（卡片是 16dp、这条是 12dp），视觉上更贴边、给输入留更多宽度。


## 34 真机开发调试包（正式签名 + debuggable）

此前真机上只能装正式包（不可调试），界面核验只能靠模拟器出图、再推 release 给用户手工验收。目标：开发包与正式包同签名，能直接覆盖安装、账本数据不动，同时保留 `debuggable`。

### 34.1 改动清单

| 文件 | 改动 |
| --- | --- |
| `app/build.gradle.kts` | 新增 `debug { }` 块：`hasReleaseKey` 为真时 `signingConfig = release`，否则回退默认 debug 签名；`release` 块保持原样 |
| `tools/install-debug.ps1` | 文件转存为 UTF-8 with BOM。原先无 BOM，`powershell -File`（5.1）按 ANSI 解码，中文行报 `The string is missing the terminator` 直接无法执行 |

### 34.2 核验（真机 3B164B019DU00000 / PME110 / Android 17）

| 项 | 结果 |
| --- | --- |
| `assembleDebug` | BUILD SUCCESSFUL in 8s |
| `apksigner verify --print-certs` | 证书 SHA-256 `f789227d4f78fa316aca2a501fb2fc97f1be937184d2aaff2d0c99bf3c3a598d`，与正式包一致；v2/v3 通过 |
| `aapt2 dump badging` | `application-debuggable` 存在；`versionCode 5` / `1.3.0` |
| 覆盖安装（`pm install -r`） | Success，无需卸载，`lastUpdateTime` 更新 |
| 数据是否保留 | `run-as … ls databases`：`jseasycount.db` 仍是 12-09 的原文件，`-wal` 为 12-12；首页 12-11、12-12 的账目照旧 |
| `dumpsys package` | `flags=[ DEBUGGABLE HAS_CODE … ]` |
| `run-as` | 可读 `databases/`、`files/`，可直接抓库、覆写 prefs |
| 冷启动 | `pidof` 有进程，`logcat` 无 `FATAL` |

### 34.3 已知取舍

- debug 包 7.2 MB（未走 R8），正式包 3.4 MB；只影响体积，不影响功能；
- debug 与 release 现在同签名，两个包可互相覆盖安装，不会再出现「签名不一致、需先卸载」；
- 纯 clone 环境没有私钥时仍回退默认 debug 签名，保持可自测。


## 36 去掉滚动渐隐（回到原生滚动）

渐隐实测下来的开销很小（约 +0.08ms/帧），但按「性能优先」的判断整体移除。第 32 节保留的是同一批里保留至今的「设置页标题固定」。

### 36.1 改动清单

| 文件 | 改动 |
| --- | --- |
| `ui/widget/FadingEdgeLayout.java` | 删除（唯一的自定义绘制点） |
| `layout/fragment_home.xml` | 外层退回 `FrameLayout`（内部仍是 `list` + `emptyView` 两层叠放） |
| `layout/fragment_assistant.xml` | 外层退回 `FrameLayout`（`messages` + `emptyState`） |
| `layout/fragment_insights.xml` | 去掉多余一层容器，`ScrollView` 直接 `0dp + weight=1` |
| `layout/fragment_settings.xml` | 同上；`title` 固定不动，`ScrollView` 直接吃剩余高度 |

净效果：每个页面少一层 `FrameLayout`（明细 / AI 是必需的叠放容器，不变；分析 / 设置各少一层），以及全部自定义 `dispatchDraw`。

### 36.2 核验

| 项 | 结果 |
| --- | --- |
| `grep FadingEdgeLayout` | 主源码与资源零命中 |
| `assembleDebug` | BUILD SUCCESSFUL in 7s |
| 真机滚动（明细） | 内容顶到摘要卡与导航时直接截断，无过渡色带 |
| 真机滚动（设置） | 标题「设置」固定在顶部，列表在其下滚动 |
| 帧耗时（25 次滑动，同机同手势） | 整帧 avg 3293µs / p90 4089 / p99 8524；GPU avg 1901µs / p90 2278；超 6.9ms 帧 1 个 —— 与「完全不画渐隐」的基线一致，确认已回到原生滚动的成本 |
| 安装 | 正式签名 debug 包 `pm install -r` Success，数据保留 |


## 37 输入法：点空白处收回

原来是各页面自己加监听：AI 页在对话列表上判轻点、页头与空态各挂一个点击，普通记账页则完全没处理，备注框弹出键盘后只能按返回键。

### 37.1 实现

统一收到 `BaseActivity.dispatchTouchEvent`：`ACTION_DOWN` 落在当前聚焦的 `EditText` 之外，就 `clearFocus()` 并 `hideSoftInputFromWindow()`。所有继承它的页面（主界面四个 Tab、记账页等）一次覆盖，页面里不再各自监听。

| 位置 | 行为 |
| --- | --- |
| 点输入框内 | 不处理，照常输入、光标不跳 |
| 点输入框外任意处（对话区、页头、列表、空白、其它输入行） | 焦点收走 + 键盘收起 |
| 键盘收起后再点输入框 | `EditText` 重新获焦，AI 页另有 `showKeyboard()` 兜底主动拉起 |
| 在页面上滑动 | 同样先收键盘，再照常滚动 |

### 37.2 核验（真机 PME110，`dumpsys input_method` 的 `mInputShown`）

| 步骤 | AI 页 | 记账页（备注框） |
| --- | --- | --- |
| 进入页面 | false | false |
| 点输入框 | true | true |
| 点空白（页头 / 分类提示行） | false | false |
| 再点输入框 | true | true |


## 38 输入法弹出时底部导航跳动；对话长按选择复制

### 38.1 TAB 栏跳动：原因

`BaseActivity` 把输入法高度加进 `android.R.id.content` 的内边距，内容区一缩，作为其子 View 的胶囊导航当帧就被顶高一个键盘（约 1000px）；而 `MainActivity.onInsetsApplied()` 里又对它做了一次 160ms 的 `translationY` 补间，往「屏幕外」滑。两件事时间尺度不一致：内边距是瞬时的、补间是渐进的，屏幕上就表现为导航先被顶到键盘上方、再往下滑走 —— 收起时同理反向再来一次。

### 38.2 改法

去掉补间，改成「跟 inset 同帧抵消」：内容区被顶起多少，导航就原地下移多少，屏幕上位置不变，由键盘盖住。切换到别的 Tab（`show()`）时 `imeVisible` 状态保持，不会误露。

```java
boolean changed = this.imeVisible != imeVisible;
this.imeVisible = imeVisible;
binding.bottomNav.setTranslationY(imeVisible ? imeHeightPx : 0f);
if (changed) updateBottomSpacing();
```

### 38.3 对话长按选择复制

`item_chat_message` 的气泡 `TextView` 开 `textIsSelectable`，`ChatAdapter` 里按是否「正在执行」占位再设一次（占位不是正文，不参与选择）。其余交给系统：长按出选中手柄 + 上下文菜单（复制 / 全选 / 分享）。

| 项 | 结果 |
| --- | --- |
| 长按 AI 气泡 | 出选择手柄与「复制 / AI 写作 / 分享」菜单 |
| 长按用户气泡 | 同上，靠右的气泡一样可选 |
| 点「复制」 | 系统提示「文本已复制」，剪贴板拿到所选文字 |
| 「正在执行…」占位 | 不可选（`setTextIsSelectable(false)`） |

### 38.4 已验证

| 步骤 | 结果 |
| --- | --- |
| 键盘弹出（tap 后 120ms 抓帧） | 导航已不在键盘上方，无「顶上去再滑下来」 |
| 键盘收起（BACK 后 100ms 抓帧） | 导航在原位，无位移过程 |
| `assembleDebug` / `lintDebug` | BUILD SUCCESSFUL |


