package com.tuanji.bookkeeping.domain

import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.local.entity.LedgerEntity
import com.tuanji.bookkeeping.data.local.entity.PaymentAccountEntity
import com.tuanji.bookkeeping.data.local.entity.PersonEntity
import com.tuanji.bookkeeping.data.local.entity.PlatformEntity
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogAccount
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogCategory
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogLedger
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogPerson
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogPlatform
import com.tuanji.bookkeeping.engine.bookkeeping.DialogueCatalog

/** 实体目录到纯引擎目录的唯一映射入口，避免各 AI/解析/对话入口各写一份。 */
object CatalogAdapters {
    fun categories(items: List<CategoryEntity>): List<CatalogCategory> = items.map {
        CatalogCategory(
            id = it.id,
            rootType = it.rootType.name,
            parentId = it.parentId,
            name = it.name,
            archived = it.isArchived
        )
    }

    fun platforms(items: List<PlatformEntity>): List<CatalogPlatform> = items.map {
        CatalogPlatform(id = it.id, name = it.name, archived = it.isArchived)
    }

    fun accounts(items: List<PaymentAccountEntity>): List<CatalogAccount> = items.map {
        CatalogAccount(
            id = it.id,
            name = it.name,
            institution = it.institution,
            isLiability = it.isLiability,
            lastFour = it.lastFour,
            archived = it.isArchived,
            groupType = it.groupType.name
        )
    }

    fun dialogueCatalog(
        categories: List<CategoryEntity>,
        ledgers: List<LedgerEntity>,
        people: List<PersonEntity>,
        platforms: List<PlatformEntity>,
        accounts: List<PaymentAccountEntity>
    ): DialogueCatalog {
        val peopleById = people.associateBy { it.id }
        return DialogueCatalog(
            categories = categories(categories),
            ledgers = ledgers.map {
                CatalogLedger(id = it.id, name = it.name, isDefault = it.isDefault, archived = it.isArchived)
            },
            people = people.map {
                CatalogPerson(
                    id = it.id,
                    name = it.name,
                    parentId = it.parentId,
                    parentName = it.parentId?.let { parentId -> peopleById[parentId]?.name },
                    archived = it.isArchived
                )
            },
            platforms = platforms(platforms),
            accounts = accounts(accounts)
        )
    }
}
