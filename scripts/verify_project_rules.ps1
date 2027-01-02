# 项目规则检查器（R01–R19：代码、Schema、性能、模块依赖、协程取消安全与品牌规则）
# 用法: pwsh -NoProfile -ExecutionPolicy Bypass -File .\scripts\verify_project_rules.ps1 [-RepoRoot <path>]
# 退出码: 0 = 无错误，1 = 至少一条错误。每条发现输出: [Rxx] file:line message
param([string]$RepoRoot = "")

$ErrorActionPreference = "Stop"
$defaultRoot = (Resolve-Path -Path (Split-Path -Parent $PSScriptRoot)).Path
$script:RepoRoot = if ([string]::IsNullOrWhiteSpace($RepoRoot)) {
    $defaultRoot.TrimEnd([char]'\', [char]'/')
} else {
    (Resolve-Path -Path $RepoRoot).Path.TrimEnd([char]'\', [char]'/')
}
$script:Errors = [System.Collections.Generic.List[string]]::new()

function Add-Finding([string]$rule, [string]$file, [int]$line, [string]$message) {
    $script:Errors.Add(("[R{0}] {1}:{2} {3}" -f $rule, $file, [Math]::Max(1, $line), $message))
}

function Read-Text([string]$fullPath) {
    if (-not (Test-Path -LiteralPath $fullPath -PathType Leaf)) { return $null }
    $raw = Get-Content -LiteralPath $fullPath -Raw -Encoding UTF8
    if ($null -eq $raw) { return "" }
    if ($raw.Length -gt 0 -and [int][char]$raw[0] -eq 0xFEFF) { $raw = $raw.Substring(1) }
    return ($raw -replace "`r`n", "`n" -replace "`r", "`n")
}

function Rel([string]$fullPath) {
    return $fullPath.Substring($script:RepoRoot.Length + 1).Replace('\', '/')
}

function In-BuildPath([string]$fullPath) {
    $parts = (Rel $fullPath) -split '/'
    return [bool]($parts | Where-Object { $_ -in @('.git', '.gradle', '.kotlin', 'build') })
}

function Line-Of([string]$text, [int]$index) {
    if ($index -le 0) { return 1 }
    return ($text.Substring(0, [Math]::Min($index, $text.Length)) -split "`n").Count
}

function Get-BraceBlock([string]$text, [int]$startIndex) {
    $open = $text.IndexOf('{', $startIndex)
    if ($open -lt 0) { return $null }
    $depth = 0
    for ($i = $open; $i -lt $text.Length; $i++) {
        if ($text[$i] -eq '{') { $depth++ }
        elseif ($text[$i] -eq '}') {
            $depth--
            if ($depth -eq 0) { return @{ Text = $text.Substring($open, $i - $open + 1); Index = $open } }
        }
    }
    return $null
}

$buildFiles = @(Get-ChildItem -LiteralPath $script:RepoRoot -Recurse -File -Filter 'build.gradle.kts' -ErrorAction SilentlyContinue |
    Where-Object { -not (In-BuildPath $_.FullName) })
$moduleDirs = @()
foreach ($bf in $buildFiles) {
    $modDir = Split-Path -Parent $bf.FullName
    if ($modDir -ne $script:RepoRoot) { $moduleDirs += $modDir }
}
$mainKt = @()
$testFiles = @()
foreach ($modDir in $moduleDirs) {
    foreach ($sub in @('src/main/java', 'src/main/kotlin')) {
        $p = Join-Path $modDir $sub
        if (Test-Path -LiteralPath $p) { $mainKt += @(Get-ChildItem -LiteralPath $p -Recurse -File -Filter '*.kt') }
    }
    foreach ($sub in @('src/test', 'src/androidTest')) {
        $p = Join-Path $modDir $sub
        if (Test-Path -LiteralPath $p) {
            $testFiles += @(Get-ChildItem -LiteralPath $p -Recurse -File -Filter '*.kt')
            $testFiles += @(Get-ChildItem -LiteralPath $p -Recurse -File -Filter '*.java')
        }
    }
}

# R01 no-disabled-tests -------------------------------------------------------
$r01Pattern = '@Ignore|@Disabled|\bassumeTrue\s*\(|\bassumeFalse\s*\(|(//|/\*|\*)\s*@Test|assertTrue\s*\(\s*true\s*\)'
foreach ($f in $testFiles) {
    $lines = (Read-Text $f.FullName) -split "`n"
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ([regex]::IsMatch($lines[$i], $r01Pattern)) {
            Add-Finding '01' (Rel $f.FullName) ($i + 1) ("禁用/跳过的测试标记: " + $lines[$i].Trim())
        }
    }
}

# R02 export-schema -----------------------------------------------------------
foreach ($f in $mainKt) {
    $lines = (Read-Text $f.FullName) -split "`n"
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ([regex]::IsMatch($lines[$i], 'exportSchema\s*=\s*false')) {
            Add-Finding '02' (Rel $f.FullName) ($i + 1) 'Room 数据库禁止 exportSchema = false，应导出 schema'
        }
    }
}
foreach ($modDir in $moduleDirs) {
    $modKt = @($mainKt | Where-Object { $_.FullName.StartsWith($modDir + [IO.Path]::DirectorySeparatorChar) })
    $hasDb = $false
    foreach ($f in $modKt) {
        if ((Read-Text $f.FullName) -match '@(?:[A-Za-z_][\w.]*\.)?Database\s*\(') { $hasDb = $true; break }
    }
    if (-not $hasDb) { continue }
    $modRel = Rel $modDir
    $buildText = Read-Text (Join-Path $modDir 'build.gradle.kts')
    if ($null -eq $buildText -or $buildText -notmatch 'room\.schemaLocation') {
        Add-Finding '02' "$modRel/build.gradle.kts" 1 'Room 模块缺少 room.schemaLocation 导出配置'
    }
    $schemaDir = Join-Path $modDir 'schemas'
    $schemas = if (Test-Path -LiteralPath $schemaDir) {
        @(Get-ChildItem -LiteralPath $schemaDir -Recurse -File -Filter '*.json' -ErrorAction SilentlyContinue)
    } else { @() }
    if ($schemas.Count -eq 0) {
        Add-Finding '02' "$modRel/schemas" 1 'Room 模块缺少导出的 schema JSON'
        continue
    }
    $dbVersions = @()
    foreach ($f in $modKt) {
        $source = Read-Text $f.FullName
        if ($null -eq $source) { continue }
        foreach ($dm in [regex]::Matches($source, '@(?:[A-Za-z_][\w.]*\.)?Database\s*\(')) {
            $open = $source.IndexOf('(', $dm.Index)
            if ($open -lt 0) { continue }
            $depth = 0
            $close = -1
            for ($ci = $open; $ci -lt $source.Length; $ci++) {
                if ($source[$ci] -eq '(') { $depth++ }
                elseif ($source[$ci] -eq ')') {
                    $depth--
                    if ($depth -eq 0) { $close = $ci; break }
                }
            }
            if ($close -lt 0) { continue }
            $header = $source.Substring($open, $close - $open + 1)
            $vm = [regex]::Match($header, '\bversion\s*=\s*(\d+)')
            if ($vm.Success) {
                $ver = [int]$vm.Groups[1].Value
                $dbVersions += $ver
                if (-not ($schemas | Where-Object { $_.Name -eq "$ver.json" })) {
                    Add-Finding '02' (Rel $f.FullName) (Line-Of $source ($open + $vm.Index)) "Room version=$ver 缺少导出的 $ver.json（schema 与源码版本漂移）"
                }
            }
        }
    }
    if ($dbVersions.Count -gt 0) {
        $current = ($dbVersions | Measure-Object -Maximum).Maximum
        for ($v = 1; $v -le $current; $v++) {
            if (-not ($schemas | Where-Object { $_.Name -eq "$v.json" })) {
                Add-Finding '02' "$modRel/schemas" 1 "缺少历史 schema $v.json（1..$current 需齐全以支持迁移验证）"
            }
        }
        foreach ($s in $schemas) {
            if ($s.BaseName -match '^\d+$' -and [int]$s.BaseName -gt $current) {
                Add-Finding '02' (Rel $s.FullName) 1 "导出的 schema $($s.Name) 高于当前 @Database version=$current（未应用或导出残留）"
            }
        }
        $migrationEdges = [System.Collections.Generic.HashSet[string]]::new()
        foreach ($f in $modKt) {
            $source = Read-Text $f.FullName
            if ($null -eq $source) { continue }
            foreach ($mm in [regex]::Matches($source, 'Migration\s*\(\s*(\d+)\s*,\s*(\d+)\s*\)')) {
                $migrationEdges.Add("$($mm.Groups[1].Value)->$($mm.Groups[2].Value)") | Out-Null
            }
        }
        for ($v = 2; $v -le $current; $v++) {
            if (-not $migrationEdges.Contains("$($v - 1)->$v")) {
                Add-Finding '02' "$modRel" 1 "缺少 $($v - 1)→$v 的 Room Migration 声明（schema 升版必须提供迁移）"
            }
        }
    }
}

# R03 release-minify ----------------------------------------------------------
$gradleRel = 'app/build.gradle.kts'
$gradleText = Read-Text (Join-Path $script:RepoRoot $gradleRel)
if ($null -eq $gradleText) {
    Add-Finding '03' $gradleRel 1 'app/build.gradle.kts 不存在'
} else {
    $m = [regex]::Match($gradleText, '(?m)^[ \t]*release[ \t]*\{')
    if (-not $m.Success) {
        Add-Finding '03' $gradleRel 1 '未找到 release {} 块'
    } else {
        $block = Get-BraceBlock $gradleText $m.Index
        if ($null -eq $block -or $block.Text -notmatch 'isMinifyEnabled\s*=\s*true') {
            Add-Finding '03' $gradleRel (Line-Of $gradleText $m.Index) 'release 块缺少 isMinifyEnabled = true'
        }
    }
}

# R11 no-full-load-in-import --------------------------------------------------
# 注意：用整段文本中的函数声明位置作为起点，不能拿“行长度”当字符索引。
$importFnPattern = [regex]'(?m)^[ \t]*(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:public|private|internal|protected|override|open|final|inline|suspend|operator|infix|tailrec)\s+)*fun\s+\w*[Ii]mport\w*\s*\('
foreach ($f in $mainKt) {
    $text = Read-Text $f.FullName
    if ($null -eq $text) { continue }
    foreach ($fn in $importFnPattern.Matches($text)) {
        $block = Get-BraceBlock $text $fn.Index
        if ($null -eq $block) { continue }
        foreach ($hit in [regex]::Matches($block.Text, 'getAllActiveEntities\s*\(')) {
            Add-Finding '11' (Rel $f.FullName) (Line-Of $text ($block.Index + $hit.Index)) '导入路径禁止全量加载 getAllActiveEntities()'
        }
    }
}

# R12 no-observeAllMessages ------------------------------------------------
foreach ($f in $mainKt) {
    $rel = Rel $f.FullName
    $lines = (Read-Text $f.FullName) -split "`n"
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ($lines[$i] -match 'observeAllMessages') {
            Add-Finding '12' $rel ($i + 1) '禁止全量消息观察 observeAllMessages（会话消息必须按 sessionId 限定）'
        }
    }
}

