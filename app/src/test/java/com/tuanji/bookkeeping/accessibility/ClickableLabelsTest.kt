package com.tuanji.bookkeeping.accessibility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClickableLabelsTest {
    @Test fun standaloneTextMayBelongToClickableAncestor() {
        val labels = ClickableLabels()
        val button = labels.group(null, clickable = true, enabled = true)
        labels.record(button, "申请退款")
        labels.record(labels.group(button, clickable = false, enabled = true), "申请退款")
        assertEquals(setOf("申请退款"), labels.standalone())
    }

    @Test fun duplicateStateOrCardOverridesButtonInEitherOrder() {
        for (first in listOf(true, false)) {
            val labels = ClickableLabels()
            fun buttons() {
                for (text in listOf("退款", "申请退款")) labels.record(labels.group(null, true, true), text)
            }
            if (first) buttons()
            val card = labels.group(null, true, true)
            labels.record(card, "退款")
            labels.record(labels.group(card, false, true), "原路返回")
            labels.record(null, "申请退款")
            if (!first) buttons()
            assertTrue(labels.standalone().isEmpty())
        }
    }

    @Test fun disabledOrNestedControlsInvalidateParent() {
        val labels = ClickableLabels()
        val card = labels.group(null, true, true)
        labels.record(card, "退款")
        labels.record(labels.group(card, true, true), "查看")
        labels.record(labels.group(null, true, false), "申请退款")
        assertEquals(setOf("查看"), labels.standalone())
    }
}
