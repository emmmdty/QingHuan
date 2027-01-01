package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.domain.AiDraftPayloadCodec
import com.tuanji.bookkeeping.domain.AiTransactionDraft
import com.tuanji.bookkeeping.domain.CatalogAdapters
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.data.model.AccountGroupType
import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.ImportDateTimeParser
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EngineeringQualityTest {

    @Test
    fun draftPayloadCodec_roundTripsAndUpdatesOnlyMatchingDraft() {
        val draft = AiTransactionDraft(
            draftId = "d-1",
            amountYuan = 18.0,
            categoryName = "三餐正餐",
            occurredDate = "2026-12-19",
            occurredTime = "10:30"
        )
        val encoded = AiDraftPayloadCodec.encodeDrafts(listOf(draft))
        assertTrue(AiDraftPayloadCodec.containsDraft(encoded, "d-1"))
        assertTrue(!AiDraftPayloadCodec.containsDraft(encoded, "missing"))
        assertEquals("10:30", AiDraftPayloadCodec.findDraft(encoded, "d-1")?.occurredTime)
        assertNull(AiDraftPayloadCodec.decode("not-json"))
    }

    @Test
    fun catalogAdapters_mapEntitiesOnce() {
        val categories = CatalogAdapters.categories(
            listOf(
                CategoryEntity(
                    id = 7L,
                    rootType = RootType.EXPENSE,
                    parentId = null,
                    name = "餐饮美食",
                    iconKey = "food_rice",
                    colorHex = 0xFFFF8A65
                )
            )
        )
        assertEquals(7L, categories.single().id)
        assertEquals("EXPENSE", categories.single().rootType)

        val platforms = CatalogAdapters.platforms(
            listOf(PlatformEntity(id = 2L, name = "美团", iconKey = "plat_app", colorHex = 0xFF7E57C2))
        )
        assertEquals("美团", platforms.single().name)

        val accounts = CatalogAdapters.accounts(
            listOf(
                PaymentAccountEntity(
                    id = 3L,
                    name = "花呗",
                    groupType = AccountGroupType.CREDIT,
                    institution = "支付宝",
                    iconKey = "card_credit",
                    colorHex = 0xFF26A69A,
                    isLiability = true
                )
            )
        )
        assertTrue(accounts.single().isLiability)

        val catalog = CatalogAdapters.dialogueCatalog(
            categories = emptyList(),
            ledgers = listOf(
                LedgerEntity(id = 1L, name = "日常账本", iconKey = "ledger_daily", colorHex = 0xFFE24B6B, isDefault = true)
            ),
            people = listOf(
                PersonEntity(id = 10L, parentId = null, name = "家人", iconKey = "person_family", colorHex = 0xFF42A5F5),
                PersonEntity(id = 11L, parentId = 10L, name = "妈妈", iconKey = "person_family", colorHex = 0xFF42A5F5)
            ),
            platforms = emptyList(),
            accounts = emptyList()
        )
        assertEquals("日常账本", catalog.ledgers.single().name)
        assertEquals("家人", catalog.people.first { it.id == 11L }.parentName)
    }

    @Test
    fun importDateTimeParser_handlesCsvFormatsAndEditedDateTime() {
        val expected = LocalDateTime.of(2026, 12, 19, 8, 5, 0)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals(expected, ImportDateTimeParser.parse("2026-12-19 08:05:00"))
        assertEquals(expected, ImportDateTimeParser.parse("2026/12/19 8:5"))
        assertEquals(expected, ImportDateTimeParser.parse("2026-12-19", "8:05"))
        assertNull(ImportDateTimeParser.parse(""))
        assertNull(ImportDateTimeParser.parse("not-a-date", "8:05"))
    }

    @Test
    fun strictYuanConversionRejectsTooManyDecimalsAndOutOfRange() {
        val convert = com.tuanji.bookkeeping.domain.FormatUtils::yuanDoubleToCentsExact
        assertEquals(1899L, convert(18.99))
        assertEquals(1L, convert(0.01))
        assertNull(convert(18.999))
        assertNull(convert(0.0))
        assertNull(convert(-1.0))
        assertNull(convert(Double.NaN))
        assertNull(convert(Double.POSITIVE_INFINITY))
        assertNull(convert(1e20))
    }

    @Test
    fun cancellableCatch_rethrowsCancellation() {
        assertThrows(CancellationException::class.java) {
            runCatchingCancellable { throw CancellationException("cancelled") }
        }
        val failure = runCatchingCancellable { throw IllegalStateException("disk full") }
        assertTrue(failure.isFailure)
    }
}
