package com.tuanji.bookkeeping.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuanji.bookkeeping.data.model.AppThemeId

enum class BackdropStyle {
    YUNXIU_MIST,
    XUANTIAN_COSMOS,
    XUAN_PAPER,
    LIQUID_TURQUOISE
}

enum class IconBadgeStyle {
    JADE_MIST,
    STAR_ORBIT,
    INK_SEAL,
    LIQUID_DROP
}

enum class BillListStyle {
    JADE_GLASS_CARDS,
    STAR_ORBIT_CARDS,
    BOOK_LEDGER,
    FROSTED_FLOATING
}

enum class NavBarStyle {
    JADE_ORB_AXIS,
    FULL_MOON_AXIS,
    SCHOLAR_SEAL_AXIS,
    LIQUID_CAPSULE_AXIS
}

enum class ChartStyle {
    CELADON_DONUT,
    STAR_MANDALA,
    SOLAR_RIBBON,
    CRYSTAL_ARC
}

data class TuanJiExtendedColors(
    val expenseColor: Color,
    val incomeColor: Color,
    val excludedColor: Color,
    val warningColor: Color,
    val cardBorder: Color,
    val softHighlight: Color,
    val badgeBg: Color,
    val sealRed: Color,
    val goldAccent: Color,
    val chartPalette: List<Color>
)

data class TuanJiDesignTokens(
    val themeId: AppThemeId,
    val cardCorner: Dp,
    val heroCorner: Dp,
    val buttonCorner: Dp,
    val chipCorner: Dp,
    val dialogCorner: Dp,
    val cardBorderWidth: Dp,
    val cardElevation: Dp,
    val backdropStyle: BackdropStyle,
    val iconBadgeStyle: IconBadgeStyle,
    val billListStyle: BillListStyle,
    val navBarStyle: NavBarStyle,
    val chartStyle: ChartStyle,
    val accentGlowStart: Color,
    val accentGlowEnd: Color,
    val amountHeroStyle: TextStyle,
    val amountRowStyle: TextStyle,
    val isDark: Boolean = themeId.isDark,
    val titleLetterSpacing: TextUnit = 0.15.sp,
    val accentEmphasisColor: Color = Color(0xFF1F6959),
    val chatTopActionBg: Color = Color(0xFFFAFDFC),
    val chatTopActionBorder: Color = Color(0xFFCBE0D9),
    val chatNewActionBorder: Color = chatTopActionBorder,
    val chatTopActionInk: Color = Color(0xFF162925),
    val chatPillBg: Color = Color(0xFFD7EFE8),
    val chatPillBorder: Color = Color(0xFFCBE0D9),
    val chatPillInk: Color = accentEmphasisColor,
    val chatProviderPillBg: Color = chatPillBg,
    val chatProviderPillBorder: Color = chatPillBorder,
    val chatStarterPillBorder: Color = chatTopActionBorder,
    val chatInputBorder: Color = Color(0xFF5A7B73),
    val chatUserBubbleBg: Color = Color(0xFF1F6959),
    val chatUserBubbleInk: Color = Color(0xFFFFFFFF),
    val chatUserBubbleBorder: Color? = null,
    val chatUserBubbleGradientEnd: Color? = null,
    val chatBubbleTailCorner: Dp = 6.dp,
    val chatDraftCardBorder: Color = Color(0xFFCBE0D9),
    val chatDraftTitleColor: Color = Color(0xFF162925),
    val useSealStampSavedBadge: Boolean = false,
    val chatAttachmentBorder: Color = Color(0xFFCBE0D9),
    val dialogBorderColor: Color? = null,
    val snackbarBorderColor: Color? = null,
    val progressCorner: Dp = chipCorner,
    val progressSquareCap: Boolean = false,
    val heroGradientStart: Color = Color(0xFF134F45),
    val heroGradientMid: Color? = null,
    val heroGradientEnd: Color = Color(0xFF206857),
    val heroSoftEndColor: Color? = null,
    val heroShadowColor: Color = heroGradientEnd,
    val heroRingColor: Color? = null,
    val heroOnPrimary: Color = Color.White,
    val heroOnSecondary: Color = Color.White.copy(alpha = 0.96f),
    val surfaceOverlayAlpha: Float = 1.0f,
    val backdropDecorPrimary: Color = Color.Transparent,
    val backdropDecorSecondary: Color = Color.Transparent,
    val backdropGradientMid: Color = Color.Transparent,
    val onboardingAccentColor: Color = Color(0xFF1F6959),
    val onboardingPreviewSecondary: Color = Color(0xFF7A5710),
    val onboardingHoleCorner: Dp = 999.dp,
    val iconBadgeTint: Color = Color(0xFF325A5C),
    val iconBadgeBg: Color = Color(0xFFFFFFFF),
    val iconBadgeBgEnd: Color = iconBadgeBg,
    val iconBadgeBorder: Color? = null,
    val iconMotifMainOverride: Color? = null,
    val iconMotifMainBlend: Float = 0f,
    val iconMotifTrimColor: Color? = Color(0xFFE8AA4A)
)

