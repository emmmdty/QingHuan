package com.tuanji.bookkeeping.widget

import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.ui.theme.ThemeProfile

enum class ReceiptCornerStyle {
    ASYMMETRIC_CUT,
    SCROLL_SQUARE,
    CRYSTAL_ROUND
}

data class WidgetThemeStyle(
    val rootBgRes: Int,
    val avatarBgRes: Int,
    val primaryBtnBgRes: Int,
    val secondaryBtnBgRes: Int,
    val rootBgColor: Int,
    val primaryBtnBgColor: Int,
    val secondaryBtnBgColor: Int,
    val titleColor: Int,
    val subtitleColor: Int,
    val primaryBtnTextColor: Int,
    val secondaryBtnTextColor: Int
)

data class FloatingBallThemeStyle(
    val fillColor: Int,
    val strokeColor: Int
)

data class ReceiptThemeStyle(
    val gradientColors: IntArray,
    val surfaceSampleColor: Int,
    val borderColor: Int,
    val mountainColor: Int,
    val avatarBgColor: Int,
    val avatarBorderColor: Int,
    val cornerStyle: ReceiptCornerStyle,
    val titleColor: Int,
    val detailColor: Int,
    val hintColor: Int,
    val dividerColor: Int,
    val editBtnColor: Int,
    val undoBtnColor: Int,
    val expenseColor: Int,
    val incomeColor: Int,
    val excludedColor: Int
)

data class SystemTouchpointSpec(
    val widget: WidgetThemeStyle,
    val floatingBall: FloatingBallThemeStyle,
    val receipt: ReceiptThemeStyle
)

/**
 * 桌面小组件、悬浮球与自动记账悬浮小票的四套主题色板：
 * 保持与 TuanJiTheme 一致并保证所有前景/背景 WCAG ≥ 4.5:1，供 RemoteViews/原生 View 与 JVM 单测共用。
 */
object SystemTouchpointTheme {

    fun widgetFor(themeId: AppThemeId): WidgetThemeStyle = when (themeId) {
        AppThemeId.YUNXIU_JADE -> WidgetThemeStyle(
            rootBgRes = R.drawable.widget_bg_rounded,
            avatarBgRes = R.drawable.widget_avatar_bg,
            primaryBtnBgRes = R.drawable.widget_btn_primary,
            secondaryBtnBgRes = R.drawable.widget_btn_secondary,
            rootBgColor = 0xFFFAFDFC.toInt(),
            primaryBtnBgColor = 0xFF1F6959.toInt(),
            secondaryBtnBgColor = 0xFFD7EFE8.toInt(),
            titleColor = 0xFF162925.toInt(),
            subtitleColor = 0xFF435F58.toInt(),
            primaryBtnTextColor = 0xFFFFFFFF.toInt(),
            secondaryBtnTextColor = 0xFF10382E.toInt()
        )
        AppThemeId.XUANTIAN_STAR -> WidgetThemeStyle(
            rootBgRes = R.drawable.widget_bg_xuantian,
            avatarBgRes = R.drawable.widget_avatar_bg_xuantian,
            primaryBtnBgRes = R.drawable.widget_btn_primary_xuantian,
            secondaryBtnBgRes = R.drawable.widget_btn_secondary_xuantian,
            rootBgColor = 0xFF111E24.toInt(),
            primaryBtnBgColor = 0xFFDFC080.toInt(),
            secondaryBtnBgColor = 0xFF1B2E35.toInt(),
            titleColor = 0xFFECF3F1.toInt(),
            subtitleColor = 0xFF9CB4B2.toInt(),
            primaryBtnTextColor = 0xFF141008.toInt(),
            secondaryBtnTextColor = 0xFFF6E9CD.toInt()
        )
        AppThemeId.SUJIAN_SCROLL -> WidgetThemeStyle(
            rootBgRes = R.drawable.widget_bg_sujian,
            avatarBgRes = R.drawable.widget_avatar_bg_sujian,
            primaryBtnBgRes = R.drawable.widget_btn_primary_sujian,
            secondaryBtnBgRes = R.drawable.widget_btn_secondary_sujian,
            rootBgColor = 0xFFFBF8F0.toInt(),
            primaryBtnBgColor = 0xFF242A26.toInt(),
            secondaryBtnBgColor = 0xFFEDE6D6.toInt(),
            titleColor = 0xFF1D2320.toInt(),
            subtitleColor = 0xFF555C56.toInt(),
            primaryBtnTextColor = 0xFFFBF8F0.toInt(),
            secondaryBtnTextColor = 0xFF1B201D.toInt()
        )
        AppThemeId.QINGBI_GLASS -> WidgetThemeStyle(
            rootBgRes = R.drawable.widget_bg_qingbi,
            avatarBgRes = R.drawable.widget_avatar_bg_qingbi,
            primaryBtnBgRes = R.drawable.widget_btn_primary_qingbi,
            secondaryBtnBgRes = R.drawable.widget_btn_secondary_qingbi,
            rootBgColor = 0xFFF6FCFD.toInt(),
            primaryBtnBgColor = 0xFF0B7080.toInt(),
            secondaryBtnBgColor = 0xFFCCF0F5.toInt(),
            titleColor = 0xFF0D2429.toInt(),
            subtitleColor = 0xFF35535C.toInt(),
            primaryBtnTextColor = 0xFFFFFFFF.toInt(),
            secondaryBtnTextColor = 0xFF05333B.toInt()
        )
    }

