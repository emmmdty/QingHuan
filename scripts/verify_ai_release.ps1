# 只发送仓库内的合成案例。任一路径缺凭据、跳过、部分通过或报告不完整均阻断发布。
[CmdletBinding()]
param()
$ErrorActionPreference = 'Stop'
Push-Location (Join-Path $PSScriptRoot '..')
$names = 'API_KEY','BASE_URL','MODEL','LIMITS','CAPABILITIES','CASE_LIMIT','TIMEOUT_MS','CONCURRENCY'
$before = @{}
foreach ($name in $names) { $before[$name] = [Environment]::GetEnvironmentVariable("QH_REAL_LLM_$name") }
$failed = @()
$path = 'build/reports/external-model-eval/' + [guid]::NewGuid().ToString('N')
try {
    & python -I scripts/generate_synthetic_fixtures.py --check
    if ($LASTEXITCODE -ne 0) { throw '合成夹具校验失败，评测未启动' }
    $env:QH_REAL_LLM_LIMITS = $null
    $env:QH_REAL_LLM_CAPABILITIES = $null
    $env:QH_REAL_LLM_CASE_LIMIT = $null
    $env:QH_REAL_LLM_TIMEOUT_MS = '60000'
    $env:QH_REAL_LLM_CONCURRENCY = '4'
    foreach ($model in 'deepseek-v4.1-flash','hy4-flash','deepseek-chat') {
        $useLocalGo = $false
        if ($model -eq 'deepseek-chat') {
            $env:QH_REAL_LLM_BASE_URL = 'https://api.deepseek.com/v1'
            $env:QH_REAL_LLM_API_KEY = $env:DEEPSEEK_API_KEY
            if ([string]::IsNullOrWhiteSpace($env:QH_REAL_LLM_API_KEY)) {
                $failed += "$model 缺少 DEEPSEEK_API_KEY"
                continue
            }
        } else {
            $env:QH_REAL_LLM_BASE_URL = 'https://opencode.ai/inference/go/openai/v1'
            $env:QH_REAL_LLM_API_KEY = $env:OPENCODE_GO_API_KEY
            $useLocalGo = [string]::IsNullOrWhiteSpace($env:QH_REAL_LLM_API_KEY)
        }
        foreach ($suite in 'basic','tools') {
            $file = "$path/$model-$suite.json"
            $params = @('-Model',$model,'-ReportPath',$file)
            if ($useLocalGo) { $params += '-UseOpenCode' }
            if ($suite -eq 'tools') { $params += '-Capabilities' }
            & pwsh -NoProfile -File scripts/run_external_model_eval.ps1 @params
            if ($LASTEXITCODE -or !(Test-Path -LiteralPath $file)) {
                $failed += "$model $suite 未通过"
                continue
            }
            $r = Get-Content -Raw -LiteralPath $file | ConvertFrom-Json
            $ok = $r.status -ceq 'COMPLETED' -and $r.model -ceq $model -and $r.baseUrl -ceq $env:QH_REAL_LLM_BASE_URL
            if ($suite -eq 'tools') {
                $ok = $ok -and $r.totalCases -ge 15 -and $r.passedCases -eq $r.totalCases -and
                    @($r.cases.id | Sort-Object -Unique).Count -eq $r.totalCases -and
                    @($r.cases | Where-Object { $_.passed -ne $true }).Count -eq 0
            } else {
                $ok = $ok -and $r.totalCases -ge 38 -and $r.parseSuccessCount -eq $r.totalCases -and
                    $r.httpSuccessCases -eq $r.totalCases -and $r.accuracy.fullFieldMatchRate -eq 1 -and
                    $r.accuracy.rejectionAccuracy -eq 1 -and $r.idempotency.idempotencyRate -eq 1
            }
            if (!$ok) { $failed += "$model $suite 不满足完整验收条件" }
        }
    }
} finally {
    foreach ($name in $names) { [Environment]::SetEnvironmentVariable("QH_REAL_LLM_$name", $before[$name]) }
    Pop-Location
}
Write-Host "本轮报告 $path"
if ($failed.Count) {
    Write-Host ("禁止发布 · " + ($failed -join ' / '))
    exit 1
}
Write-Host '三条模型路径全部通过'