val LocalTuanJiColors = staticCompositionLocalOf {
    yunxiuExtendedColors()
}

val LocalTuanJiDesign = staticCompositionLocalOf {
    yunxiuJadeTokens()
}

// 1. 云岫玉露：天青月白玉雾 + 玉青主色 + 流云鎏金（v7 四角色 + 完整 M3 浮层/反色）
private val YunxiuJadeScheme = lightColorScheme(
    primary = Color(0xFF1F6959),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD7EFE8),
    onPrimaryContainer = Color(0xFF10382E),
    inversePrimary = Color(0xFF88D9C5),
    secondary = Color(0xFF7A5710),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF4ECDA),
    onSecondaryContainer = Color(0xFF473313),
    tertiary = Color(0xFF41648B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFDFEBFA),
    onTertiaryContainer = Color(0xFF1B334D),
    background = Color(0xFFEFF6F3),
    onBackground = Color(0xFF162925),
    surface = Color(0xFFFAFDFC),
    onSurface = Color(0xFF162925),
    surfaceVariant = Color(0xFFE2F0EC),
    onSurfaceVariant = Color(0xFF435F58),
    surfaceTint = Color(0xFF1F6959),
    inverseSurface = Color(0xFF1A302B),
    inverseOnSurface = Color(0xFFEFF6F3),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFDCEAE5),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6FBF9),
    surfaceContainer = Color(0xFFF0F7F4),
    surfaceContainerHigh = Color(0xFFF8FCFA),
    surfaceContainerHighest = Color(0xFFE4F1ED),
    outline = Color(0xFF5A7B73),
    outlineVariant = Color(0xFF62817A),
    scrim = Color(0xFF061012),
    error = Color(0xFFAE3830),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE7E5),
    onErrorContainer = Color(0xFF6B1A14)
)

// 2. 玄天星象：深玄墨青夜空 + 鎏金主交互 + 月青语义（v7 四角色 + 完整 M3 浮层/反色）
private val XuantianStarScheme = darkColorScheme(
    primary = Color(0xFFDFC080),
    onPrimary = Color(0xFF141008),
    primaryContainer = Color(0xFF1B2E35),
    onPrimaryContainer = Color(0xFFF6E9CD),
    inversePrimary = Color(0xFF7B5D1F),
    secondary = Color(0xFF6DB8A6),
    onSecondary = Color(0xFF08241F),
    secondaryContainer = Color(0xFF173230),
    onSecondaryContainer = Color(0xFFD7F2EB),
    tertiary = Color(0xFF9EBBE8),
    onTertiary = Color(0xFF112440),
    tertiaryContainer = Color(0xFF1F3450),
    onTertiaryContainer = Color(0xFFDCE8FC),
    background = Color(0xFF081115),
    onBackground = Color(0xFFECF3F1),
    surface = Color(0xFF111E24),
    onSurface = Color(0xFFECF3F1),
    surfaceVariant = Color(0xFF1B2E35),
    onSurfaceVariant = Color(0xFF9CB4B2),
    surfaceTint = Color(0xFFDFC080),
    inverseSurface = Color(0xFFE6F0EE),
    inverseOnSurface = Color(0xFF132026),
    surfaceBright = Color(0xFF233942),
    surfaceDim = Color(0xFF0A1419),
    surfaceContainerLowest = Color(0xFF0A1419),
    surfaceContainerLow = Color(0xFF101C22),
    surfaceContainer = Color(0xFF14232A),
    surfaceContainerHigh = Color(0xFF17282F),
    surfaceContainerHighest = Color(0xFF1E323B),
    outline = Color(0xFF8FAFAC),
    outlineVariant = Color(0xFF7C9C99),
    scrim = Color(0xFF000000),
    error = Color(0xFFEA8478),
    onError = Color(0xFF141D21),
    errorContainer = Color(0xFF4B1E1A),
    onErrorContainer = Color(0xFFFFDAD5)
)

