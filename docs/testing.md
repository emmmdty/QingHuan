# 测试与验收手册

当前范围见 [路线图](roadmap.md)，项目规则检查以 `scripts/verify_project_rules.ps1` 为准，当前实际编号为 R01、R02、R03、R11、R12、R13、R16、R17、R18。
AI 全项目能力矩阵与合成复现步骤见 [ai-capability-audit.md](ai-capability-audit.md)。

### 2.4 交互验收

1. 默认打开智记。不开外部 AI，分别手工和输入一句话记账。保存模型不自动开启。用本机回环替身检查首次文字提示、同一服务商后续文字免重复提示、重设后重新提示，以及智记手选图片和账单文件逐次预览。关掉总开关还能执行本地基础指令。
2. 记一笔后撤销。一次记两笔，先取消、再确认，核对真实行数。用两笔合成流水试批量改分类，预览时取消应保持原分类，再试一次，点一次「确认执行」即提交，撤销后恢复。智记触发的账户合并、清空回收站应锁定遮罩与返回键，依次点「核对下一步」「确认执行」才提交。手工「我的 → 回收站 → 清空」在锁定弹窗中单次确认，点「彻底清空」立即执行。另测显式取消后数据不变。
3. 用本机回环替身模拟智记请求中断，核对无新增流水、不会自动切本地。无附件的纯文字仅在建议重试且输入状态未变时回填。再用合成 CSV 和截图检查逐次确认提示，核对画面文字、姓名和完整明细不会自动遮盖。发送时输入框和附件清空，文件失败后聊天保留文件名和说明，无附件草稿，须重新选择并确认。新会话不能出现前一会话的待发送内容。清空上下文后历史与已确认习惯保留。
4. 对比询问如何设预算与明确设置金额。测试设置后撤销、手工更新后拒绝旧撤销。授权指令只能引导到页面。
5. 首次安装与升级、模拟器与真机分别记录。设备操作遵循仓库授权规则。未获得写入许可时，真机仅检查版本、签名等已授权范围。

### 清欢智记专项评测

Windows 执行 `.\gradlew.bat :engine:bookkeeping:test :app:testDebugUnitTest --rerun-tasks`。两组测试都不调用付费模型。

| 测试 | 检查内容 |
|---|---|
| BookkeepingExpressionCorpusTest | 对 `engine/bookkeeping/src/test/resources/bookkeeping-expressions.tsv` 中 227 条不同合成语句逐行核验。190 条可记账，37 条不应产出可入账金额。固定上海时区 2026-12-19。金额、笔数、方向、日期、时间精度均需匹配。分组报告在该类 JUnit XML 的 system-out 中。 |
| ComplexPaymentTest | 核对退款、报销、垫付、AA、优惠与实付的原文证据。多笔、负数、区间和额外费用不能直接当作唯一实付。 |
| BookingSafetyTest | 对照本地与模型的笔数、金额、方向和日期。六类来源各测 12 组重复判断，含同价不同订单、不同商户、不同账本。候选判断通过率与实际入库重复率分开看。 |
| DraftBatchEditTest | 从最近一组未入账草稿按原序号改账户、金额和取消，核验修改前后差异及确认范围。模糊或部分无法解析时整句拒绝。 |
| SpendingInsightsTest | 本月至今和上月整月的分类净支出差额。订阅只筛购买满 30 天且使用次数为零的记录，不推测最后使用时间。 |
| LedgerHarnessExecutorTest | 账户合并需所有来源和保留账户明确，提示影响笔数。来源和目标间有转账或确认期间流水变化时禁止执行。 |

设备使用 `RecentNotesInstrumentedTest`、`EverydayBookkeepingTest` 和 `V7LayoutTest#retryOnlyTheFailedDraft`、`V7LayoutTest#compactMultiDraftEditsAndUndoesOnlySelectedRow`。前两类用内存库。模型替身走本机回环，核对识别冲突、15 条合成备注、重复候选、修改和合并前后的实际行数。重试只处理选中的未保存行。

更换模型时，须另获外发授权并核对合成清单，才可从上述 TSV 每组按文件顺序抽取第 2、5、9、14、19 条，只给模型原句与固定参考日期。按原顺序比较每笔分值与方向，拒绝样本需要空草稿。单列无返回、错额、漏记、多记与方向错误。批量问答与 App 逐条请求的结果分别报告，保留服务商、模型、提示词版本和抽样位置。不得把真实账单、密钥或设备日志发给外部模型。

## 1. 常用自动化检查命令

