import java.io.File

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.tuanji.bookkeeping"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "com.tuanji.bookkeeping"
        minSdk = 26
        targetSdk = 37
        versionCode = 8
        versionName = "2.5.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")

    // Room schema baseline is committed under app/schemas/.
    ksp {
        arg("room.schemaLocation", "$projectDir/schemas")
    }

    // Freeze the pre-existing warnings in lint-baseline.xml. New warnings become build failures.
    lint {
        abortOnError = true
        warningsAsErrors = true
        checkDependencies = true
        baseline = file("lint-baseline.xml")
        // 依赖版本升级提示与 ChromeOS ABI 提示非本机安卓手机应用门禁；基础代码质量告警全部保留。
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "ChromeOsAbiSupport")
    }

    buildTypes {
        debug {
            ndk {
                // Debug 保留真机 arm64-v8a 与模拟器 x86_64，去掉老旧 32 位架构控制包体
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
        }
        release {
            ndk {
                // 正式版只保留现代安卓真机 arm64-v8a，避免塞入模拟器 x86/x86_64 导致包体膨胀
                abiFilters += listOf("arm64-v8a")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // CI signing: no keystore or secret is committed. By default `assembleRelease` builds
            // an unsigned-but-minified APK, which succeeds everywhere. CI sets
            // CI_RELEASE_DEBUG_SIGNING=true (see .github/workflows/verify.yml) to sign with the
            // SDK-generated debug keystore so the uploaded APK stays installable for smoke tests.
            // A real release keystore can be supplied via RELEASE_KEYSTORE_PATH /
            // RELEASE_KEYSTORE_PASSWORD / RELEASE_KEY_ALIAS / RELEASE_KEY_PASSWORD env vars.
            val ciDebugSigning =
                System.getenv("CI_RELEASE_DEBUG_SIGNING")?.equals("true", ignoreCase = true) == true
            val releaseStorePath = System.getenv("RELEASE_KEYSTORE_PATH")
            when {
                ciDebugSigning -> signingConfig = signingConfigs.getByName("debug")
                !releaseStorePath.isNullOrBlank() -> signingConfig = signingConfigs.create("release") {
                    storeFile = file(releaseStorePath)
                    storePassword = System.getenv("RELEASE_KEYSTORE_PASSWORD")
                    keyAlias = System.getenv("RELEASE_KEY_ALIAS")
                    keyPassword = System.getenv("RELEASE_KEY_PASSWORD")
                }
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // AGP 9 内置 Kotlin：不再单独应用 kotlin-android 插件，改用统一 compilerOptions DSL。
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        jniLibs {
            // 压缩原生推理与加密 .so，把正式包从 ~131MB 压回 ~18-22MB
            useLegacyPackaging = true
        }
    }
}

// Make JVM tests deterministic regardless of the host runner's locale/timezone.
tasks.withType<Test>().configureEach {
    systemProperty("user.timezone", "Asia/Shanghai")
    systemProperty("user.language", "zh")
    systemProperty("user.country", "CN")
}

// Resolve PowerShell without assuming Windows-only PATH layout. If neither pwsh nor powershell is
// available, the task is skipped with a clear warning instead of breaking non-Windows builds.
fun findPowerShell(): String? {
    val names = if (System.getProperty("os.name").lowercase().contains("windows")) {
        listOf("pwsh.exe", "powershell.exe")
    } else {
        listOf("pwsh")
    }
    val path = System.getenv("PATH") ?: return null
    return path.split(File.pathSeparator)
        .flatMap { dir -> names.map { name -> File(dir, name) } }
        .firstOrNull { it.isFile }?.absolutePath
}

val verifyProjectRules = tasks.register<Exec>("verifyProjectRules") {
    group = "verification"
    description = "Enforces project acceptance rules via scripts/verify_project_rules.ps1."
    workingDir = rootProject.projectDir
    val pwsh = findPowerShell()
    val rulesRequired = System.getenv("REQUIRE_PROJECT_RULES")?.equals("true", ignoreCase = true) == true
    if (pwsh != null) {
        commandLine(
            pwsh,
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            "scripts/verify_project_rules.ps1"
        )
    } else {
        // Never silently skip when the caller expects enforcement (CI sets REQUIRE_PROJECT_RULES=true).
        commandLine("echo", "verifyProjectRules skipped: PowerShell not found on PATH")
        if (rulesRequired) {
            doFirst {
                throw org.gradle.api.GradleException(
                    "verifyProjectRules: PowerShell (pwsh/powershell) not found on PATH but " +
                        "REQUIRE_PROJECT_RULES=true. Project rules were NOT enforced; failing loudly."
                )
            }
        } else {
            logger.warn("verifyProjectRules: PowerShell not found on PATH; project rule checks are SKIPPED.")
            onlyIf { false }
        }
    }
}

val verifyProjectRulesCounterexamples = tasks.register<Exec>("verifyProjectRulesCounterexamples") {
    group = "verification"
    description = "Verifies project rule scripts reject counterexample fixtures."
    workingDir = rootProject.projectDir
    val pwsh = findPowerShell()
    val rulesRequired = System.getenv("REQUIRE_PROJECT_RULES")?.equals("true", ignoreCase = true) == true
    if (pwsh != null) {
        commandLine(
            pwsh,
            "-NoProfile",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
            "scripts/test_verify_project_rules_counterexample.ps1"
        )
    } else {
        commandLine("echo", "verifyProjectRulesCounterexamples skipped: PowerShell not found on PATH")
        if (rulesRequired) {
            doFirst {
                throw org.gradle.api.GradleException(
                    "verifyProjectRulesCounterexamples: PowerShell not found on PATH but " +
                        "REQUIRE_PROJECT_RULES=true. Counterexamples were NOT verified; failing loudly."
                )
            }
        } else {
            logger.warn("verifyProjectRulesCounterexamples: PowerShell not found on PATH; skipped.")
            onlyIf { false }
        }
    }
}

// AGP creates these tasks lazily, so attach via matching/configureEach instead of named().
tasks.matching { it.name == "check" || it.name == "testDebugUnitTest" }.configureEach {
    dependsOn(verifyProjectRules)
}
tasks.matching { it.name == "check" }.configureEach {
    dependsOn(verifyProjectRulesCounterexamples)
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(project(":engine:bookkeeping"))
    implementation(project(":engine:memory"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    // activity 1.10 的 ActivityResultRegistry 使用 31 位随机 requestCode，旧版 fragment 1.2.5 的 FragmentActivity 会拒绝 >16 位的 requestCode，
    // 显式升级 fragment 以修复文件选择/相册/备份等 ActivityResult 启动崩溃。
    implementation(libs.androidx.fragment)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.biometric)
    implementation(libs.sherpa.onnx)

    testImplementation(libs.junit)
    debugImplementation(libs.androidx.ui.tooling)
    // Instrumented data-layer tests (run on the emulator, compiled in CI).
    androidTestImplementation(libs.androidx.room.testing)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.core)
    // Compose UI smoke test: BOM pins ui-test-junit4/manifest to the same version as ui.
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    // Espresso 3.6.x 在 Android 17 上调用已移除的 InputManager.getInstance()；显式升到 3.7.0。
    androidTestImplementation(libs.espressoCore)
    debugImplementation(libs.androidx.ui.test.manifest)
}