    fun floatingBallFor(themeId: AppThemeId): FloatingBallThemeStyle = when (themeId) {
        AppThemeId.YUNXIU_JADE -> FloatingBallThemeStyle(
            fillColor = 0xFF1F6959.toInt(),
            strokeColor = 0xFFFFFFFF.toInt()
        )
        AppThemeId.XUANTIAN_STAR -> FloatingBallThemeStyle(
            fillColor = 0xFF17282F.toInt(),
            strokeColor = 0xFFDFC080.toInt()
        )
        AppThemeId.SUJIAN_SCROLL -> FloatingBallThemeStyle(
            fillColor = 0xFF242A26.toInt(),
            strokeColor = 0xFFFBF8F0.toInt()
        )
        AppThemeId.QINGBI_GLASS -> FloatingBallThemeStyle(
            fillColor = 0xFF0B7080.toInt(),
            strokeColor = 0xFFFFFFFF.toInt()
        )
    }

    fun receiptFor(themeId: AppThemeId): ReceiptThemeStyle = when (themeId) {
        AppThemeId.YUNXIU_JADE -> ReceiptThemeStyle(
            gradientColors = intArrayOf(0xFFFCFEFD.toInt(), 0xFFF2FAF6.toInt(), 0xFFE9F5F0.toInt()),
            surfaceSampleColor = 0xFFE9F5F0.toInt(),
            borderColor = 0xFF9CCFC0.toInt(),
            mountainColor = 0x1A4F8E7B,
            avatarBgColor = 0xFFE4F2ED.toInt(),
            avatarBorderColor = 0xFF8CC3B3.toInt(),
            cornerStyle = ReceiptCornerStyle.ASYMMETRIC_CUT,
            titleColor = 0xFF162925.toInt(),
            detailColor = 0xFF435F58.toInt(),
            hintColor = 0xFF435F58.toInt(),
            dividerColor = 0xFFD0E4DD.toInt(),
            editBtnColor = 0xFF1F6959.toInt(),
            undoBtnColor = 0xFFAE3830.toInt(),
            expenseColor = 0xFFAE3830.toInt(),
            incomeColor = 0xFF1A6B54.toInt(),
            excludedColor = 0xFF4E645F.toInt()
        )
        AppThemeId.XUANTIAN_STAR -> ReceiptThemeStyle(
            gradientColors = intArrayOf(0xFF17282F.toInt(), 0xFF111E24.toInt(), 0xFF0B1519.toInt()),
            surfaceSampleColor = 0xFF17282F.toInt(),
            borderColor = 0x80DFC080.toInt(),
            mountainColor = 0x1FDFC080,
            avatarBgColor = 0xFF1B2E35.toInt(),
            avatarBorderColor = 0xFFDFC080.toInt(),
            cornerStyle = ReceiptCornerStyle.ASYMMETRIC_CUT,
            titleColor = 0xFFECF3F1.toInt(),
            detailColor = 0xFF9CB4B2.toInt(),
            hintColor = 0xFF9CB4B2.toInt(),
            dividerColor = 0xFF2B4246.toInt(),
            editBtnColor = 0xFFDFC080.toInt(),
            undoBtnColor = 0xFFEA8478.toInt(),
            expenseColor = 0xFFEA8478.toInt(),
            incomeColor = 0xFF6DB8A6.toInt(),
            excludedColor = 0xFF9BB4B2.toInt()
        )
        AppThemeId.SUJIAN_SCROLL -> ReceiptThemeStyle(
            gradientColors = intArrayOf(0xFFFFFBF2.toInt(), 0xFFFBF8F0.toInt(), 0xFFF5EFE2.toInt()),
            surfaceSampleColor = 0xFFF5EFE2.toInt(),
            borderColor = 0xFFC9BFA8.toInt(),
            mountainColor = 0x12242A26,
            avatarBgColor = 0xFFEDE6D6.toInt(),
            avatarBorderColor = 0xFFC9BFA8.toInt(),
            cornerStyle = ReceiptCornerStyle.SCROLL_SQUARE,
            titleColor = 0xFF1D2320.toInt(),
            detailColor = 0xFF555C56.toInt(),
            hintColor = 0xFF555C56.toInt(),
            dividerColor = 0xFFDDD4C2.toInt(),
            editBtnColor = 0xFF242A26.toInt(),
            undoBtnColor = 0xFFA8362A.toInt(),
            expenseColor = 0xFFA8362A.toInt(),
            incomeColor = 0xFF316254.toInt(),
            excludedColor = 0xFF575E58.toInt()
        )
        AppThemeId.QINGBI_GLASS -> ReceiptThemeStyle(
            gradientColors = intArrayOf(0xFFFFFFFF.toInt(), 0xFFF4FCFD.toInt(), 0xFFE7F6F9.toInt()),
            surfaceSampleColor = 0xFFE7F6F9.toInt(),
            borderColor = 0xFF8FD0DF.toInt(),
            mountainColor = 0x140B7080,
            avatarBgColor = 0xFFCCF0F5.toInt(),
            avatarBorderColor = 0xFF8FD0DF.toInt(),
            cornerStyle = ReceiptCornerStyle.CRYSTAL_ROUND,
            titleColor = 0xFF0D2429.toInt(),
            detailColor = 0xFF35535C.toInt(),
            hintColor = 0xFF35535C.toInt(),
            dividerColor = 0xFFC4E5ED.toInt(),
            editBtnColor = 0xFF0B7080.toInt(),
            undoBtnColor = 0xFFB22A38.toInt(),
            expenseColor = 0xFFB22A38.toInt(),
            incomeColor = 0xFF07675E.toInt(),
            excludedColor = 0xFF476367.toInt()
        )
    }