// 3. 素笺道卷：暖宣纸 + 松烟墨主色 + 朱砂唯一强调红（v7 四角色 + 完整 M3 浮层/反色）
private val SujianScrollScheme = lightColorScheme(
    primary = Color(0xFF242A26),
    onPrimary = Color(0xFFFBF8F0),
    primaryContainer = Color(0xFFEDE6D6),
    onPrimaryContainer = Color(0xFF1B201D),
    inversePrimary = Color(0xFFF29A8E),
    secondary = Color(0xFFA8362A),
    onSecondary = Color(0xFFFBF8F0),
    secondaryContainer = Color(0xFFF6E4E1),
    onSecondaryContainer = Color(0xFF5A1D17),
    tertiary = Color(0xFF316254),
    onTertiary = Color(0xFFFBF8F0),
    tertiaryContainer = Color(0xFFE0ECE8),
    onTertiaryContainer = Color(0xFF18362E),
    background = Color(0xFFF5EFE2),
    onBackground = Color(0xFF1D2320),
    surface = Color(0xFFFBF8F0),
    onSurface = Color(0xFF1D2320),
    surfaceVariant = Color(0xFFEDE6D6),
    onSurfaceVariant = Color(0xFF555C56),
    surfaceTint = Color(0xFF242A26),
    inverseSurface = Color(0xFF242A26),
    inverseOnSurface = Color(0xFFFBF8F0),
    surfaceBright = Color(0xFFFFFDF7),
    surfaceDim = Color(0xFFE8E0CE),
    surfaceContainerLowest = Color(0xFFFFFDF7),
    surfaceContainerLow = Color(0xFFFBF8F0),
    surfaceContainer = Color(0xFFF6F0E4),
    surfaceContainerHigh = Color(0xFFFFFBF2),
    surfaceContainerHighest = Color(0xFFEBE3D2),
    outline = Color(0xFF736957),
    outlineVariant = Color(0xFF7C735F),
    scrim = Color(0xFF121614),
    error = Color(0xFFA8362A),
    onError = Color(0xFFFBF8F0),
    errorContainer = Color(0xFFF8E3E0),
    onErrorContainer = Color(0xFF631912)
)

// 4. 青碧琉璃：冰青至天蓝流光底 + 冰青→晴蓝折射渐变主色 + 高反差白玉磨砂卡（v7 四角色 + 完整 M3 浮层/反色）
private val QingbiGlassScheme = lightColorScheme(
    primary = Color(0xFF0B7080),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCCF0F5),
    onPrimaryContainer = Color(0xFF05333B),
    inversePrimary = Color(0xFF7DD8E5),
    secondary = Color(0xFF0E639B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCEFFF),
    onSecondaryContainer = Color(0xFF0A3354),
    tertiary = Color(0xFF07675E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD4F3EE),
    onTertiaryContainer = Color(0xFF063832),
    background = Color(0xFFE2F4F8),
    onBackground = Color(0xFF0D2429),
    surface = Color(0xFFF6FCFD),
    onSurface = Color(0xFF0D2429),
    surfaceVariant = Color(0xFFD5EEF4),
    onSurfaceVariant = Color(0xFF35535C),
    surfaceTint = Color(0xFF0B7080),
    inverseSurface = Color(0xFF102A30),
    inverseOnSurface = Color(0xFFEFF9FB),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFCEEAF1),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF4FBFD),
    surfaceContainer = Color(0xFFECF8FB),
    surfaceContainerHigh = Color(0xFFF8FDFE),
    surfaceContainerHighest = Color(0xFFDCEFF5),
    outline = Color(0xFF45757E),
    outlineVariant = Color(0xFF527B85),
    scrim = Color(0xFF06161A),
    error = Color(0xFFB22A38),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE4E7),
    onErrorContainer = Color(0xFF6B111C)
)

