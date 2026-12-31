# Agent 独立验收门禁。只运行确定性检查，不调用外部模型，也不修改源码。
# 用法: pwsh -NoProfile -ExecutionPolicy Bypass -File .\scripts\agent_acceptance.ps1
param(
    [string]$RepoRoot = "",
    [string]$Config = "",
    [string]$Output = "",
    [switch]$SkipGradle,
    [switch]$IncludePrototype
)

$ErrorActionPreference = "Stop"
$root = if ([string]::IsNullOrWhiteSpace($RepoRoot)) {
    (Resolve-Path (Join-Path $PSScriptRoot ".."))
} else {
    (Resolve-Path $RepoRoot)
}
Set-Location $root
$failures = [System.Collections.Generic.List[string]]::new()

function Invoke-Gate([string]$Name, [scriptblock]$Action) {
    Write-Host "[agent-gate] $Name"
    try {
        & $Action
        if ($LASTEXITCODE -ne 0) { throw "exit code $LASTEXITCODE" }
    } catch {
        $failures.Add("${Name}: $($_.Exception.Message)")
    }
}

$configPath = if ([string]::IsNullOrWhiteSpace($Config)) { $null } else { (Resolve-Path $Config).Path }
if ($null -ne $configPath) {
    $configData = Get-Content -LiteralPath $configPath -Raw -Encoding UTF8 | ConvertFrom-Json
    foreach ($gate in @($configData.gates)) {
        $gateName = [string]$gate.name
        $command = [string]$gate.command
        $arguments = @($gate.arguments | ForEach-Object { [string]$_ })
        Invoke-Gate $gateName { & $command @arguments }
    }
} else {
    Invoke-Gate "project-rules" { & pwsh -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify_project_rules.ps1 }
    Invoke-Gate "counterexamples" { & pwsh -NoProfile -ExecutionPolicy Bypass -File .\scripts\test_verify_project_rules_counterexample.ps1 }
    if ($IncludePrototype) {
        Invoke-Gate "prototype" { & npm --prefix design-demos test }
    }
    if (-not $SkipGradle) {
        Invoke-Gate "unit-tests" { & .\gradlew.bat test --no-daemon }
    }
}

$status = @(git status --short --branch -uall)
if ($status.Count -eq 0) { $failures.Add("git-status: no status output") }
Write-Host "[agent-gate] changed-files"
$status | ForEach-Object { Write-Host $_ }

$result = [ordered]@{
    agent = $env:AGENT_NAME
    model = $env:AGENT_MODEL
    commit = ((git rev-parse HEAD) | Select-Object -First 1)
    result = if ($failures.Count -eq 0) { "pass" } else { "fail" }
    commands = if ($null -ne $configPath) { @($configData.gates | ForEach-Object { "$($_.command) $($_.arguments -join ' ')" }) } else { @("verify_project_rules.ps1", "test_verify_project_rules_counterexample.ps1") + $(if ($IncludePrototype) { @("npm --prefix design-demos test") } else { @() }) + $(if ($SkipGradle) { @() } else { @("gradlew.bat test --no-daemon") }) }
    findings = @($failures)
    missing_coverage = @("本脚本不覆盖设备交互和真实模型请求，专项结果见 docs/STATE.yaml")
}
$json = $result | ConvertTo-Json -Depth 5
$json | Write-Output
if (-not [string]::IsNullOrWhiteSpace($Output)) {
    $outputPath = [IO.Path]::GetFullPath($Output, $root.Path)
    $json | Set-Content -LiteralPath $outputPath -Encoding UTF8
    Write-Host "[agent-gate] receipt=$outputPath"
}
if ($failures.Count -gt 0) { exit 1 }
