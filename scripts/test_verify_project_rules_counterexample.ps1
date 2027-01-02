# 反例夹具（T10）：验证规则脚本能识别非法模块依赖并失败，合法夹具能通过。
# 用法: pwsh -NoProfile -ExecutionPolicy Bypass -File .\scripts\test_verify_project_rules_counterexample.ps1
$ErrorActionPreference = "Stop"
$scriptPath = Join-Path $PSScriptRoot 'verify_project_rules.ps1'
$pwsh = (Get-Process -Id $PID).Path
$tempRoot = Join-Path ([IO.Path]::GetTempPath()) ("qinghuan-ledger-rules-" + [Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $tempRoot | Out-Null

function New-Fixture([string]$name, [string]$moduleBuild, [string]$sourceImport) {
    $root = Join-Path $tempRoot $name
    New-Item -ItemType Directory -Path (Join-Path $root 'app') -Force | Out-Null
    New-Item -ItemType Directory -Path (Join-Path $root 'core/model/src/main/kotlin/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $root 'settings.gradle.kts') -Encoding UTF8 -Value @"
rootProject.name = "Fixture"
include(":app")
include(":core:model")
"@
    New-Item -ItemType Directory -Path (Join-Path $root 'docs') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $root 'docs/roadmap.md') -Encoding UTF8 -Value @"
---
id: roadmap
status: current
owner: maintainer
last_reviewed: 2026-12-19
---

# Fixture Roadmap
"@
    Set-Content -LiteralPath (Join-Path $root 'app/build.gradle.kts') -Encoding UTF8 -Value @"
plugins { id("com.android.application") }
android {
    buildTypes {
        release {
            isMinifyEnabled = true
        }
    }
}
"@
    Set-Content -LiteralPath (Join-Path $root 'core/model/build.gradle.kts') -Encoding UTF8 -Value $moduleBuild
    Set-Content -LiteralPath (Join-Path $root 'core/model/src/main/kotlin/fixture/Sample.kt') -Encoding UTF8 -Value @"
package fixture
$sourceImport
class Sample
"@
    return $root
}

$legalBuild = @"
plugins { kotlin("jvm") }
dependencies { testImplementation("junit:junit:4.13.2") }
"@
$illegalDepBuild = @"
plugins { kotlin("jvm") }
dependencies { implementation("androidx.room:room-runtime:2.7.1") }
"@
$illegalProjectBuild = @"
plugins { kotlin("jvm") }
dependencies { implementation(project(":app")) }
"@
$illegalImport = "import android.content.Context"

$failures = @()
function Invoke-Check([string]$root, [string]$expectPattern, [string]$label) {
    $output = & $pwsh -NoProfile -ExecutionPolicy Bypass -File $scriptPath -RepoRoot $root 2>&1
    $code = $LASTEXITCODE
    $text = ($output | Out-String)
    if ($expectPattern -eq 'PASS') {
        if ($code -ne 0) { $script:failures += "$label 预期 PASS 实际 exit=$code`n$text" }
    } else {
        if ($code -eq 0) { $script:failures += "$label 预期 FAIL 实际 exit=0`n$text" }
        elseif ($text -notmatch [regex]::Escape($expectPattern)) { $script:failures += "$label 输出未包含 $expectPattern`n$text" }
    }
}

try {
    Invoke-Check (New-Fixture 'legal' $legalBuild 'import java.time.LocalDate') 'PASS' '合法纯 Kotlin 模块'
    Invoke-Check (New-Fixture 'bad-lib' $illegalDepBuild 'import java.time.LocalDate') '[R17]' '非项目 Android/Room 依赖'
    Invoke-Check (New-Fixture 'bad-project' $illegalProjectBuild 'import java.time.LocalDate') '[R17]' '非法项目依赖 :app'
    Invoke-Check (New-Fixture 'bad-import' $legalBuild $illegalImport) '[R17]' '纯模块导入 Android 包'
    Invoke-Check (New-Fixture 'bad-import-data' $legalBuild 'import com.tuanji.bookkeeping.data.local.TuanJiDatabase') '[R17]' '纯模块导入 data 包'

    foreach ($case in @(
        @('data.repository', 'import com.tuanji.bookkeeping.ai.AiBookkeepingAgent'),
        @('domain', 'class Draft(val vm: com.tuanji.bookkeeping.ui.TuanJiViewModel)')
    )) {
        $root = New-Fixture "reverse-$($case[0])" $legalBuild 'import java.time.LocalDate'
        $src = New-Item -ItemType Directory -Path (Join-Path $root 'app/src/main/java') -Force
        Set-Content -LiteralPath (Join-Path $src.FullName 'Reverse.kt') -Value @(
            "package com.tuanji.bookkeeping.$($case[0])", $case[1]
        )
        Invoke-Check $root '[R17]' "反向引用 $($case[0])"
    }

    # R02：@Database version 与导出 schema 漂移必须被拦截
    $driftRoot = New-Fixture 'schema-drift' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $driftRoot 'app/src/main/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $driftRoot 'app/src/main/java/fixture/AppDb.kt') -Encoding UTF8 -Value @"
package fixture
@androidx.room.Database(entities = [], version = 2)
abstract class AppDb : androidx.room.RoomDatabase()
"@
    Set-Content -LiteralPath (Join-Path $driftRoot 'app/build.gradle.kts') -Encoding UTF8 -Value @"
plugins { id("com.android.application") }
android {
    ksp { arg("room.schemaLocation", "`$projectDir/schemas") }
    buildTypes {
        release {
            isMinifyEnabled = true
        }
    }
}
"@
    New-Item -ItemType Directory -Path (Join-Path $driftRoot 'app/schemas') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $driftRoot 'app/schemas/1.json') -Encoding UTF8 -Value '{}'
    Invoke-Check $driftRoot '[R02]' 'Room version 与 schema JSON 漂移'

    # R11：导入函数体内全量加载必须被拦截（同时防止用错文本偏移而漏检）
    $r11Root = New-Fixture 'full-load-import' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r11Root 'app/src/main/java/fixture') -Force | Out-Null
    $padding = '// ' + ('x' * 2000)
    Set-Content -LiteralPath (Join-Path $r11Root 'app/src/main/java/fixture/ImportPath.kt') -Encoding UTF8 -Value @"
package fixture
$padding
class ImportPath(val dao: Dao) {
    @Deprecated("old")
    private suspend fun importPrivateBills() {
        val rows = dao.getAllActiveEntities()
    }
    suspend fun unrelated() {
        val other = dao.getAllActiveEntities()
    }
}
"@
    Invoke-Check $r11Root '[R11]' '导入函数全量加载'

    # R02：升版本但没有对应 Migration 声明也必须被拦截
    $migRoot = New-Fixture 'schema-missing-migration' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $migRoot 'app/src/main/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $migRoot 'app/src/main/java/fixture/AppDb.kt') -Encoding UTF8 -Value @"
package fixture
@androidx.room.Database(entities = [], version = 2)
abstract class AppDb : androidx.room.RoomDatabase()
"@
    Set-Content -LiteralPath (Join-Path $migRoot 'app/build.gradle.kts') -Encoding UTF8 -Value @"
plugins { id("com.android.application") }
android {
    ksp { arg("room.schemaLocation", "`$projectDir/schemas") }
    buildTypes {
        release {
            isMinifyEnabled = true
        }
    }
}
"@
    New-Item -ItemType Directory -Path (Join-Path $migRoot 'app/schemas') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $migRoot 'app/schemas/1.json') -Encoding UTF8 -Value '{}'
    Set-Content -LiteralPath (Join-Path $migRoot 'app/schemas/2.json') -Encoding UTF8 -Value '{}'
    Invoke-Check $migRoot '[R02]' 'Room 升版缺少 Migration'

    # R12：主源码全量消息观察必须被拦截
    $r12Root = New-Fixture 'full-messages' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r12Root 'app/src/main/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r12Root 'app/src/main/java/fixture/ChatUi.kt') -Encoding UTF8 -Value @"