private fun yunxiuJadeTokens(): TuanJiDesignTokens {
    val ext = yunxiuExtendedColors()
    return TuanJiDesignTokens(
        themeId = AppThemeId.YUNXIU_JADE,
        cardCorner = 20.dp,
        heroCorner = 24.dp,
        buttonCorner = 16.dp,
        chipCorner = 14.dp,
        dialogCorner = 24.dp,
        cardBorderWidth = 1.dp,
        cardElevation = 2.dp,
        backdropStyle = BackdropStyle.YUNXIU_MIST,
        iconBadgeStyle = IconBadgeStyle.JADE_MIST,
        billListStyle = BillListStyle.JADE_GLASS_CARDS,
        navBarStyle = NavBarStyle.JADE_ORB_AXIS,
        chartStyle = ChartStyle.CELADON_DONUT,
        accentGlowStart = Color(0xFFCDE9E0),
        accentGlowEnd = Color(0xFFF0E7D2),
        amountHeroStyle = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = (-0.4).sp),
        amountRowStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        isDark = false,
        titleLetterSpacing = 0.15.sp,
        accentEmphasisColor = YunxiuJadeScheme.primary,
        chatTopActionBg = YunxiuJadeScheme.surface,
        chatTopActionBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatNewActionBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatTopActionInk = YunxiuJadeScheme.onSurface,
        chatPillBg = YunxiuJadeScheme.primaryContainer.copy(alpha = 0.68f),
        chatPillBorder = ext.cardBorder.copy(alpha = 0.7f),
        chatPillInk = YunxiuJadeScheme.primary,
        chatProviderPillBg = YunxiuJadeScheme.primaryContainer.copy(alpha = 0.65f),
        chatProviderPillBorder = ext.cardBorder.copy(alpha = 0.7f),
        chatStarterPillBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatInputBorder = YunxiuJadeScheme.outline,
        chatUserBubbleBg = YunxiuJadeScheme.primary,
        chatUserBubbleInk = YunxiuJadeScheme.onPrimary,
        chatUserBubbleBorder = null,
        chatUserBubbleGradientEnd = null,
        chatBubbleTailCorner = 6.dp,
        chatDraftCardBorder = ext.cardBorder,
        chatDraftTitleColor = YunxiuJadeScheme.onSurface,
        useSealStampSavedBadge = false,
        chatAttachmentBorder = ext.cardBorder,
        dialogBorderColor = null,
        snackbarBorderColor = null,
        progressCorner = 14.dp,
        progressSquareCap = false,
        heroGradientStart = Color(0xFF134F45),
        heroGradientMid = Color(0xFF195F52),
        heroGradientEnd = Color(0xFF206857),
        heroSoftEndColor = null,
        heroShadowColor = Color(0xFF1E6354),
        heroRingColor = Color.White.copy(alpha = 0.08f),
        heroOnPrimary = Color.White,
        heroOnSecondary = Color.White.copy(alpha = 0.96f),
        surfaceOverlayAlpha = 0.90f,
        backdropDecorPrimary = Color(0xFFB9934C).copy(alpha = 0.14f),
        backdropDecorSecondary = Color(0xFF2E7866).copy(alpha = 0.09f),
        backdropGradientMid = Color.Transparent,
        onboardingAccentColor = YunxiuJadeScheme.primary,
        onboardingPreviewSecondary = ext.warningColor,
        onboardingHoleCorner = 999.dp,
        iconBadgeTint = Color(0xFF325A5C),
        iconBadgeBg = Color(0xFFFFFFFF),
        iconBadgeBgEnd = Color(0xFFFFFFFF),
        iconBadgeBorder = null,
        iconMotifMainOverride = null,
        iconMotifMainBlend = 0f,
        iconMotifTrimColor = Color(0xFFE8AA4A)
    )
}

