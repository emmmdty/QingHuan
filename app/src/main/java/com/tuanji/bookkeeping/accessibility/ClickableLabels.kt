package com.tuanji.bookkeeping.accessibility

/** 同一点击区域可以有重复的文字和描述，但不能把整张多字段卡片当作单个按钮。 */
internal class ClickableLabels {
    class Group {
        val texts = mutableSetOf<String>()
        var incomplete = false
    }

    private val groups = mutableListOf<Group>()
    private val passive = mutableSetOf<String>()

    fun group(parent: Group?, clickable: Boolean, enabled: Boolean): Group? {
        if (enabled && !clickable) return parent
        parent?.incomplete = true
        return if (enabled) Group().also(groups::add) else null
    }

    fun record(group: Group?, text: String) {
        (group?.texts ?: passive).add(text)
    }

    fun standalone(): Set<String> {
        val actions = mutableSetOf<String>()
        val excluded = passive.toMutableSet()
        for (group in groups) {
            if (!group.incomplete && group.texts.size == 1) actions.add(group.texts.single())
            else excluded.addAll(group.texts)
        }
        return actions - excluded
    }
}