package fixture
class ChatUi(val dao: ChatDao) {
    fun messages() = dao.observeAllMessages()
}
"@
    Invoke-Check $r12Root '[R12]' '全量消息观察'

    # R16：用户可见资源出现旧品牌必须被拦截
    $r16Root = New-Fixture 'legacy-brand' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r16Root 'app/src/main/res/values') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r16Root 'app/src/main/res/values/strings.xml') -Encoding UTF8 -Value @"
<resources>
    <string name="app_name">团团记账</string>
</resources>
"@
    Invoke-Check $r16Root '[R16]' '旧品牌用户可见文案'

    # R01：块注释里的 @Test 也必须被拦截
    $r01Root = New-Fixture 'commented-test' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r01Root 'app/src/test/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r01Root 'app/src/test/java/fixture/CommentedTest.kt') -Encoding UTF8 -Value @"
package fixture
class CommentedTest {
    /*
     * @Test
     */
    fun disabled() = Unit
}
"@
    Invoke-Check $r01Root '[R01]' '块注释中的 @Test'

    # R18：drawBehind 内直接分配 Path()/Brush.radialGradient 与 TuanJiUiState 引入 toastMessage 必须被拦截
    $r18DrawRoot = New-Fixture 'r18-drawbehind' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r18DrawRoot 'app/src/main/java/fixture/ui') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r18DrawRoot 'app/src/main/java/fixture/ui/BadBackdrop.kt') -Encoding UTF8 -Value @"