private fun xuantianStarTokens(): TuanJiDesignTokens {
    val ext = xuantianExtendedColors()
    return TuanJiDesignTokens(
        themeId = AppThemeId.XUANTIAN_STAR,
        cardCorner = 18.dp,
        heroCorner = 22.dp,
        buttonCorner = 14.dp,
        chipCorner = 12.dp,
        dialogCorner = 22.dp,
        cardBorderWidth = 1.dp,
        cardElevation = 0.dp,
        backdropStyle = BackdropStyle.XUANTIAN_COSMOS,
        iconBadgeStyle = IconBadgeStyle.STAR_ORBIT,
        billListStyle = BillListStyle.STAR_ORBIT_CARDS,
        navBarStyle = NavBarStyle.FULL_MOON_AXIS,
        chartStyle = ChartStyle.STAR_MANDALA,
        accentGlowStart = Color(0xFF193C3B),
        accentGlowEnd = Color(0xFF2E2A1E),
        amountHeroStyle = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = 0.2.sp),
        amountRowStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        isDark = true,
        titleLetterSpacing = 0.35.sp,
        accentEmphasisColor = ext.goldAccent,
        chatTopActionBg = XuantianStarScheme.surface,
        chatTopActionBorder = ext.goldAccent.copy(alpha = 0.42f),
        chatNewActionBorder = ext.goldAccent.copy(alpha = 0.42f),
        chatTopActionInk = ext.goldAccent,
        chatPillBg = XuantianStarScheme.surfaceContainerHigh,
        chatPillBorder = ext.goldAccent.copy(alpha = 0.35f),
        chatPillInk = ext.goldAccent,
        chatProviderPillBg = XuantianStarScheme.surfaceContainerHigh,
        chatProviderPillBorder = ext.goldAccent.copy(alpha = 0.38f),
        chatStarterPillBorder = ext.goldAccent.copy(alpha = 0.35f),
        chatInputBorder = XuantianStarScheme.outline,
        chatUserBubbleBg = XuantianStarScheme.primaryContainer,
        chatUserBubbleInk = XuantianStarScheme.onPrimaryContainer,
        chatUserBubbleBorder = ext.goldAccent.copy(alpha = 0.55f),
        chatUserBubbleGradientEnd = null,
        chatBubbleTailCorner = 6.dp,
        chatDraftCardBorder = ext.cardBorder,
        chatDraftTitleColor = ext.goldAccent,
        useSealStampSavedBadge = false,
        chatAttachmentBorder = ext.goldAccent.copy(alpha = 0.35f),
        dialogBorderColor = ext.goldAccent.copy(alpha = 0.40f),
        snackbarBorderColor = ext.goldAccent.copy(alpha = 0.45f),
        progressCorner = 12.dp,
        progressSquareCap = false,
        heroGradientStart = Color(0xFF162D35),
        heroGradientMid = Color(0xFF102128),
        heroGradientEnd = Color(0xFF0A161B),
        heroSoftEndColor = null,
        heroShadowColor = Color(0xFF0C181C),
        heroRingColor = Color(0xFFDFC080).copy(alpha = 0.09f),
        heroOnPrimary = Color(0xFFECF3F1),
        heroOnSecondary = Color(0xFF9CB4B2),
        surfaceOverlayAlpha = 1.0f,
        backdropDecorPrimary = Color(0xFFDFC289).copy(alpha = 0.10f),
        backdropDecorSecondary = Color(0xFF8FDAC4).copy(alpha = 0.08f),
        backdropGradientMid = Color.Transparent,
        onboardingAccentColor = ext.goldAccent,
        onboardingPreviewSecondary = XuantianStarScheme.secondary,
        onboardingHoleCorner = 999.dp,
        iconBadgeTint = Color(0xFFDFC080),
        iconBadgeBg = Color(0xFF21363E),
        iconBadgeBgEnd = Color(0xFF0E1A1F),
        iconBadgeBorder = Color(0xFFDFC080),
        iconMotifMainOverride = Color(0xFFE8C681),
        iconMotifMainBlend = 1f,
        iconMotifTrimColor = null
    )
}

