# 显式启动才联网。普通单测只连接本地回环服务。
param(
    [switch]$UseOpenCode,
    [switch]$Limits,
    [switch]$Capabilities,
    [string]$Model = "",
    [string]$ReportPath = ""
)
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
$previous = @{}
foreach ($name in 'API_KEY','BASE_URL','MODEL','LIMITS','CAPABILITIES','REPORT_PATH') {
    $previous[$name] = [Environment]::GetEnvironmentVariable("QH_REAL_LLM_$name")
}
try {
    & python -I scripts/generate_synthetic_fixtures.py --check
    if ($LASTEXITCODE -ne 0) { throw '合成夹具校验失败，评测未启动' }
    if ($UseOpenCode) {
        # 本地凭据只能发往指定的 OpenCode Go 地址。密钥不进入命令行和报告。
        $env:QH_REAL_LLM_BASE_URL = 'https://opencode.ai/inference/go/openai/v1'
        $env:QH_REAL_LLM_MODEL = if ([string]::IsNullOrWhiteSpace($Model)) { 'hy4-flash' } else { $Model }
        $env:QH_REAL_LLM_API_KEY = @"
import json, sqlite3
from pathlib import Path
path = Path.home() / '.local/share/opencode/opencode.db'
with sqlite3.connect(path.as_uri() + '?mode=ro', uri=True) as db:
    row = db.execute("SELECT value FROM credential WHERE integration_id='opencode-go' AND active=1").fetchone()
    if row:
        print(json.loads(row[0]).get('key', ''))
"@ | python -
        if ($LASTEXITCODE) { throw '无法读取本机 OpenCode Go 凭据' }
    } elseif (![string]::IsNullOrWhiteSpace($Model)) {
        $env:QH_REAL_LLM_MODEL = $Model
    }
    if ([string]::IsNullOrWhiteSpace($env:QH_REAL_LLM_API_KEY)) {
        '{"status":"NOT_RUN","reason":"缺少模型凭据，未发送请求"}'
        exit 2
    }
    if ($Capabilities) {
        $env:QH_REAL_LLM_CAPABILITIES = '1'
        if (!$ReportPath) {
            $safeModel = ($env:QH_REAL_LLM_MODEL -replace '[^a-zA-Z0-9._-]', '_')
            $ReportPath = "build/reports/external-model-eval/capabilities-$safeModel.json"
        }
    }
    if ($Limits) {
        $env:QH_REAL_LLM_LIMITS = '1'
        if (!$ReportPath) { $ReportPath = 'build/reports/external-model-eval/limits.json' }
    }
    if ($ReportPath) { $env:QH_REAL_LLM_REPORT_PATH = $ReportPath }
    & .\gradlew.bat --offline -I scripts/external_model_eval.init.gradle.kts :app:externalModelEval --console=plain
    exit $LASTEXITCODE
} finally {
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable("QH_REAL_LLM_$name", $previous[$name])
    }
    Pop-Location
}
