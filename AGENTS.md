# 清欢账本 · 项目入口

## 接手与文档

```powershell
agentctl context
git status --short --branch -uall
```

- 核心入口：[状态](docs/STATE.yaml) · [路线图](docs/roadmap.md) · [设计约定](docs/design.md) · [测试手册](docs/testing.md) · [更新记录](docs/CHANGELOG.md) · [分工验收](docs/agent-governance.yaml)
- UI 参考：`docs/STATE.yaml` 的 `handoff.user_confirmed_decisions`、[v7 映射](docs/design-system-v7.md)、[原型索引](design-demos/README.md)、[清欢 UI 评审](.agents/skills/qinghuan-ui-review/SKILL.md)。
- 历史回执仅适用对应构建；多文件或不可逆改动先对齐确认，保护并发修改。

## 项目概览与活跃目录

- 原生 Android 离线优先个人记账 App（Kotlin + Compose M3，无账号，单一 CNY，Room + SQLCipher，消费流水 × 资产盘点 × 物品/订阅均摊，可选自配 AI 模型）。
- 模块：`:app` + 纯 Kotlin 模块 `:core:model`、`:core:domain`、`:engine:bookkeeping`、`:engine:memory`。
- 活跃目录：`app/src/**`、`core/**`、`engine/**`、`docs/**`、根目录 Gradle、`scripts/**`、`design-demos/`、`.agents/skills/`；禁止手改 `build/`、`.gradle/`、`.kotlin/`。

## 构建检查与设备规则

- 门禁：`pwsh -NoProfile -File scripts/agent_acceptance.ps1`（规则 R01–R18、反例、全模块单测；`-IncludePrototype` 附跑原型）与 `.\gradlew.bat :app:lintDebug`。
- 模拟器硬规则：内存 ≥4GB；adb 显式 `-s emulator-5554`；只关自己启动的实例；严禁 `uninstall` / `pm clear` / `-wipe-data`（升级用 `install -r`，改数前 `run-as` 快照并恢复）；应用锁测试固定 PIN `123456` 测后关闭；不点购买、不写用户真实数据。真机操作前逐次确认授权与序列号。

## 硬约束与代码约定

1. **合规**：正式名称「清欢账本」，禁止新增旧品牌“团团记账”用户可见文案（R16）；不做 AI 陪伴/情感陪聊，V1 默认纯离线，真实外发需另行授权；商店文案无理财/借贷/收益/广告诱导，导出免费完整；仅用系统/免费商用素材（见 [品牌生成记录](docs/mascot-generation.md)）。
2. **架构**：纯逻辑放 `:core:*` / `:engine:*`（R17 禁引 Android/Room/Compose）；金额用分 `Long` + `MoneyParser`；缺失分类落方向隔离“待分类”；协程异常用 `runCatchingCancellable` 不吞 `CancellationException`；新规则优先落入测试、Lint 或 `scripts/verify_project_rules.ps1`。
3. **在线智记完全权限**：外部 AI 开启且已授权时，除越界安全拦截、破坏性原生二次确认、纯本机记忆命令与附件逐次确认外，所有账务自然语言（含查账、退款/报销冲减、候选账单点选承接、改账/删账/目录/资产/订阅/模板/周期/AA 等）一律交由在线 AI 工具回路主导，**禁止新增前置本地意图正则截胡在线模型或剪断同任务查账/选单上下文**；金额、可冲减余额与权限校验统一落在执行层 `LocalLedgerHarnessExecutor`，本地引擎仅作离线兜底。AI 回归与评测须从真实入口（`TurnPlanner` / `AiBookkeepingAgent` / UI 回调文案）覆盖多轮与脏数据场景。
4. **验收**：按 `docs/agent-governance.yaml` 独立验收，OpenCode 限 `deepseek-*-flash` 或 `hy4.1-flash`。