    fun specFor(themeId: AppThemeId): SystemTouchpointSpec = SystemTouchpointSpec(
        widget = widgetFor(themeId),
        floatingBall = floatingBallFor(themeId),
        receipt = receiptFor(themeId)
    )

    fun widgetFor(profile: ThemeProfile): WidgetThemeStyle {
        profile.touchpointSpec?.widget?.let { return it }
        AppThemeId.entries.firstOrNull { it.name == profile.id }?.let { return widgetFor(it) }
        val s = profile.colorScheme
        return WidgetThemeStyle(
            rootBgRes = if (profile.isDark) R.drawable.widget_bg_xuantian else R.drawable.widget_bg_rounded,
            avatarBgRes = if (profile.isDark) R.drawable.widget_avatar_bg_xuantian else R.drawable.widget_avatar_bg,
            primaryBtnBgRes = if (profile.isDark) R.drawable.widget_btn_primary_xuantian else R.drawable.widget_btn_primary,
            secondaryBtnBgRes = if (profile.isDark) R.drawable.widget_btn_secondary_xuantian else R.drawable.widget_btn_secondary,
            rootBgColor = s.surface.toArgb(),
            primaryBtnBgColor = s.primary.toArgb(),
            secondaryBtnBgColor = s.primaryContainer.toArgb(),
            titleColor = s.onSurface.toArgb(),
            subtitleColor = s.onSurfaceVariant.toArgb(),
            primaryBtnTextColor = s.onPrimary.toArgb(),
            secondaryBtnTextColor = s.onPrimaryContainer.toArgb()
        )
    }

