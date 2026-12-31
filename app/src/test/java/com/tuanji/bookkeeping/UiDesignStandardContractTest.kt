package com.tuanji.bookkeeping

import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.data.preferences.ledgerNickname
import com.tuanji.bookkeeping.data.preferences.readableDiagnosticDetail
import com.tuanji.bookkeeping.ui.theme.dialogWidthLimit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * UI 基础逻辑与高危确认弹窗契约单测（JVM）。
 */
class UiDesignStandardContractTest {

    @Test
    fun dialogWidthLimit_obeysCompactAndWideBounds() {
        assertEquals(560.dp, dialogWidthLimit(0.dp))
        assertEquals(240.dp, dialogWidthLimit(240.dp))
        for (width in listOf(360, 540, 600, 680, 720, 840, 900, 1280)) {
            val cap = dialogWidthLimit(width.dp)
            assertTrue("width=$width cap=$cap", cap in 280.dp..560.dp)
            if (width >= 600) {
                assertTrue("width=$width cap=$cap should be <= 70%", cap <= width.dp * 0.7f)
            }
        }
    }

    @Test
    fun confirmDialog_defaultsToDestructiveAndLocksDismissPaths() {
        val root = UiSourceGuardTest.findRepoRoot()
        val raw = File(root, "app/src/main/java/com/tuanji/bookkeeping/ui/theme/TuanJiComponents.kt")
            .readText(Charsets.UTF_8)
        val compact = UiSourceGuardTest.stripKotlinCommentsStringsAndImports(raw)
            .replace(Regex("""\s+"""), "")
        val confirm = compact.substringAfter("funTuanJiConfirmDialog(")
        val properties = confirm.substringAfter(
            "properties=DialogProperties(",
            confirm.substringAfter("properties=androidx.compose.ui.window.DialogProperties(", "")
        ).substringBefore(")")
        val propParts = properties.split(',')

        assertTrue("isDestructive 默认应为 true", "isDestructive:Boolean=true" in confirm)
        assertTrue("dismissOnClickOutside 应随 isDestructive 锁定", "dismissOnClickOutside=!isDestructive" in propParts)
        assertTrue("dismissOnBackPress 应随 isDestructive 锁定", "dismissOnBackPress=!isDestructive" in propParts)
        assertTrue("破坏性操作应使用 error 容器色", "containerColor=MaterialTheme.colorScheme.error" in confirm)
        assertTrue("破坏性操作应使用 onError 内容色", "contentColor=MaterialTheme.colorScheme.onError" in confirm)
    }

    @Test
    fun diagnosticHistoryHidesWindowNamesAndPreservesOtherReasons() {
        assertEquals("未读取到支付文字", readableDiagnosticDetail("页面内容为空（窗口 TmplWebViewMMUI）"))
        assertEquals("微信支付结果页截屏失败", readableDiagnosticDetail("微信支付结果页截屏失败（WalletOrderInfoUI）"))
        assertEquals("自动识别 · 支出", readableDiagnosticDetail("自动识别 · 支出"))
    }

    @Test
    fun defaultLedgerName_migratesOnlyLegacyDefault() {
        for (value in listOf(null, "", " ", "我的记账小窝")) {
            assertEquals("清欢账本", ledgerNickname(value))
        }
        assertEquals("我的周末", ledgerNickname("我的周末"))
    }
}
