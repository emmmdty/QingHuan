# 智记模型评测

## 2.4 发布检查

以下命令和合成校验仅适用于当前候选快照。历史标签 `v2.4.0` 的源码仍含旧测试夹具，禁止向外部模型发送历史样本。

```powershell
pwsh -NoProfile -File scripts/verify_ai_release.ps1
```

真实外发须单独取得授权，核对合成清单、发送字段、目标地址和独立工具场景后再运行。Gradle 离线模式不拦截模型请求。脚本向下表中的服务发送测试样例，可能消耗额度。不要放入真机账本、聊天记录或生产凭据。

| 路径 | 模型 | 测试凭据 |
| --- | --- | --- |
| OpenCode Go | `deepseek-v4.1-flash` | `OPENCODE_GO_API_KEY` 或本机 OpenCode 登录 |
| OpenCode Go | `hy4-flash` | 同上 |
| DeepSeek 官方 | `deepseek-chat` | `DEEPSEEK_API_KEY` |

每个模型独立执行 38 条基础样例和 15 项工具场景。基础检查包括字段匹配、拒答与重复提交，工具检查包括汇总、明细、修改、歧义、删除、合并、资产盘点、自检、域外请求、总预算、主题和权限引导。工具评测在合成网关上检查模型的计划，实际 Room 与界面另跑 Android 测试。当前场景不能代表全部手工能力。

每次生成新的 `build/reports/external-model-eval/<随机目录>`。命令非零退出、缺报告、模型或地址不匹配、部分通过与缺凭据均阻断发布。先核对失败样例再处理，不能复用旧报告填补缺失。不要提交报告或密钥。

## 单项调试与历史基线

普通单测只使用固定样本和本机回环服务。以下两个专项会向 OpenCode Go 发送数据，需要用户授权。

```powershell
$env:QH_REAL_LLM_CONCURRENCY = '8'
pwsh -NoProfile -File scripts/run_external_model_eval.ps1 -UseOpenCode
pwsh -NoProfile -File scripts/run_external_model_eval.ps1 -UseOpenCode -Limits
```

`-UseOpenCode` 只读本机 OpenCode 数据库中的活动 Go 凭据，使用固定的 OpenCode Go 端点。默认模型为 `hy4-flash`，可用 `-Model` 覆盖。不带此开关时由环境变量 `QH_REAL_LLM_API_KEY` 提供凭据，可用 `QH_REAL_LLM_BASE_URL` 和 `QH_REAL_LLM_MODEL` 覆盖服务地址和模型。调用前须核对实际模型和端点是否与外发授权一致。缺凭据退出 2。报告在 `build/reports/external-model-eval/`，可用 `-ReportPath` 指定文件。

- 常规评测向模型逐条发送 32 条模拟口语和 6 条不应记账的请求，附测试分类、账本、平台和账户目录。使用 App 的写入提示词、HTTP 客户端、协议解析与目录映射。记账按金额、方向、分类、日期全部匹配计分。拒绝要求 `chat` 且无草稿。这里故意直测模型，App 的本地拒绝逻辑单独验证。重复提交通过内存网关验证，不写手机账本。任一用例不符时报告标为 `FAILED`，命令返回非零。
- `-Limits` 把多笔记账合成一条消息，先用 32 条口语，再从样本中另取最多 64 笔支出的日期、商户和金额，逐级增加到 96 笔，首次失败后在相邻档间二分探测。按原顺序核对笔数、金额、方向和日期，不核对分类。hy4-flash 的记账输入少于 200 字符时输出上限为 4096 tokens，200–599 字符为 6144 tokens，达到 600 字符为 8192 tokens。这里只记录观测边界，模型输出可能波动。
- 默认串行、单次超时 30 秒、零重试。可设置 `QH_REAL_LLM_CONCURRENCY`（1–8）、`QH_REAL_LLM_TIMEOUT_MS`、`QH_REAL_LLM_MAX_RETRIES`、`QH_REAL_LLM_RETRY_DELAY_MS`（线性退避）和 `QH_REAL_LLM_CASE_LIMIT`（仅常规评测取前 N 条，不能限制批量探测）。延迟分位数按请求尝试统计。并发配置和重试只用于常规评测。

## 重建样本

Python 3.12+ 标准库生成固定种子 73019、上海时区、基准日 2025-03-18 的合成账本和设备目录。引擎 TSV 另用其契约日 2026-12-19。生成器只写固定测试路径，无导入参数。清单位于 `app/src/test/resources/real-bill/synthetic_manifest.json`，摘要按 UTF-8、LF 计算。三项月度查询只在本地单测独立核算。

两个 PowerShell 入口和 Gradle 专项任务都会先执行生成器的 `--check`。JVM 再按固定的清单摘要核对实际类路径中的口语、样本行与统计文件，直接解析校验过的内容。缺失或不一致时拒发。变更生成器后先复核全部产物，再更新 `RealBillTestSupport.kt` 中的 `EVAL_MANIFEST_SHA256` 并运行下列回归。

```powershell
python -I scripts/generate_synthetic_fixtures.py
python -I scripts/generate_synthetic_fixtures.py --check
.\gradlew.bat --offline :app:testDebugUnitTest --tests "*RealBill*" --tests "*ExternalModelEvalHarnessTest"
```

暂存所有预期改动后，用 `pwsh -NoProfile -File scripts/verify_public_data.ps1 -Strict` 检查实际 Git 暂存区和合成清单。加 `-Path <目录>` 可检查独立导出目录（含被忽略的文件）。此检查不覆盖历史、图片像素或外发授权。历史评测结果不能代替新样本的回归验证。