package fixture.ui
fun badModifier() = this.drawBehind {
    val p = Path()
    drawPath(p)
}
"@
    Invoke-Check $r18DrawRoot '[R18]' 'drawBehind 内直接分配 Path()'

    $r18ToastRoot = New-Fixture 'r18-toast-state' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r18ToastRoot 'app/src/main/java/fixture/ui') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r18ToastRoot 'app/src/main/java/fixture/ui/BadUiState.kt') -Encoding UTF8 -Value @"
package fixture.ui
data class TuanJiUiState(
    val isLoading: Boolean = false,
    val toastMessage: String? = null
)
"@
    Invoke-Check $r18ToastRoot '[R18]' 'TuanJiUiState 重新引入 toastMessage'

    # R19：协程/挂起上下文内对挂起调用使用裸 runCatching 必须被拦截；合法用法应放行
    $r19LaunchRoot = New-Fixture 'r19-launch-runcatching' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r19LaunchRoot 'app/src/main/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r19LaunchRoot 'app/src/main/java/fixture/BadWidget.kt') -Encoding UTF8 -Value @"
package fixture
class BadWidget {
    private suspend fun loadLabels(): String = "ok"
    fun refresh(scope: Any) {
        widgetScope.launch {
            val labels = runCatching { loadLabels() }.getOrDefault("")
            val theme = runCatching { prefs.selectedTheme.first() }.getOrDefault("default")
        }
    }
}
"@
    Invoke-Check $r19LaunchRoot '[R19]' 'launch 协程块内裸 runCatching 包装挂起调用'

    $r19SuspendRoot = New-Fixture 'r19-suspend-runcatching' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r19SuspendRoot 'app/src/main/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r19SuspendRoot 'app/src/main/java/fixture/BadSuspend.kt') -Encoding UTF8 -Value @"
package fixture
class BadSuspend {
    suspend fun fetchData(): String {
        return runCatching { withContext(Dispatchers.IO) { "data" } }.getOrDefault("")
    }
}
"@
    Invoke-Check $r19SuspendRoot '[R19]' 'suspend 函数内裸 runCatching 包装 withContext'

    $r19LegalRoot = New-Fixture 'r19-legal-cancellable' $legalBuild 'import java.time.LocalDate'
    New-Item -ItemType Directory -Path (Join-Path $r19LegalRoot 'app/src/main/java/fixture') -Force | Out-Null
    Set-Content -LiteralPath (Join-Path $r19LegalRoot 'app/src/main/java/fixture/GoodCoroutine.kt') -Encoding UTF8 -Value @"
package fixture
class GoodCoroutine {
    private suspend fun loadLabels(): String = "ok"
    fun refresh() {
        widgetScope.launch {
            val labels = runCatchingCancellable { loadLabels() }.getOrDefault("")
            val parsed = runCatching { "42".toInt() }.getOrDefault(0)
        }
    }
    fun syncHelper(items: List<String>): String = runCatching { items.first() }.getOrDefault("")
}
"@
    Invoke-Check $r19LegalRoot 'PASS' '合法 runCatchingCancellable 与非挂起 runCatching'
} finally {
    Remove-Item -LiteralPath $tempRoot -Recurse -Force -ErrorAction SilentlyContinue
}

if ($failures.Count -gt 0) {
    $failures | ForEach-Object { Write-Host "FAIL: $_" }
    exit 1
}
Write-Host "PASS: module dependency counterexamples all rejected as expected"
exit 0
