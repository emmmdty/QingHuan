package com.tuanji.bookkeeping

import com.tuanji.bookkeeping.engine.bookkeeping.CatalogAccount
import com.tuanji.bookkeeping.engine.bookkeeping.CatalogCategory
import java.io.File

/** 和设备测试共用 T9 分类、账户组及候选数量。卡尾和无关账户为合成数据。 */
internal object RecentCatalog {
    private fun directory(name: String) = File("src/androidTest/assets/recent-$name.txt")
        .readLines().map { it.split(" ") }

    val categories = buildList {
        for (names in directory("categories")) {
            val root = size + 1L
            add(CatalogCategory(root, names.first(), null, names[1]))
            for (name in names.drop(2)) add(CatalogCategory(size + 1L, names.first(), root, name))
        }
    }
    val accounts = buildList {
        for (group in directory("accounts")) for (name in group.drop(1)) {
            add(CatalogAccount(size + 1L, name, isLiability = group.first() == "CREDIT"))
        }
    }
}