    fun floatingBallFor(profile: ThemeProfile): FloatingBallThemeStyle {
        profile.touchpointSpec?.floatingBall?.let { return it }
        AppThemeId.entries.firstOrNull { it.name == profile.id }?.let { return floatingBallFor(it) }
        val s = profile.colorScheme
        return if (profile.isDark) {
            FloatingBallThemeStyle(
                fillColor = s.surfaceContainerHigh.toArgb(),
                strokeColor = s.primary.toArgb()
            )
        } else {
            FloatingBallThemeStyle(
                fillColor = s.primary.toArgb(),
                strokeColor = s.onPrimary.toArgb()
            )
        }
    }

    fun receiptFor(profile: ThemeProfile): ReceiptThemeStyle {
        profile.touchpointSpec?.receipt?.let { return it }
        AppThemeId.entries.firstOrNull { it.name == profile.id }?.let { return receiptFor(it) }
        val s = profile.colorScheme
        val ext = profile.extendedColors
        val d = profile.designTokens
        val cornerStyle = when {
            d.cardCorner <= 10.dp -> ReceiptCornerStyle.SCROLL_SQUARE
            d.cardCorner >= 24.dp -> ReceiptCornerStyle.CRYSTAL_ROUND
            else -> ReceiptCornerStyle.ASYMMETRIC_CUT
        }
        val gradientColors = if (profile.isDark) {
            intArrayOf(s.surfaceContainerHigh.toArgb(), s.surface.toArgb(), s.background.toArgb())
        } else {
            intArrayOf(s.surfaceBright.toArgb(), s.surface.toArgb(), s.background.toArgb())
        }
        val surfaceSampleColor = if (profile.isDark) s.surface.toArgb() else s.background.toArgb()
        return ReceiptThemeStyle(
            gradientColors = gradientColors,
            surfaceSampleColor = surfaceSampleColor,
            borderColor = if (profile.isDark) s.primary.copy(alpha = 0.50f).toArgb() else ext.cardBorder.toArgb(),
            mountainColor = s.primary.copy(alpha = 0.10f).toArgb(),
            avatarBgColor = s.primaryContainer.toArgb(),
            avatarBorderColor = if (profile.isDark) s.primary.toArgb() else ext.cardBorder.toArgb(),
            cornerStyle = cornerStyle,
            titleColor = s.onSurface.toArgb(),
            detailColor = s.onSurfaceVariant.toArgb(),
            hintColor = s.onSurfaceVariant.toArgb(),
            dividerColor = ext.cardBorder.toArgb(),
            editBtnColor = s.primary.toArgb(),
            undoBtnColor = ext.expenseColor.toArgb(),
            expenseColor = ext.expenseColor.toArgb(),
            incomeColor = ext.incomeColor.toArgb(),
            excludedColor = ext.excludedColor.toArgb()
        )
    }

    fun specFor(profile: ThemeProfile): SystemTouchpointSpec =
        profile.touchpointSpec ?: SystemTouchpointSpec(
            widget = widgetFor(profile),
            floatingBall = floatingBallFor(profile),
            receipt = receiptFor(profile)
        )
}