private fun sujianScrollTokens(): TuanJiDesignTokens {
    val ext = sujianExtendedColors()
    return TuanJiDesignTokens(
        themeId = AppThemeId.SUJIAN_SCROLL,
        cardCorner = 8.dp,
        heroCorner = 10.dp,
        buttonCorner = 8.dp,
        chipCorner = 6.dp,
        dialogCorner = 12.dp,
        cardBorderWidth = 1.dp,
        cardElevation = 0.dp,
        backdropStyle = BackdropStyle.XUAN_PAPER,
        iconBadgeStyle = IconBadgeStyle.INK_SEAL,
        billListStyle = BillListStyle.BOOK_LEDGER,
        navBarStyle = NavBarStyle.SCHOLAR_SEAL_AXIS,
        chartStyle = ChartStyle.SOLAR_RIBBON,
        accentGlowStart = Color(0xFFEBE3D2),
        accentGlowEnd = Color(0xFFF6F1E6),
        amountHeroStyle = TextStyle(fontSize = 31.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = 0.sp),
        amountRowStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
        isDark = false,
        titleLetterSpacing = 0.25.sp,
        accentEmphasisColor = ext.sealRed,
        chatTopActionBg = SujianScrollScheme.surface,
        chatTopActionBorder = ext.cardBorder,
        chatNewActionBorder = ext.sealRed.copy(alpha = 0.65f),
        chatTopActionInk = SujianScrollScheme.onSurface,
        chatPillBg = ext.sealRed.copy(alpha = 0.08f),
        chatPillBorder = ext.sealRed.copy(alpha = 0.35f),
        chatPillInk = ext.sealRed,
        chatProviderPillBg = SujianScrollScheme.surfaceVariant.copy(alpha = 0.85f),
        chatProviderPillBorder = ext.cardBorder.copy(alpha = 0.7f),
        chatStarterPillBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatInputBorder = SujianScrollScheme.outline,
        chatUserBubbleBg = SujianScrollScheme.primary,
        chatUserBubbleInk = SujianScrollScheme.onPrimary,
        chatUserBubbleBorder = null,
        chatUserBubbleGradientEnd = null,
        chatBubbleTailCorner = 2.dp,
        chatDraftCardBorder = ext.cardBorder,
        chatDraftTitleColor = SujianScrollScheme.onSurface,
        useSealStampSavedBadge = true,
        chatAttachmentBorder = ext.cardBorder,
        dialogBorderColor = ext.cardBorder,
        snackbarBorderColor = SujianScrollScheme.outline,
        progressCorner = 2.dp,
        progressSquareCap = true,
        heroGradientStart = SujianScrollScheme.surface,
        heroGradientMid = null,
        heroGradientEnd = SujianScrollScheme.surface,
        heroSoftEndColor = null,
        heroShadowColor = SujianScrollScheme.primary,
        heroRingColor = null,
        heroOnPrimary = Color(0xFF1D2320),
        heroOnSecondary = Color(0xFF5A615B),
        surfaceOverlayAlpha = 1.0f,
        backdropDecorPrimary = Color(0xFFDDD4C2).copy(alpha = 0.45f),
        backdropDecorSecondary = Color.Transparent,
        backdropGradientMid = Color.Transparent,
        onboardingAccentColor = SujianScrollScheme.primary,
        onboardingPreviewSecondary = ext.sealRed,
        onboardingHoleCorner = 8.dp,
        iconBadgeTint = Color(0xFF325A5C),
        iconBadgeBg = Color(0xFFFDFBF6),
        iconBadgeBgEnd = Color(0xFFEFE7D7),
        iconBadgeBorder = ext.cardBorder,
        iconMotifMainOverride = Color(0xFF373F39),
        iconMotifMainBlend = 1f,
        iconMotifTrimColor = Color(0xFFC34132)
    )
}

