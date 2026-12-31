param(
    [Parameter(Mandatory = $true)]
    [string]$Serial,
    [Alias("Package")]
    [string]$PackageName = "com.tuanji.bookkeeping"
)

# 真机自动冒烟回归（无需手动点）：
# 1) 备份当前应用数据（结束时自动恢复）
# 2) 走通：按月预算/沿用上月/分类预算 -> CSV 导入（含重复去重与冲减关联）-> 冲减 -> 统计
# 3) 无论成功失败都恢复测试前数据并重启应用，校验账单金额回到基准
# 注意：需安装 debug 版 APK（run-as 才能备份/恢复数据）。

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$OutDir = Join-Path $RepoRoot ("build\device-smoke\" + (Get-Date -Format "yyyyMMdd-HHmmss"))
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

$script:Tid = 0
$script:TargetArgs = @()
$script:AdbCmdPrefix = "adb"
$script:ScreenW = 1280
$script:ScreenH = 2800
$script:ScaleX = 1.0
$script:ScaleY = 1.0

function Write-Log([string]$msg) {
    $line = "[{0}] {1}" -f (Get-Date -Format "HH:mm:ss"), $msg
    Write-Host $line
    Add-Content -Path (Join-Path $OutDir "run.log") -Value $line -Encoding UTF8
}

function Resolve-Target {
    if ([string]::IsNullOrWhiteSpace($Serial)) {
        throw "必须显式传入 -Serial（例如 -Serial emulator-5554）；禁止自动选择第一台 adb 设备，避免误操作真机。"
    }
    # 仅允许显式序列号（emulator-* 或真机序列号），始终按 -s 定向，不按 transport_id 猜设备。
    $script:TargetArgs = @("-s", $Serial)
    $script:AdbCmdPrefix = "adb -s $Serial"
}

function Init-ScreenMetrics {
    $raw = AdbText shell wm size
    $matches = [regex]::Matches(($raw -join " "), '(\d+)x(\d+)')
    if ($matches.Count -gt 0) {
        $last = $matches[$matches.Count - 1]
        $script:ScreenW = [int]$last.Groups[1].Value
        $script:ScreenH = [int]$last.Groups[2].Value
    }
    $script:ScaleX = $script:ScreenW / 1280.0
    $script:ScaleY = $script:ScreenH / 2800.0
    Write-Log "屏幕 $($script:ScreenW)x$($script:ScreenH)，坐标缩放 X=$([math]::Round($script:ScaleX, 3)) Y=$([math]::Round($script:ScaleY, 3))"
}

# ADB can exit nonzero for reasons that should abort the smoke run (device offline,
# app not installed, install/push failure, ...). Only commands explicitly added to
# $AdbExpectedFailures are allowed to fail without failing the run.
$script:AdbExpectedFailures = @()

function AdbCmd {
    param([switch]$AllowFailure)
    & adb @script:TargetArgs @args
    $exitCode = $LASTEXITCODE
    if ($exitCode -ne 0 -and -not $AllowFailure) {
        $cmdLine = "adb " + (($script:TargetArgs + $args) -join " ")
        $expected = $false
        foreach ($pattern in $script:AdbExpectedFailures) {
            if ($cmdLine -match $pattern) { $expected = $true; break }
        }
        if (-not $expected) {
            throw "ADB 命令失败 (exit=$exitCode): $cmdLine"
        }
    }
}

function AdbText {
    return ((AdbCmd @args) -join "`n")
}

function Get-UiXml {
    for ($i = 0; $i -lt 4; $i++) {
        try {
            AdbCmd shell rm -f /sdcard/tj_smoke_ui.xml | Out-Null
            AdbCmd shell "timeout 12 uiautomator dump /sdcard/tj_smoke_ui.xml" | Out-Null
            $raw = AdbText shell cat /sdcard/tj_smoke_ui.xml
            if ($raw -match "<hierarchy") {
                return [xml]($raw -replace '&#\d+;', '')
            }
        } catch { }
        Start-Sleep -Milliseconds 350
    }
    throw "无法读取界面 XML"
}

function Find-Node($xml, [string]$Pattern, [switch]$Exact, [switch]$Desc) {
    $attr = if ($Desc) { "content-desc" } else { "text" }
    foreach ($n in $xml.SelectNodes("//node")) {
        $v = $n.GetAttribute($attr)
        if ([string]::IsNullOrEmpty($v)) { continue }
        if ($Exact) {
            if ($v -eq $Pattern) { return $n }
        } else {
            if ($v.Contains($Pattern)) { return $n }
        }
    }
    return $null
}

# 兼容中文/英文系统界面文案（真机中文、模拟器英文）
function Find-AnyNode($xml, [string[]]$Patterns, [switch]$Desc) {
    foreach ($p in $Patterns) {
        $n = Find-Node -xml $xml -Pattern $p -Desc:$Desc
        if ($null -ne $n) { return $n }
    }
    return $null
}

# 在候选文本节点中挑宽度最大的（用于文件选择器左侧“Downloads/下载内容”抽屉项，避开标题）
function Get-WideNode($xml, [string[]]$Texts) {
    $best = $null
    $bestW = 0
    foreach ($n in $xml.SelectNodes("//node")) {
        $v = $n.GetAttribute("text")
        if ([string]::IsNullOrEmpty($v)) { continue }
        if (-not ($Texts -contains $v)) { continue }
        if ($n.GetAttribute("bounds") -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
            $w = [int]$Matches[3] - [int]$Matches[1]
            if ($w -gt $bestW) { $bestW = $w; $best = $n }
        }
    }
    return $best
}

function Wait-Node([string]$Pattern, [int]$TimeoutSec = 12, [switch]$Exact, [switch]$Desc) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        try {
            $xml = Get-UiXml
            $n = Find-Node -xml $xml -Pattern $Pattern -Exact:$Exact -Desc:$Desc
            if ($null -ne $n) { return $n }
        } catch { }
        Start-Sleep -Milliseconds 400
    }
    throw "等待界面元素超时：$Pattern"
}

