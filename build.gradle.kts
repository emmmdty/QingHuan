import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

// Make JVM tests deterministic regardless of the host runner's locale/timezone for every module.
subprojects {
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        tasks.withType<KotlinJvmCompile>().configureEach {
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    tasks.withType<Test>().configureEach {
        systemProperty("user.timezone", "Asia/Shanghai")
        systemProperty("user.language", "zh")
        systemProperty("user.country", "CN")
    }
}

// 未启用 dependencyLocking / dependency verification：本仓库离线环境无法覆盖
// platform-specific artifacts（如 aapt2-linux.jar）与仅 lint/release 解析的依赖，
// 半成品锁/校验文件会破坏 CI。若后续要引入，需在联网环境生成全配置锁文件并验证双平台。