# R13 no-widget-hardcoded-totals ---------------------------------------------
$widgetFiles = @(Get-ChildItem -LiteralPath $script:RepoRoot -Recurse -File -Filter 'widget_quick_bookkeeping.xml' -ErrorAction SilentlyContinue |
    Where-Object { -not (In-BuildPath $_.FullName) })
foreach ($wf in $widgetFiles) {
    $lines = (Read-Text $wf.FullName) -split "`n"
    for ($i = 0; $i -lt $lines.Count; $i++) {
        if ([regex]::IsMatch($lines[$i], '¥\s*\d')) {
            Add-Finding '13' (Rel $wf.FullName) ($i + 1) ("小组件布局硬编码金额: " + $lines[$i].Trim())
        }
    }
}

# R16 no-legacy-brand-in-user-facing-text -------------------------------------
$userFacingFiles = @()
foreach ($modDir in $moduleDirs) {
    $resDir = Join-Path $modDir 'src/main/res'
    if (Test-Path -LiteralPath $resDir) {
        $userFacingFiles += @(Get-ChildItem -LiteralPath $resDir -Recurse -File -Filter '*.xml')
    }
    $manifest = Join-Path $modDir 'src/main/AndroidManifest.xml'
    if (Test-Path -LiteralPath $manifest) { $userFacingFiles += (Get-Item -LiteralPath $manifest) }
}
$userFacingFiles += $mainKt
foreach ($f in $userFacingFiles) {
    $lines = (Read-Text $f.FullName) -split "`n"
    for ($i = 0; $i -lt $lines.Count; $i++) {
        $line = $lines[$i].Trim()
        if ($line -match '^(\*|//|/\*)') { continue }
        if ($line -match '^(\s*package\s|\s*import\s)') { continue }
        if ($line.Contains('团团') -or $line.Contains('记账应用')) {
            Add-Finding '16' (Rel $f.FullName) ($i + 1) ("用户可见文案仍含旧品牌: " + $line)
        }
    }
}

