package com.tuanji.bookkeeping

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.tuanji.bookkeeping.core.model.DraftSource
import com.tuanji.bookkeeping.data.repository.AddReviewDraftResult
import com.tuanji.bookkeeping.data.repository.ReviewDraftStore
import com.tuanji.bookkeeping.domain.ReviewDraft
import com.tuanji.bookkeeping.domain.ReviewDraftStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** A14 数据层：通知待核对草稿加密落盘、重复去重、重启恢复与状态流转。 */
@RunWith(AndroidJUnit4::class)
class ReviewDraftStoreInstrumentedTest {

    @Test
    fun reviewDraftStore_encryptsPersistsDeduplicatesAndTracksStatus() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = ReviewDraftStore.getInstance(context)
        val dataFile = ReviewDraftStore.dataFileForTests(context)
        val oldFileBytes = if (dataFile.exists()) dataFile.readBytes() else null
        val token = System.currentTimeMillis().toString()
        val draft = ReviewDraft(
            id = "notif_test_$token",
            source = DraftSource.NOTIFICATION,
            title = "通知捕获",
            occurredAtMillis = 1_700_000_000_000L,
            amountCents = 1234L,
            direction = "EXPENSE",
            merchant = "测试商户$token",
            categoryName = "餐饮美食",
            dedupKey = "notif:$token",
            confidence = 0.66f,
            lowConfidenceFields = listOf("merchant"),
            status = ReviewDraftStatus.PENDING,
            createdAtMillis = System.currentTimeMillis(),
            updatedAtMillis = System.currentTimeMillis()
        )
        try {
            assertEquals(AddReviewDraftResult.ADDED, store.addFromCapture(draft))
            assertEquals(AddReviewDraftResult.DUPLICATE, store.addFromCapture(draft.copy(id = "notif_other_$token")))

            // 加密文件本身不得出现明文商户名
            val raw = dataFile.readBytes()
            assertFalse(String(raw, Charsets.ISO_8859_1).contains(token))
            assertFalse(String(raw, Charsets.UTF_8).contains("测试商户"))

            // 模拟进程重启：从磁盘重新加载仍能恢复草稿字段
            store.reloadFromDisk()
            val restored = store.snapshot().firstOrNull { it.id == draft.id }
            assertNotNull(restored)
            assertEquals(1234L, restored!!.amountCents)
            assertEquals("测试商户$token", restored.merchant)
            assertEquals(listOf("merchant"), restored.lowConfidenceFields)
            assertEquals(0.66f, restored.confidence, 0.0001f)
            assertEquals(1_700_000_000_000L, restored.occurredAtMillis)

            // 确认后保留状态与保存关联
            store.markConfirmed(draft.id, 99L, "sig", 2L, "stable-99")
            val confirmed = store.snapshot().first { it.id == draft.id }
            assertEquals(ReviewDraftStatus.CONFIRMED, confirmed.status)
            assertEquals(99L, confirmed.savedTransactionId)
            assertEquals("stable-99", confirmed.savedStableUid)

            // 忽略/重新打开状态流转
            store.markIgnored(draft.id, listOf("tx:99"))
            assertEquals(ReviewDraftStatus.IGNORED, store.snapshot().first { it.id == draft.id }.status)
            store.reopenPending(draft.id)
            val reopened = store.snapshot().first { it.id == draft.id }
            assertEquals(ReviewDraftStatus.PENDING, reopened.status)
            assertNull(reopened.savedTransactionId)
        } finally {
            if (oldFileBytes != null) {
                dataFile.parentFile?.mkdirs()
                dataFile.writeBytes(oldFileBytes)
            } else if (dataFile.exists()) {
                dataFile.delete()
            }
            store.reloadFromDisk()
        }
    }
}