function Wait-EditText([int]$TimeoutSec = 8) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        try {
            $xml = Get-UiXml
            $n = $xml.SelectSingleNode('//node[@class="android.widget.EditText"]')
            if ($null -ne $n) { return $n }
        } catch { }
        Start-Sleep -Milliseconds 300
    }
    throw "等待输入框超时"
}

function Get-NodeCenter($node) {
    if ($node.GetAttribute("bounds") -match '\[(\d+),(\d+)\]\[(\d+),(\d+)\]') {
        $x = ([int]$Matches[1] + [int]$Matches[3]) / 2
        $y = ([int]$Matches[2] + [int]$Matches[4]) / 2
        return @([int]$x, [int]$y)
    }
    throw "节点没有 bounds"
}

function Tap-Node($node) {
    $c = Get-NodeCenter $node
    AdbCmd shell input tap $c[0] $c[1] | Out-Null
    Start-Sleep -Milliseconds 600
}

function Tap-Text([string]$Pattern, [switch]$Exact) {
    $n = Wait-Node -Pattern $Pattern -Exact:$Exact
    Tap-Node $n
}

function Tap-Desc([string]$Desc) {
    $n = Wait-Node -Pattern $Desc -Desc
    Tap-Node $n
}

function Swipe-Up([int]$FromY = 2200, [int]$ToY = 900) {
    $x = [int]($script:ScreenW / 2)
    $fy = [int]($FromY * $script:ScaleY)
    $ty = [int]($ToY * $script:ScaleY)
    AdbCmd shell input swipe $x $fy $x $ty 300 | Out-Null
    Start-Sleep -Milliseconds 500
}