# R17 module-dependencies -----------------------------------------------------
foreach ($src in $mainKt) {
    $source = Read-Text $src.FullName
    if ($source -notmatch '(?m)^package\s+com\.tuanji\.bookkeeping\.(data|domain)\b') { continue }
    foreach ($ref in [regex]::Matches($source, '\bcom\.tuanji\.bookkeeping\.(ai|ui)\.')) {
        Add-Finding '17' (Rel $src.FullName) (Line-Of $source $ref.Index) '数据和领域层禁止反向引用 AI 或界面实现'
    }
}
$allowedProjectDeps = @{
    'core:model'         = @()
    'core:domain'        = @()
    'engine:bookkeeping' = @('core:model')
    'engine:memory'      = @()
    'app'                = @('core:model', 'core:domain', 'engine:bookkeeping', 'engine:memory')
}
$pureModules = @{
    'core:model'         = @('com.tuanji.bookkeeping.core.model')
    'core:domain'        = @('com.tuanji.bookkeeping.domain')
    'engine:bookkeeping' = @('com.tuanji.bookkeeping.core.model', 'com.tuanji.bookkeeping.engine.bookkeeping')
    'engine:memory'      = @('com.tuanji.bookkeeping.engine.memory')
}
$actualModuleDeps = @{}
$discoveredModules = @()
foreach ($bf in $buildFiles) {
    $modDir = Split-Path -Parent $bf.FullName
    if ($modDir -eq $script:RepoRoot) { continue }
    $modRel = $modDir.Substring($script:RepoRoot.Length + 1).Replace('\', '/')
    $modKey = $modRel.Replace('/', ':')
    $discoveredModules += $modKey
    $buildText = Read-Text $bf.FullName
    if (-not $allowedProjectDeps.ContainsKey($modKey)) {
        Add-Finding '17' (Rel $bf.FullName) 1 ("模块 :$modKey 未在 R17 依赖规则中登记")
        $actualModuleDeps[$modKey] = @()
        continue
    }
    $deps = @()
    foreach ($m in [regex]::Matches($buildText, 'project\(\s*["''](:[^"'']+)["'']\s*\)')) {
        $dep = $m.Groups[1].Value.TrimStart(':')
        $deps += $dep
        if ($allowedProjectDeps[$modKey] -notcontains $dep) {
            Add-Finding '17' (Rel $bf.FullName) (Line-Of $buildText $m.Index) ("模块 :$modKey 禁止依赖 :$dep")
        }
    }
    $actualModuleDeps[$modKey] = @($deps | Select-Object -Unique)
    if ($pureModules.ContainsKey($modKey)) {
        $allowedPkgs = @('java.', 'javax.', 'kotlin.', 'org.junit.') + $pureModules[$modKey]
        $buildLines = $buildText -split "`n"
        for ($i = 0; $i -lt $buildLines.Count; $i++) {
            $line = $buildLines[$i].Trim()
            if ($line -match '^(//|\*|/\*)') { continue }
            if ([regex]::IsMatch($line, '^(implementation|api|ksp|runtimeOnly|compileOnly|androidTestImplementation|debugImplementation|releaseImplementation)\s*\(') -and $line -notmatch 'project\(') {
                Add-Finding '17' (Rel $bf.FullName) ($i + 1) ("纯 Kotlin 模块 :$modKey 只能依赖项目模块与 JUnit 测试库: " + $line)
            }
            if ([regex]::IsMatch($line, '^(testImplementation|testRuntimeOnly|testCompileOnly)\s*\(') -and $line -notmatch 'junit') {
                Add-Finding '17' (Rel $bf.FullName) ($i + 1) ("纯 Kotlin 模块 :$modKey 只允许 JUnit 测试库: " + $line)
            }
            if ([regex]::IsMatch($line, 'com\.android|kotlin-android|kotlin-compose|sqlcipher|androidx\.')) {
                Add-Finding '17' (Rel $bf.FullName) ($i + 1) ("纯 Kotlin 模块 :$modKey 禁止引入 Android/Room/Compose 构建配置: " + $line)
            }
        }
        foreach ($src in @($mainKt | Where-Object { $_.FullName.StartsWith($modDir + [IO.Path]::DirectorySeparatorChar) })) {
            $srcLines = (Read-Text $src.FullName) -split "`n"
            for ($i = 0; $i -lt $srcLines.Count; $i++) {
                $line = $srcLines[$i].Trim()
                if ($line -notmatch '^import\s+') { continue }
                $pkg = ($line -replace '^import\s+', '').Trim()
                $ok = $false
                foreach ($prefix in $allowedPkgs) {
                    if ($pkg.StartsWith($prefix)) { $ok = $true; break }
                }
                if (-not $ok) {
                    Add-Finding '17' (Rel $src.FullName) ($i + 1) ("纯 Kotlin 模块 :$modKey 禁止导入: " + $pkg)
                }
            }
        }
    }
}
$visitState = @{}
function Test-DepCycle([string]$node) {
    if ($visitState[$node] -eq 'visiting') { return $true }
    if ($visitState[$node] -eq 'done') { return $false }
    $visitState[$node] = 'visiting'
    foreach ($dep in @($actualModuleDeps[$node])) { if (Test-DepCycle $dep) { return $true } }
    $visitState[$node] = 'done'
    return $false
}
foreach ($mod in @($actualModuleDeps.Keys)) {
    if (Test-DepCycle $mod) { Add-Finding '17' 'settings.gradle.kts' 1 ("模块依赖存在环: $mod"); break }
}
$settingsPath = Join-Path $script:RepoRoot 'settings.gradle.kts'
$settingsText = Read-Text $settingsPath
if ($null -ne $settingsText) {
    $included = @()
    foreach ($m in [regex]::Matches($settingsText, 'include\(\s*["''](:[^"'']+)["'']\s*\)')) {
        $included += $m.Groups[1].Value.TrimStart(':')
    }
    foreach ($inc in $included) {
        if ($discoveredModules -notcontains $inc) {
            Add-Finding '17' 'settings.gradle.kts' (Line-Of $settingsText $settingsText.IndexOf(":$inc")) ("include 的模块 :$inc 缺少 build.gradle.kts")
        }
    }
    foreach ($mod in $discoveredModules) {
        if ($included -notcontains $mod) {
            Add-Finding '17' 'settings.gradle.kts' 1 ("模块 :$mod 未在 settings.gradle.kts include")
        }
    }
}

# ==============================================================================
# R18: no-uncached-drawbehind-alloc-or-toast-in-uistate
# 1) UI drawBehind 块内禁止直接分配 Path() 或 Brush.radialGradient（须改用 drawWithCache）。
# 2) TuanJiUiState 禁止重新引入 toastMessage 字段（避免弹/消 Snackbar 触发全树重组）。
# ==============================================================================
foreach ($f in @($mainKt | Where-Object { $_.FullName -match '[/\\]ui[/\\]' })) {
    $text = Read-Text $f.FullName
    if ($null -eq $text) { continue }
    $noComments = [regex]::Replace($text, '/\*[\s\S]*?\*/', '')
    $noComments = [regex]::Replace($noComments, '(?m)//.*$', '')
    foreach ($m in [regex]::Matches($noComments, '\.drawBehind\s*\{')) {
        $block = Get-BraceBlock $noComments $m.Index
        if ($null -ne $block -and [regex]::IsMatch($block.Text, '\bPath\s*\(|Brush\.radialGradient\s*\(')) {
            Add-Finding '18' (Rel $f.FullName) (Line-Of $noComments $m.Index) 'drawBehind 内禁止直接分配 Path()/Brush.radialGradient，请改用 drawWithCache'
        }
    }
    $mState = [regex]::Match($noComments, 'data\s+class\s+TuanJiUiState\s*\(')
    if ($mState.Success) {
        $parenStart = $noComments.IndexOf('(', $mState.Index)
        $depth = 0
        $end = $parenStart
        for ($i = $parenStart; $i -lt $noComments.Length; $i++) {
            if ($noComments[$i] -eq '(') { $depth++ }
            elseif ($noComments[$i] -eq ')') { $depth--; if ($depth -eq 0) { $end = $i; break } }
        }
        $ctor = $noComments.Substring($parenStart, $end - $parenStart + 1)
        if ($ctor -match '\btoastMessage\b') {
            Add-Finding '18' (Rel $f.FullName) (Line-Of $noComments $mState.Index) 'TuanJiUiState 禁止包含 toastMessage（请保持独立 StateFlow，避免触发全树重组）'
        }
    }
}

# ==============================================================================
# R19: no-bare-runcatching-in-coroutine
# 在 suspend 函数或 launch/async/withContext/coroutineScope/supervisorScope/LaunchedEffect 块内，
# 禁止对挂起调用使用裸 runCatching（须改用 runCatchingCancellable，避免吞掉 CancellationException）。
# ==============================================================================
$r19SuspendFnPattern = [regex]'(?m)^[ \t]*(?:@\w+(?:\([^)]*\))?\s+)*(?:(?:public|private|internal|protected|override|open|final|inline|operator|infix|tailrec)\s+)*suspend\s+fun\s+'
$r19CoroutineBlockPattern = [regex]'(?<![A-Za-z0-9_])(?:launch|async|withContext|coroutineScope|supervisorScope|LaunchedEffect)\s*(?:\([^)]*\))?\s*\{'
$r19SuspendingCallPattern = [regex]'\.(?:first|firstOrNull|collect|collectLatest|await|awaitAll|withLock)\s*[\(\{]|\b(?:withContext|withTimeout|withTimeoutOrNull|delay|coroutineScope|supervisorScope|suspendCancellableCoroutine|yield)\s*[\(\{]'
foreach ($f in $mainKt) {
    if ($f.Name -eq 'SafeCall.kt') { continue }
    $text = Read-Text $f.FullName
    if ($null -eq $text -or $text -notmatch '\brunCatching\s*\{') { continue }
    $noComments = [regex]::Replace($text, '/\*[\s\S]*?\*/', { param($m) ($m.Value -replace '[^\n]', ' ') })
    $noComments = [regex]::Replace($noComments, '(?m)//.*$', '')
    $localSuspends = @([regex]::Matches($noComments, '\bsuspend\s+fun\s+(?:<[^>]+>\s+)?(?:[A-Za-z0-9_.]+\.)?([A-Za-z_]\w*)\s*\(') |
        ForEach-Object { $_.Groups[1].Value } | Select-Object -Unique)
    $localSuspendRegex = if ($localSuspends.Count -gt 0) {
        [regex]('\b(' + (($localSuspends | ForEach-Object { [regex]::Escape($_) }) -join '|') + ')\s*\(')
    } else { $null }

    $reportedOffsets = [System.Collections.Generic.HashSet[int]]::new()
    $candidateBlocks = @()
    foreach ($fn in $r19SuspendFnPattern.Matches($noComments)) {
        $sigEnd = $noComments.IndexOf('{', $fn.Index)
        $eqIdx = $noComments.IndexOf('=', $fn.Index)
        if ($sigEnd -ge 0 -and ($eqIdx -lt 0 -or $sigEnd -lt $eqIdx)) {
            $blk = Get-BraceBlock $noComments $fn.Index
            if ($null -ne $blk) { $candidateBlocks += $blk }
        }
    }
    foreach ($cb in $r19CoroutineBlockPattern.Matches($noComments)) {
        $blk = Get-BraceBlock $noComments $cb.Index
        if ($null -ne $blk) { $candidateBlocks += $blk }
    }

    foreach ($blk in $candidateBlocks) {
        foreach ($rc in [regex]::Matches($blk.Text, '\brunCatching\s*\{')) {
            $absIdx = $blk.Index + $rc.Index
            if ($reportedOffsets.Contains($absIdx)) { continue }
            $rcBlk = Get-BraceBlock $noComments $absIdx
            if ($null -eq $rcBlk) { continue }
            $callsSuspend = $r19SuspendingCallPattern.IsMatch($rcBlk.Text) -or
                ($null -ne $localSuspendRegex -and $localSuspendRegex.IsMatch($rcBlk.Text))
            if ($callsSuspend) {
                $reportedOffsets.Add($absIdx) | Out-Null
                Add-Finding '19' (Rel $f.FullName) (Line-Of $noComments $absIdx) '协程/挂起上下文内禁止对挂起调用使用裸 runCatching，请改用 runCatchingCancellable'
            }
        }
    }
}

Write-Host "=== 项目规则检查 (verify_project_rules) ==="
foreach ($e in $script:Errors) { Write-Host $e }
if ($script:Errors.Count -gt 0) {
    Write-Host ("FAIL: {0} error(s)" -f $script:Errors.Count)
    exit 1
}
Write-Host "PASS: 0 error(s)"
exit 0
