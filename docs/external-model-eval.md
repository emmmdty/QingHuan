# 智记模型评测

## 2.4 发布检查

```powershell
pwsh -NoProfile -File scripts/verify_ai_release.ps1
```

在已准备好 Gradle 离线依赖的环境中运行。脚本向下表中的服务发送测试样例，可能消耗额度。不要放入真机账本、聊天记录或生产凭据。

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

`-UseOpenCode` 只读本机 OpenCode 数据库中的活动 Go 凭据，固定使用 OpenCode Go 的 `hy4-flash`。不带此开关时由环境变量 `QH_REAL_LLM_API_KEY` 提供凭据，可用 `QH_REAL_LLM_BASE_URL` 和 `QH_REAL_LLM_MODEL` 覆盖服务地址和模型。缺凭据退出 2。报告在 `build/reports/external-model-eval/`，可用 `-ReportPath` 指定文件。

- 常规评测向模型逐条发送 32 条模拟口语和 6 条不应记账的请求，附测试分类、账本、平台和账户目录。使用 App 的写入提示词、HTTP 客户端、协议解析与目录映射。记账按金额、方向、分类、日期全部匹配计分。拒绝要求 `chat` 且无草稿。这里故意直测模型，App 的本地拒绝逻辑单独验证。重复提交通过内存网关验证，不写手机账本。任一用例不符时报告标为 `FAILED`，命令返回非零。
- `-Limits` 先从 240 行样本在本机查出当月支出、上月支出、当月收入，对照独立计算的笔数和分值，再发汇总让模型解读。随后把多笔记账合成一条消息，先用 32 条口语，再从样本中另取最多 64 笔支出的日期、商户和金额，逐级增加到 96 笔，首次失败后在相邻档间二分探测。按原顺序核对笔数、金额、方向和日期，不核对分类。hy4-flash 的记账输入达到 200 字符时，输出上限从 3072 提高到 6144 tokens。这里只记录观测边界，模型输出可能波动。
- 默认串行、单次超时 30 秒、零重试。可设置 `QH_REAL_LLM_CONCURRENCY`（1–8）、`QH_REAL_LLM_TIMEOUT_MS`、`QH_REAL_LLM_MAX_RETRIES`、`QH_REAL_LLM_RETRY_DELAY_MS`（线性退避）和 `QH_REAL_LLM_CASE_LIMIT`（取前 N 条）。延迟分位数按请求尝试统计。并发配置和重试只用于常规评测。

## 重建样本

使用带 openpyxl 的 Python。固定种子和基准日 2026-12-29，脱敏合成夹具输出在 `app/src/test/resources/real-bill/`。原始个人账单留在本机，切勿提交到公开仓库。模拟口语以文本形式输入。

```powershell
python scripts/derive_real_bill_samples.py --xlsx "<本机目录>\sample_bills.xlsx"
.\gradlew.bat --offline :app:testDebugUnitTest --tests "*RealBill*" --tests "*ExternalModelEvalHarnessTest"
```