function Take-Screenshot([string]$Name) {
    $path = Join-Path $OutDir $Name
    $prefix = $script:AdbCmdPrefix
    cmd /c "$prefix exec-out screencap -p > `"$path`"" | Out-Null
}

function Get-HeroExpenseCents {
    $xml = Get-UiXml
    $bestY = 99999
    $bestText = $null
    foreach ($n in $xml.SelectNodes('//node[@text!=""]')) {
        $t = $n.GetAttribute("text")
        if ($t -match '^¥[\d,]+(\.\d+)?$') {
            if ($n.GetAttribute("bounds") -match '\[(\d+),(\d+)\]') {
                $y = [int]$Matches[2]
                if ($y -lt [int](1200 * $script:ScaleY) -and $y -lt $bestY) {
                    $bestY = $y
                    $bestText = $t
                }
            }
        }
    }
    if ($null -eq $bestText) { throw "未找到账单页金额" }
    $clean = ($bestText -replace '[¥,]', '')
    return [long]([decimal]::Parse($clean, [System.Globalization.CultureInfo]::InvariantCulture) * 100)
}

function Wait-HeroExpense([long]$ExpectedCents, [int]$TimeoutSec = 10) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    $last = -1L
    while ((Get-Date) -lt $deadline) {
        try {
            $last = Get-HeroExpenseCents
            if ($last -eq $ExpectedCents) { return }
        } catch { }
        Start-Sleep -Milliseconds 500
    }
    throw "账单页主金额不符合预期：期望 $ExpectedCents 分，实际 $last 分"
}

function Backup-AppData([string]$TarPath) {
    AdbCmd shell am force-stop $PackageName | Out-Null
    $prefix = $script:AdbCmdPrefix
    $cmd = "$prefix exec-out run-as $PackageName tar -cf - databases files shared_prefs > `"$TarPath`""
    cmd /c $cmd | Out-Null
    if (-not (Test-Path $TarPath) -or (Get-Item $TarPath).Length -lt 1000) { throw "备份应用数据失败" }
}