private fun qingbiGlassTokens(): TuanJiDesignTokens {
    val ext = qingbiExtendedColors()
    return TuanJiDesignTokens(
        themeId = AppThemeId.QINGBI_GLASS,
        cardCorner = 24.dp,
        heroCorner = 28.dp,
        buttonCorner = 20.dp,
        chipCorner = 16.dp,
        dialogCorner = 26.dp,
        cardBorderWidth = 1.dp,
        cardElevation = 4.dp,
        backdropStyle = BackdropStyle.LIQUID_TURQUOISE,
        iconBadgeStyle = IconBadgeStyle.LIQUID_DROP,
        billListStyle = BillListStyle.FROSTED_FLOATING,
        navBarStyle = NavBarStyle.LIQUID_CAPSULE_AXIS,
        chartStyle = ChartStyle.CRYSTAL_ARC,
        accentGlowStart = Color(0xFF7ADAD0),
        accentGlowEnd = Color(0xFFB5C7FA),
        amountHeroStyle = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, fontFeatureSettings = "tnum", letterSpacing = (-0.5).sp),
        amountRowStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        isDark = false,
        titleLetterSpacing = (-0.25).sp,
        accentEmphasisColor = QingbiGlassScheme.primary,
        chatTopActionBg = QingbiGlassScheme.surface,
        chatTopActionBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatNewActionBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatTopActionInk = QingbiGlassScheme.onSurface,
        chatPillBg = QingbiGlassScheme.surface.copy(alpha = 0.85f),
        chatPillBorder = ext.cardBorder.copy(alpha = 0.7f),
        chatPillInk = QingbiGlassScheme.primary,
        chatProviderPillBg = QingbiGlassScheme.surface.copy(alpha = 0.78f),
        chatProviderPillBorder = ext.cardBorder.copy(alpha = 0.7f),
        chatStarterPillBorder = ext.cardBorder.copy(alpha = 0.85f),
        chatInputBorder = QingbiGlassScheme.outline,
        chatUserBubbleBg = QingbiGlassScheme.primary,
        chatUserBubbleInk = QingbiGlassScheme.onPrimary,
        chatUserBubbleBorder = null,
        chatUserBubbleGradientEnd = QingbiGlassScheme.secondary,
        chatBubbleTailCorner = 6.dp,
        chatDraftCardBorder = ext.cardBorder,
        chatDraftTitleColor = QingbiGlassScheme.primary,
        useSealStampSavedBadge = false,
        chatAttachmentBorder = ext.cardBorder,
        dialogBorderColor = null,
        snackbarBorderColor = null,
        progressCorner = 16.dp,
        progressSquareCap = false,
        heroGradientStart = Color(0xFF085967),
        heroGradientMid = Color(0xFF0B6281),
        heroGradientEnd = Color(0xFF1264A0),
        heroSoftEndColor = Color(0xFFEDF9F7),
        heroShadowColor = QingbiGlassScheme.primary,
        heroRingColor = Color.White.copy(alpha = 0.08f),
        heroOnPrimary = Color.White,
        heroOnSecondary = Color.White.copy(alpha = 0.96f),
        surfaceOverlayAlpha = 0.93f,
        backdropDecorPrimary = Color(0xFFC8F0EA),
        backdropDecorSecondary = Color(0xFFEAEFF9),
        backdropGradientMid = Color(0xFFE4F6F4),
        onboardingAccentColor = QingbiGlassScheme.primary,
        onboardingPreviewSecondary = QingbiGlassScheme.secondary,
        onboardingHoleCorner = 999.dp,
        iconBadgeTint = Color(0xFF325A5C),
        iconBadgeBg = Color(0xFFFFFFFF),
        iconBadgeBgEnd = Color(0xFFFFFFFF),
        iconBadgeBorder = QingbiGlassScheme.primary.copy(alpha = 0.35f),
        iconMotifMainOverride = Color(0xFF078CA7),
        iconMotifMainBlend = 0.22f,
        iconMotifTrimColor = Color(0xFFE8AA4A)
    )
}

private fun yunxiuExtendedColors() = TuanJiExtendedColors(
    expenseColor = Color(0xFFAE3830),
    incomeColor = Color(0xFF1A6B54),
    excludedColor = Color(0xFF4E645F),
    warningColor = Color(0xFF7A5710),
    cardBorder = Color(0xFFCBE0D9),
    softHighlight = Color(0xFFE6F3EE),
    badgeBg = Color(0xFFE6F3EE),
    sealRed = Color(0xFFAE3830),
    goldAccent = Color(0xFFB8924B),
    chartPalette = listOf(Color(0xFF1F6959), Color(0xFF41648B), Color(0xFF906D2F), Color(0xFFAE3830), Color(0xFF607D75))
)

private fun xuantianExtendedColors() = TuanJiExtendedColors(
    expenseColor = Color(0xFFEA8478),
    incomeColor = Color(0xFF6DB8A6),
    excludedColor = Color(0xFF9BB4B2),
    warningColor = Color(0xFFDFC080),
    cardBorder = Color(0xFF2B4246),
    softHighlight = Color(0xFF16282E),
    badgeBg = Color(0xFF1B2E35),
    sealRed = Color(0xFFEA8478),
    goldAccent = Color(0xFFDFC080),
    chartPalette = listOf(Color(0xFFDFC080), Color(0xFF6DB8A6), Color(0xFF7FAEE0), Color(0xFFEA8478), Color(0xFF8EA8A3))
)