| 检查项 | 命令 | 说明 |
|---|---|---|
| 规则门禁 | `pwsh -NoProfile -File scripts/verify_project_rules.ps1` | 检查 R01、R02、R03、R11、R12、R13、R16、R17、R18（禁跳过测试、Room Schema/迁移、Release 混淆、导入/消息性能、小组件、品牌、模块依赖、UI 性能） |
| 规则反例 | `pwsh -NoProfile -File scripts/test_verify_project_rules_counterexample.ps1` | 验证规则脚本能拦截各类违规夹具 |
| 本地综合门禁 | `pwsh -NoProfile -File scripts/agent_acceptance.ps1` | 依次跑规则、反例与全模块单测；加 `-SkipGradle` 跳过单测，加 `-IncludePrototype` 附带跑 v7 原型校验 |
| JVM 全模块单测 | `.\gradlew.bat test` | 覆盖 `:app` 与四个纯 Kotlin 模块（含主题对比度、禁用色守卫、导入/预算/账务/AI 整本助手回归） |
| 静态 Lint 检查 | `.\gradlew.bat :app:lintDebug` | 0 新增错误；存量基线冻结在 `app/lint-baseline.xml` |
| 构建调试与测试包 | `.\gradlew.bat :app:assembleDebug :app:assembleDebugAndroidTest` | 生成设备仪器化测试所需 APK |
| 仪器化全量测试 | `adb -s emulator-5554 shell am instrument -w com.tuanji.bookkeeping.test/androidx.test.runner.AndroidJUnitRunner` | Room 1..7→8 迁移、备份往返、通知/无障碍、交互与状态恢复回归；以输出 `OK (N tests)` 判定通过 |
| 界面冒烟 | `pwsh -NoProfile -File scripts/device_smoke.ps1 -Serial emulator-5554` | 自动备份/恢复模拟器数据并验证预算、CSV、冲减、统计 |
| v7 原型校验（可选） | `npm --prefix design-demos test` | 校验 `design-demos/` 活原型与图标一致性及离线页面布局 |
| 真实模型评测（需授权） | `pwsh -NoProfile -File scripts/verify_ai_release.ps1` | 每条路径独立执行基础与工具两套测试，任何缺失或失败阻断发布。详见[评测说明](external-model-eval.md) |

## 2. 模拟器与真机硬规则

1. **内存下限**：模拟器内存不得低于 **4GB**（`shizhang-emu`，4096MB，Android 17）；2GB 会被 lmkd 杀前台表现为黑屏/闪退。
2. **显式序列号**：模拟器 adb 命令一律显式带 `-s emulator-5554`；只关闭自己启动的模拟器实例。
3. **禁止毁库操作**：严禁擅自 `adb uninstall`、`pm clear`、`-wipe-data` 或覆盖旧库（SQLCipher 密钥位于 Android Keystore，卸载会销毁旧库）。升级覆盖用 `adb -s emulator-5554 install -r <apk>`；会改数据的测试前先 `run-as` 备份 `databases files shared_prefs`，测完恢复。
4. **应用锁规范**：应用锁测试统一使用固定 PIN `123456`，测完关闭应用锁；遇未知锁屏先确认或暂停。
5. **真机授权**：真机操作前必须逐次确认授权与序列号，先用 `adb -s <serial> get-state` 核对；严禁点购买/会员，严禁写入用户真实数据；真机截图保存前须脱敏且不入库。

## 3. 发布前人工抽查

- 在目标设备走一遍真实第三方 CSV（支付宝/微信）导入预览与加密 `.tjbak` 备份恢复往返（隐私文件不入库）。
- 实测应用锁/生物识别、通知使用权、悬浮窗与无障碍系统授权弹窗及撤销后回退。
- 涉及数据库升版时，在隔离环境确认旧库平滑迁移且「我的 → 数据管理 → 账本自检」零差异。

### 自动记账历史场景复测

以下为复测步骤，当前候选的设备结果待验。按第 2 节先做快照，只用隔离测试应用的合成支付结果页，不操作真实支付。每组记录初始流水数、订单标识、识别结果及回收站变化。

1. 关闭外部 AI，开启无障碍自动记账与悬浮小票。未选中测试应用时展示成功页，流水应不变。加入白名单后展示新订单的成功页，核对只新增一笔、金额与方向正确。失败页不入账。
2. 对同一订单连续触发页面内容变化，再离开并立即返回，核对只保留一笔。换新订单，在小票出现时点撤销，核对该笔移出有效流水并能从回收站找到。
3. 在支持截屏的调试环境用本机回环视觉替身，开启外部 AI、发图、分类上下文和辅助判断。用本地能解析的成功页让替身超时或返回无效分类，保持白名单与开关有效，核对仍按本地规则保存一笔。无可读文字且识图失败时不得凭空新增流水。
4. 关闭辅助判断，用新订单验证自动记账不再请求视觉服务。另测手动一键识屏仍可触发请求。关闭发图后，两条路径都不得再发送截图。只核对请求次数与字段，测后恢复快照与权限。