function Restore-AppData([string]$TarPath) {
    AdbCmd shell am force-stop $PackageName | Out-Null
    $extract = Join-Path $OutDir "restore_tmp"
    if (Test-Path $extract) { Remove-Item -Recurse -Force $extract }
    New-Item -ItemType Directory -Force -Path $extract | Out-Null
    tar -xf $TarPath -C $extract
    $files = @(Get-ChildItem -Recurse -File $extract)
    $cmds = New-Object System.Collections.Generic.List[string]
    $i = 0
    foreach ($f in $files) {
        $rel = $f.FullName.Substring($extract.Length + 1).Replace('\', '/')
        $tmp = "/data/local/tmp/tj_smoke_restore_$i"
        AdbCmd push $f.FullName $tmp | Out-Null
        AdbCmd shell chmod 644 $tmp | Out-Null
        $cmds.Add("cat $tmp > $rel")
        $i++
    }
    $sh = "run-as $PackageName sh -c '" + ($cmds -join "; ") + "'"
    $res = AdbText shell $sh
    if ($res -match "can't create|Permission denied|No such file") { throw "恢复数据失败：$res" }
    AdbCmd shell run-as $PackageName chmod 600 databases/tuanji_bookkeeping.db | Out-Null
    for ($j = 0; $j -lt $i; $j++) {
        AdbCmd shell rm -f "/data/local/tmp/tj_smoke_restore_$j" | Out-Null
    }
}

function Set-DialogInput([string]$Text) {
    $edit = Wait-EditText
    Tap-Node $edit
    Start-Sleep -Milliseconds 300
    AdbCmd shell input text $Text | Out-Null
    Start-Sleep -Milliseconds 500
    # 输入法弹出时会盖住弹窗按钮：仅在实际显示时按返回键收起键盘
    $ime = AdbText shell dumpsys input_method
    if (($ime -join "`n") -match 'mInputShown=true') {
        AdbCmd shell input keyevent 4 | Out-Null
        Start-Sleep -Milliseconds 400
    }
}

function Open-BillsTab {
    Tap-Text "账单" -Exact
    Start-Sleep -Milliseconds 500
}

$tarPath = Join-Path $OutDir "data_snapshot.tar"
$smokeCsvLocal = Join-Path $OutDir "tuanji_smoke.csv"
$smokeCsvDevice = "/sdcard/Download/tuanji_smoke.csv"
$didBackup = $false
$failed = $false
$errorMessage = ""
$baselineCents = -1L

try {
    Resolve-Target
    Init-ScreenMetrics
    Write-Log "设备 $($script:AdbCmdPrefix)，输出目录：$OutDir"
    Backup-AppData $tarPath
    $didBackup = $true
    Write-Log "已备份应用数据"

    AdbCmd shell am force-stop $PackageName | Out-Null
    AdbCmd shell am start -n "$PackageName/.MainActivity" | Out-Null
    Wait-Node "账单" -Exact -TimeoutSec 45 | Out-Null
    Write-Log "应用已启动"

    # ---------- 账单页基准 ----------
    Open-BillsTab
    Start-Sleep -Milliseconds 800
    $baselineCents = Get-HeroExpenseCents
    Write-Log "当前月净支出基准：$baselineCents 分"

    # ---------- 按月预算 + 沿用上月 + 分类预算 ----------
    $now = Get-Date
    $prev = $now.AddMonths(-1)
    $curLabel = "本月支出"
    $prevLabel = "$($prev.Year)年$($prev.Month)月支出"
    $expectOver = $baselineCents -ge 200
    $prevBudgetYuan = if ($expectOver) { [Math]::Max(1, [Math]::Floor($baselineCents / 200)) } else { 300 }

    Tap-Desc "上个月"
    Wait-Node $prevLabel -TimeoutSec 8 | Out-Null
    Tap-Text "去设置" -Exact
    Wait-Node "预算管理" -TimeoutSec 8 | Out-Null
    Wait-Node "还没有设置月度总预算" -TimeoutSec 8 | Out-Null
    Tap-Text "设置月度总预算" -Exact
    Set-DialogInput "$prevBudgetYuan"
    Tap-Text "保存" -Exact
    Wait-Node "预算 ¥$prevBudgetYuan" -TimeoutSec 8 | Out-Null
    Write-Log "已为上月设置总预算 ¥$prevBudgetYuan"
    Tap-Desc "返回"
    # 若界面因系统窗口/输入法切换回到其它 Tab，统一从底部账单入口回到账单页
    Open-BillsTab
    Wait-Node $prevLabel -TimeoutSec 8 | Out-Null

    Tap-Text "回本月" -Exact
    Wait-Node $curLabel -TimeoutSec 8 | Out-Null
    Tap-Text "去设置" -Exact
    Wait-Node "预算管理" -TimeoutSec 8 | Out-Null
    Wait-Node "沿用上月预算" -TimeoutSec 6 | Out-Null
    Tap-Text "沿用上月预算"
    Wait-Node "预算 ¥$prevBudgetYuan" -TimeoutSec 8 | Out-Null
    if ($expectOver) {
        Wait-Node "超支" -TimeoutSec 6 | Out-Null
    }
    Write-Log "已沿用上月预算"

    Tap-Text "添加分类" -Exact
    Wait-Node "选择要设预算的一级分类" -TimeoutSec 6 | Out-Null
    Tap-Text "餐饮美食" -Exact
    Set-DialogInput "100"
    Tap-Text "保存" -Exact
    Wait-Node "餐饮美食" -TimeoutSec 6 | Out-Null
    Take-Screenshot "01-budget.png"
    Tap-Desc "返回"
    Open-BillsTab
    Wait-Node $curLabel -TimeoutSec 8 | Out-Null
    Wait-Node "总预算 ¥$prevBudgetYuan" -TimeoutSec 6 | Out-Null
    Write-Log "预算步骤通过"

    # ---------- CSV 导入（去重 + 冲减关联） ----------
    $today = Get-Date -Format "yyyy-MM-dd"
    $csvLines = @(
        "日期时间,收支类型,一级分类,二级分类,金额(元),支付账户,消费平台,商户,关联人,所属账本,备注,记录ID,冲减自ID",
        "$today 11:11:00,支出,餐饮美食,三餐正餐,35.00,微信零钱,,冒烟面馆,,,冒烟导入,9001,",
        "$today 11:11:00,支出,餐饮美食,三餐正餐,35.00,微信零钱,,冒烟面馆,,,冒烟导入重复行,9002,",
        "$today 11:11:40,退款,餐饮美食,三餐正餐,5.00,微信零钱,,冒烟面馆,,,冒烟退款,9003,9001"
    )
    [IO.File]::WriteAllLines($smokeCsvLocal, $csvLines, (New-Object System.Text.UTF8Encoding($false)))
    AdbCmd push $smokeCsvLocal $smokeCsvDevice | Out-Null

    Tap-Text "我的" -Exact
    Start-Sleep -Milliseconds 900
    Tap-Text "数据管理" -Exact
    Start-Sleep -Milliseconds 500
    Tap-Node (Wait-Node -Pattern "导入账单" -Exact)
    Wait-Node "第 1 步：选择账单来源" -TimeoutSec 8 | Out-Null
    Tap-Text "通用 CSV" -Exact
    Start-Sleep -Milliseconds 400
    $xml = Get-UiXml
    $pickBtn = Find-Node -xml $xml -Pattern "选择 CSV 账单文件" -Exact
    if ($null -eq $pickBtn) {
        Swipe-Up 2300 1400
        $pickBtn = Wait-Node -Pattern "选择 CSV 账单文件" -Exact
    }
    $c = Get-NodeCenter $pickBtn
    if ($c[1] -gt [int](2350 * $script:ScaleY)) {
        Swipe-Up 2300 1300
        $pickBtn = Wait-Node -Pattern "选择 CSV 账单文件" -Exact
    }
    Tap-Node $pickBtn

    # 系统文件选择器
    Start-Sleep -Milliseconds 1200
    $pickerReady = $false
    $deadline = (Get-Date).AddSeconds(12)
    while ((Get-Date) -lt $deadline) {
        try {
            $xml = Get-UiXml
            if ($null -ne (Find-AnyNode -xml $xml -Patterns @("显示根目录", "Show roots") -Desc) -or
                $null -ne (Find-AnyNode -xml $xml -Patterns @("下载内容", "Downloads"))) {
                $pickerReady = $true
                break
            }
        } catch { }
        Start-Sleep -Milliseconds 500
    }
    if (-not $pickerReady) { throw "系统文件选择器未打开" }

    $xml = Get-UiXml
    $menu = Find-AnyNode -xml $xml -Patterns @("显示根目录", "Show roots") -Desc
    if ($null -ne $menu) {
        Tap-Node $menu
        Start-Sleep -Milliseconds 700
        $xml = Get-UiXml
        $downloadsItem = Get-WideNode -xml $xml -Texts @("下载内容", "Downloads")
        if ($null -eq $downloadsItem) {
            $downloadsItem = Find-AnyNode -xml $xml -Patterns @("下载内容", "Downloads")
        }
        if ($null -eq $downloadsItem) { throw "文件选择器里没找到 Downloads 入口" }
        Tap-Node $downloadsItem
        Start-Sleep -Milliseconds 900
    }

    $fileNode = $null
    for ($try = 0; $try -lt 7; $try++) {
        $xml = Get-UiXml
        $fileNode = Find-Node -xml $xml -Pattern "tuanji_smoke.csv" -Exact
        if ($null -ne $fileNode) { break }
        Swipe-Up 2300 1300
        Start-Sleep -Milliseconds 400
    }
    if ($null -eq $fileNode) { throw "文件选择器里没找到 tuanji_smoke.csv" }
    Tap-Node $fileNode

    # 回到向导
    Start-Sleep -Milliseconds 1500
    $foundPreview = $false
    for ($try = 0; $try -lt 6; $try++) {
        $xml = Get-UiXml
        if ($null -ne (Find-Node -xml $xml -Pattern "已解析 3 笔") -or $null -ne (Find-Node -xml $xml -Pattern "确认导入 2 笔账单")) {
            $foundPreview = $true
            break
        }
        Swipe-Up 2300 800
        Start-Sleep -Milliseconds 400
    }
    if (-not $foundPreview) { throw "未看到 CSV 导入预览" }

    for ($try = 0; $try -lt 4; $try++) {
        $xml = Get-UiXml
        if ($null -ne (Find-Node -xml $xml -Pattern "冲减自：") -and $null -ne (Find-Node -xml $xml -Pattern "疑似重复 1 笔")) { break }
        Swipe-Up 2000 1200
        Start-Sleep -Milliseconds 300
    }
    Wait-Node "疑似重复 1 笔，已排除 1 笔" -TimeoutSec 6 | Out-Null
    Wait-Node "冲减自：" -TimeoutSec 6 | Out-Null
    Wait-Node "确认导入 2 笔账单" -Exact -TimeoutSec 6 | Out-Null
    Take-Screenshot "02-import-preview.png"
    Tap-Text "确认导入 2 笔账单" -Exact
    Start-Sleep -Milliseconds 1500
    AdbCmd shell input keyevent 4 | Out-Null
    Start-Sleep -Milliseconds 700
    Open-BillsTab
    Wait-HeroExpense ($baselineCents + 3000) 10
    Take-Screenshot "03-after-import.png"
    Write-Log "CSV 导入步骤通过（净支出 +30 元 = 35 支出 - 5 退款）"

    # ---------- 冲减 ----------
    $xml = Get-UiXml
    $expenseNode = $null
    foreach ($n in $xml.SelectNodes('//node[@text!=""]')) {
        $t = $n.GetAttribute("text")
        if ($t -match '^[-−]¥([\d,]+(?:\.\d+)?)$') {
            $amountCents = [long]([decimal]::Parse(($Matches[1] -replace ',', ''), [System.Globalization.CultureInfo]::InvariantCulture) * 100)
            if ($amountCents -gt 500 -and $n.GetAttribute("bounds") -match '\[(\d+),(\d+)\]') {
                $y = [int]$Matches[2]
                if ($y -gt [int](1100 * $script:ScaleY)) { $expenseNode = $n; break }
            }
        }
    }
    if ($null -eq $expenseNode) { throw "未找到可冲减的支出行" }
    Tap-Node $expenseNode
    Wait-Node "账单详情" -TimeoutSec 8 | Out-Null
    Tap-Text "退款 / 冲减" -Exact
    Wait-Node "冲减自：" -TimeoutSec 8 | Out-Null
    Tap-Text "5" -Exact
    Tap-Text "完成" -Exact
    Start-Sleep -Milliseconds 600
    Open-BillsTab
    Wait-HeroExpense ($baselineCents + 2500) 10
    Wait-Node "已扣退款/报销" -TimeoutSec 8 | Out-Null
    Take-Screenshot "04-offset.png"
    Write-Log "冲减步骤通过（净支出再减 5 元）"

    # ---------- 统计（P2 起为底部一级 Tab，不再从账单右上角弹窗进入） ----------
    Tap-Text "统计" -Exact
    Wait-Node "分类构成" -TimeoutSec 8 | Out-Null
    Wait-Node "支出" -Exact -TimeoutSec 6 | Out-Null
    Swipe-Up 2200 900
    Wait-Node "餐饮美食" -TimeoutSec 6 | Out-Null
    Take-Screenshot "05-stats.png"
    Open-BillsTab
    Wait-Node $curLabel -TimeoutSec 8 | Out-Null
    Write-Log "统计步骤通过"
} catch {
    $failed = $true
    $errorMessage = $_.Exception.Message
    Write-Log "执行失败：$errorMessage"
    try { Take-Screenshot "99-failure.png" } catch { }
} finally {
    try { AdbCmd shell rm -f $smokeCsvDevice | Out-Null } catch { }
    if ($didBackup) {
        try {
            Restore-AppData $tarPath
            Write-Log "已恢复测试前数据"
            AdbCmd shell am start -n "$PackageName/.MainActivity" | Out-Null
            Wait-Node "账单" -Exact -TimeoutSec 45 | Out-Null
            if ($baselineCents -ge 0) {
                Open-BillsTab
                Wait-HeroExpense $baselineCents 10
                Write-Log "恢复后数据校验通过（净支出 $baselineCents 分）"
            }
        } catch {
            $failed = $true
            $restoreErr = $_.Exception.Message
            $errorMessage = "$errorMessage；恢复数据/校验失败：$restoreErr"
            Write-Log $errorMessage
        }
    }
}

$resultPath = Join-Path $OutDir "result.txt"
if ($failed) {
    "FAIL: $errorMessage`noutput=$OutDir" | Set-Content -Path $resultPath -Encoding UTF8
    Write-Host "FAIL: $errorMessage"
    exit 1
} else {
    "PASS`noutput=$OutDir`nbaselineCents=$baselineCents" | Set-Content -Path $resultPath -Encoding UTF8
    Write-Host "PASS -> $OutDir"
    exit 0
}
