import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test

// 仅通过 scripts/run_external_model_eval.ps1 显式入口注册真实模型评测任务，
// 不修改 app/build.gradle.kts，也不会被普通 `test` 任务自动执行或联网。
gradle.projectsEvaluated {
    val app = rootProject.project(":app")
    val unitTest = app.tasks.named("testDebugUnitTest", Test::class.java).get()
    app.tasks.register("externalModelEval", JavaExec::class.java) {
        group = "verification"
        description = "Runs ExternalModelEvalMain against a real OpenAI-compatible provider using environment variables (no API key stored)."
        dependsOn("compileDebugUnitTestKotlin", "extractDebugUnitTestJavaRes")
        workingDir = rootProject.projectDir
        classpath = unitTest.classpath
        mainClass.set("com.tuanji.bookkeeping.ExternalModelEvalMainKt")
    }
}
