package com.tuanji.bookkeeping.ui

import com.tuanji.bookkeeping.engine.memory.AliasEntry
import com.tuanji.bookkeeping.engine.memory.GroupKey
import com.tuanji.bookkeeping.engine.memory.MemorySettings
import com.tuanji.bookkeeping.engine.memory.PreferenceRule
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.launch

internal class MemoryActions(private val runtime: LedgerRuntime) {
    fun updateMemorySettings(settings: MemorySettings) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.updateMemorySettings(settings) }
                .onFailure { runtime.showToast("保存习惯设置失败：${it.message ?: "未知错误"}") }
        }
    }

    fun saveMemoryAlias(entry: AliasEntry) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveMemoryAlias(entry) }
                .onSuccess { runtime.showToast("已保存个人词典") }
                .onFailure { runtime.showToast("保存失败：${it.message ?: "别名或目标商户为空"}") }
        }
    }

    fun setMemoryAliasEnabled(id: Long, enabled: Boolean) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.setMemoryAliasEnabled(id, enabled) }
                .onFailure { runtime.showToast("更新失败：${it.message ?: "未知错误"}") }
        }
    }

    fun deleteMemoryAlias(id: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteMemoryAlias(id) }
                .onSuccess { runtime.showToast("已删除该条词典") }
                .onFailure { runtime.showToast("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    fun saveMemoryRule(rule: PreferenceRule) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.saveMemoryRule(rule) }
                .onSuccess { runtime.showToast("已保存固定规则") }
                .onFailure { runtime.showToast("保存失败：${it.message ?: "规则目标无效"}") }
        }
    }

    fun setMemoryRuleEnabled(id: Long, enabled: Boolean) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.setMemoryRuleEnabled(id, enabled) }
                .onFailure { runtime.showToast("更新失败：${it.message ?: "未知错误"}") }
        }
    }

    fun deleteMemoryRule(id: Long) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteMemoryRule(id) }
                .onSuccess { runtime.showToast("已删除该条固定规则") }
                .onFailure { runtime.showToast("删除失败：${it.message ?: "未知错误"}") }
        }
    }

    fun deleteMemoryEvidenceGroup(groupKey: GroupKey) {
        runtime.scope.launch {
            val repo = runtime.awaitRepo() ?: return@launch
            runCatchingCancellable { repo.deleteMemoryEvidenceGroup(groupKey) }
                .onSuccess { runtime.showToast("已删除这组学习依据") }
                .onFailure { runtime.showToast("删除失败：${it.message ?: "未知错误"}") }
        }
    }
}