private fun sujianExtendedColors() = TuanJiExtendedColors(
    expenseColor = Color(0xFFA8362A),
    incomeColor = Color(0xFF316254),
    excludedColor = Color(0xFF575E58),
    warningColor = Color(0xFF7A5419),
    cardBorder = Color(0xFFDDD4C2),
    softHighlight = Color(0xFFEDE6D6),
    badgeBg = Color(0xFFF2ECE0),
    sealRed = Color(0xFFA8362A),
    goldAccent = Color(0xFFA87D3E),
    chartPalette = listOf(Color(0xFF242A26), Color(0xFFA8362A), Color(0xFF316254), Color(0xFF89652B), Color(0xFF67746D))
)

private fun qingbiExtendedColors() = TuanJiExtendedColors(
    expenseColor = Color(0xFFB22A38),
    incomeColor = Color(0xFF07675E),
    excludedColor = Color(0xFF476367),
    warningColor = Color(0xFF864E08),
    cardBorder = Color(0xFFAADBE5),
    softHighlight = Color(0xFFD9F2F7),
    badgeBg = Color(0xFFE0F5F8),
    sealRed = Color(0xFFB22A38),
    goldAccent = Color(0xFF249BE0),
    chartPalette = listOf(Color(0xFF0B7080), Color(0xFF126EA5), Color(0xFF07675E), Color(0xFFB22A38), Color(0xFF477780))
)

internal fun colorSchemeFor(themeId: AppThemeId): ColorScheme = when (themeId) {
    AppThemeId.YUNXIU_JADE -> YunxiuJadeScheme
    AppThemeId.XUANTIAN_STAR -> XuantianStarScheme
    AppThemeId.SUJIAN_SCROLL -> SujianScrollScheme
    AppThemeId.QINGBI_GLASS -> QingbiGlassScheme
}

internal fun designTokensFor(themeId: AppThemeId): TuanJiDesignTokens = when (themeId) {
    AppThemeId.YUNXIU_JADE -> yunxiuJadeTokens()
    AppThemeId.XUANTIAN_STAR -> xuantianStarTokens()
    AppThemeId.SUJIAN_SCROLL -> sujianScrollTokens()
    AppThemeId.QINGBI_GLASS -> qingbiGlassTokens()
}

internal fun extendedColorsFor(themeId: AppThemeId): TuanJiExtendedColors = when (themeId) {
    AppThemeId.YUNXIU_JADE -> yunxiuExtendedColors()
    AppThemeId.XUANTIAN_STAR -> xuantianExtendedColors()
    AppThemeId.SUJIAN_SCROLL -> sujianExtendedColors()
    AppThemeId.QINGBI_GLASS -> qingbiExtendedColors()
}

private fun typographyFor(design: TuanJiDesignTokens): Typography {
    val titleSpacing = design.titleLetterSpacing
    val headingFamily = if (design.themeId == AppThemeId.SUJIAN_SCROLL) FontFamily.Serif else FontFamily.Default
    return Typography(
        headlineMedium = TextStyle(fontFamily = headingFamily, fontSize = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = titleSpacing),
        titleLarge = TextStyle(fontFamily = headingFamily, fontSize = 20.sp, fontWeight = FontWeight.Bold, letterSpacing = titleSpacing),
        titleMedium = TextStyle(fontFamily = headingFamily, fontSize = 16.sp, fontWeight = FontWeight.Bold),
        bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
        bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
        labelLarge = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium)
    )
}

@Composable
fun TuanJiTheme(
    themeId: AppThemeId,
    content: @Composable () -> Unit
) {
    TuanJiTheme(profile = ThemeRegistry.resolve(themeId), content = content)
}

@Composable
fun TuanJiTheme(
    profile: ThemeProfile,
    content: @Composable () -> Unit
) {
    val colorScheme = profile.colorScheme
    val design = profile.designTokens
    val extended = profile.extendedColors

    val shapes = Shapes(
        extraSmall = RoundedCornerShape(design.buttonCorner),
        small = RoundedCornerShape(design.chipCorner),
        medium = RoundedCornerShape(design.cardCorner),
        large = RoundedCornerShape(design.heroCorner),
        extraLarge = RoundedCornerShape(design.dialogCorner)
    )

    CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides colorScheme.onBackground,
        LocalTuanJiColors provides extended,
        LocalTuanJiDesign provides design
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = shapes,
            typography = typographyFor(design),
            content = content
        )
    }
}
