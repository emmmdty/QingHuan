package com.tuanji.bookkeeping.accessibility

import com.tuanji.bookkeeping.data.model.RootType
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.domain.SavedAccessibilityPayment

internal enum class ReceiptDisplayMode {
    /** 系统锁屏中：不展示小票浮层。 */
    HIDDEN,
    /** 手机已解锁：完整展示金额/分类/商户与改分类/撤销按钮，防截屏标志遵循用户独立开关。 */
    FULL
}

internal data class ReceiptOverlayPresentation(
    val mode: ReceiptDisplayMode,
    val title: String,
    val detail: String,
    val amountText: String,
    val hintText: String,
    val editButtonText: String,
    val showUndoButton: Boolean,
    val secureWindow: Boolean
)

/**
 * 悬浮小票锁屏隐私策略（纯函数，与 Android View 解耦，供 JVM 单测直接覆盖）：
 * - 系统锁屏时完全隐藏，避免在锁屏界面弹出任何交易浮层；
 * - 手机已解锁时直接完整展示（含金额、分类、商户以及改分类/撤销按钮），防截屏标志遵循独立开关。
 */
internal object ReceiptOverlayPrivacyPolicy {

    fun resolve(
        payment: SavedAccessibilityPayment,
        blockScreenshots: Boolean,
        keyguardLocked: Boolean,
        appLockEnabled: Boolean = false
    ): ReceiptOverlayPresentation {
        if (keyguardLocked) {
            return ReceiptOverlayPresentation(
                mode = ReceiptDisplayMode.HIDDEN,
                title = "",
                detail = "",
                amountText = "",
                hintText = "",
                editButtonText = "",
                showUndoButton = false,
                secureWindow = true
            )
        }
        val title = if (payment.aiUsed) "清欢智记已自动记账" else "已自动记入账本"
        val merchantText = payment.merchant.ifBlank { payment.sourceAppLabel.ifBlank { "未识别商户" } }
        val timeText = FormatUtils.formatTimeWithSeconds(payment.occurredAtMillis)
        val detail = buildString {
            if (payment.rootType == RootType.EXCLUDED) append("不计收支 · ")
            append(payment.categoryName)
            append(" · ")
            append(merchantText)
            append(" · ")
            append(timeText)
        }
        val amountText = when (payment.rootType) {
            RootType.EXPENSE -> "-" + FormatUtils.formatYuan(payment.amountCents)
            RootType.INCOME -> FormatUtils.formatYuan(payment.amountCents, showPlus = true)
            RootType.EXCLUDED -> FormatUtils.formatYuan(payment.amountCents)
        }
        return ReceiptOverlayPresentation(
            mode = ReceiptDisplayMode.FULL,
            title = title,
            detail = detail,
            amountText = amountText,
            hintText = "点击可改分类",
            editButtonText = "改分类",
            showUndoButton = true,
            secureWindow = blockScreenshots
        )
    }
}
