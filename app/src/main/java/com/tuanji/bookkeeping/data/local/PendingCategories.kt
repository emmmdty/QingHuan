package com.tuanji.bookkeeping.data.local

import com.tuanji.bookkeeping.core.model.PendingCategoryIds
import com.tuanji.bookkeeping.data.local.entity.CategoryEntity
import com.tuanji.bookkeeping.data.model.RootType

/**
 * 系统“待分类”分类的落库映射（A11）：
 * - 按 EXPENSE / INCOME / EXCLUDED 隔离，使用固定负数 ID，不挪用首个分类或预算保留值 0；
 * - 只在全量目录（allCategories）与统计里出现，不出现在分类选择器/预算/管理入口；
 * - 不参与本地偏好学习，避免把“待分类”学成常用分类；
 * - 启动播种与备份恢复后兜底补齐，确保三个方向固定 ID 始终存在。
 */
object PendingCategories {
    const val NAME = "待分类"

    fun idFor(rootType: RootType): Long = when (rootType) {
        RootType.EXPENSE -> PendingCategoryIds.EXPENSE
        RootType.INCOME -> PendingCategoryIds.INCOME
        RootType.EXCLUDED -> PendingCategoryIds.EXCLUDED
    }

    fun isPendingCategoryId(categoryId: Long?): Boolean = PendingCategoryIds.isPending(categoryId)

    fun entities(): List<CategoryEntity> = listOf(
        CategoryEntity(
            id = PendingCategoryIds.EXPENSE,
            rootType = RootType.EXPENSE,
            parentId = null,
            name = NAME,
            iconKey = "pending_help",
            colorHex = 0xFF90A4AE,
            sortOrder = 999
        ),
        CategoryEntity(
            id = PendingCategoryIds.INCOME,
            rootType = RootType.INCOME,
            parentId = null,
            name = NAME,
            iconKey = "pending_help",
            colorHex = 0xFF90A4AE,
            sortOrder = 999
        ),
        CategoryEntity(
            id = PendingCategoryIds.EXCLUDED,
            rootType = RootType.EXCLUDED,
            parentId = null,
            name = NAME,
            iconKey = "pending_help",
            colorHex = 0xFF90A4AE,
            sortOrder = 999
        )
    )

    /** 删除备份覆盖后或旧库补种：缺失的系统待分类分类按固定 ID 补齐。 */
    suspend fun ensure(db: TuanJiDatabase) {
        val existing = db.categoryDao().getAllCategories().map { it.id }.toSet()
        val missing = entities().filter { it.id !in existing }
        if (missing.isNotEmpty()) {
            db.categoryDao().insertAll(missing)
        }
    }
}
