package com.tuanji.bookkeeping.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.widget.SystemTouchpointSpec
import com.tuanji.bookkeeping.widget.SystemTouchpointTheme

/**
 * 字符串 ID 驱动的主题完整配置模型（内置主题与后续自定义主题共用同一套消费通道）。
 */
data class ThemeProfile(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val isDark: Boolean,
    val colorScheme: ColorScheme,
    val extendedColors: TuanJiExtendedColors,
    val designTokens: TuanJiDesignTokens,
    val touchpointSpec: SystemTouchpointSpec? = null
)

/**
 * 主题注册中心：
 * - 内置 4 套主题以 `AppThemeId.name` 注册，100% 兼容现有 DataStore 持久化键；
 * - 预留自定义主题注册、查询与按主色/背景色自动推导完整配色的工厂能力。
 */
object ThemeRegistry {
    private val customLock = Any()
    private val customProfiles = LinkedHashMap<String, ThemeProfile>()

    val BuiltInThemes: List<ThemeProfile> = AppThemeId.entries.map { themeId ->
        ThemeProfile(
            id = themeId.name,
            displayName = themeId.displayName,
            subtitle = themeId.subtitle,
            isDark = themeId.isDark,
            colorScheme = colorSchemeFor(themeId),
            extendedColors = extendedColorsFor(themeId),
            designTokens = designTokensFor(themeId),
            touchpointSpec = SystemTouchpointTheme.specFor(themeId)
        )
    }

    private val builtInById: Map<String, ThemeProfile> = BuiltInThemes.associateBy { it.id }
    private val builtInByEnum: Map<AppThemeId, ThemeProfile> =
        AppThemeId.entries.associateWith { id -> builtInById.getValue(id.name) }

    val defaultProfile: ThemeProfile = builtInByEnum.getValue(AppThemeId.YUNXIU_JADE)

    fun isBuiltIn(id: String): Boolean = id in builtInById

    fun resolve(themeId: AppThemeId): ThemeProfile =
        builtInByEnum[themeId] ?: defaultProfile

    fun resolve(id: String): ThemeProfile {
        builtInById[id]?.let { return it }
        synchronized(customLock) {
            customProfiles[id]?.let { return it }
        }
        return defaultProfile
    }

    fun registerCustom(profile: ThemeProfile) {
        require(profile.id.isNotBlank()) { "ThemeProfile.id must not be blank" }
        require(profile.id !in builtInById) { "Cannot override built-in theme id: ${profile.id}" }
        synchronized(customLock) {
            customProfiles[profile.id] = profile
        }
    }

    fun unregisterCustom(id: String): Boolean = synchronized(customLock) {
        customProfiles.remove(id) != null
    }

    fun clearCustom() {
        synchronized(customLock) {
            customProfiles.clear()
        }
    }

    fun allProfiles(): List<ThemeProfile> = synchronized(customLock) {
        BuiltInThemes + customProfiles.values.toList()
    }
}

private fun wcagContrast(fg: Color, bg: Color): Float {
    val l1 = fg.luminance()
    val l2 = bg.luminance()
    return (maxOf(l1, l2) + 0.05f) / (minOf(l1, l2) + 0.05f)
}

private fun pickOnColor(bg: Color): Color {
    val lightInk = Color(0xFFFFFFFF)
    val darkInk = Color(0xFF111615)
    return if (wcagContrast(lightInk, bg) >= wcagContrast(darkInk, bg)) lightInk else darkInk
}

private fun ensureMinContrast(
    candidate: Color,
    background: Color,
    minRatio: Float,
    lighten: Boolean
): Color {
    if (wcagContrast(candidate, background) >= minRatio) return candidate
    val target = if (lighten) Color(0xFFFFFFFF) else Color(0xFF0A0E0E)
    var lo = 0f
    var hi = 1f
    var best = target
    repeat(12) {
        val mid = (lo + hi) * 0.5f
        val mixed = lerp(candidate, target, mid)
        if (wcagContrast(mixed, background) >= minRatio) {
            best = mixed
            hi = mid
        } else {
            lo = mid
        }
    }
    return best
}

private fun ensureMinContrastOnBoth(
    candidate: Color,
    surface: Color,
    background: Color,
    minRatio: Float,
    lighten: Boolean
): Color {
    val first = ensureMinContrast(candidate, surface, minRatio, lighten)
    return ensureMinContrast(first, background, minRatio, lighten)
}

/**
 * 自定义主题工厂：基于主色、背景色与明暗模式自动推导完整 M3 `ColorScheme`、
 * `TuanJiExtendedColors`、`TuanJiDesignTokens` 与系统触点规格，并保证正文与语义色对比度可读。
 */
fun createCustomThemeProfile(
    id: String,
    displayName: String,
    primaryColor: Color,
    backgroundColor: Color,
    isDark: Boolean,
    subtitle: String = "自定义主题",
    secondaryColor: Color? = null,
    cardCorner: Dp = 20.dp,
    backdropStyle: BackdropStyle = if (isDark) BackdropStyle.XUANTIAN_COSMOS else BackdropStyle.YUNXIU_MIST,
    iconBadgeStyle: IconBadgeStyle = if (isDark) IconBadgeStyle.STAR_ORBIT else IconBadgeStyle.JADE_MIST,
    billListStyle: BillListStyle = if (isDark) BillListStyle.STAR_ORBIT_CARDS else BillListStyle.JADE_GLASS_CARDS,
    navBarStyle: NavBarStyle = if (isDark) NavBarStyle.FULL_MOON_AXIS else NavBarStyle.JADE_ORB_AXIS,
    chartStyle: ChartStyle = if (isDark) ChartStyle.STAR_MANDALA else ChartStyle.CELADON_DONUT
): ThemeProfile {
    require(id.isNotBlank()) { "Custom theme id must not be blank" }
    require(displayName.isNotBlank()) { "Custom theme displayName must not be blank" }

    val normalizedBg = if (isDark) {
        if (backgroundColor.luminance() > 0.12f) lerp(backgroundColor, Color(0xFF0A1115), 0.85f)
        else backgroundColor
    } else {
        if (backgroundColor.luminance() < 0.72f) lerp(backgroundColor, Color(0xFFF6FAF8), 0.85f)
        else backgroundColor
    }

    val surface = if (isDark) {
        lerp(normalizedBg, Color.White, 0.05f)
    } else {
        lerp(normalizedBg, Color.White, 0.55f)
    }

    val primary = ensureMinContrastOnBoth(
        candidate = primaryColor.copy(alpha = 1f),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val onPrimary = pickOnColor(primary)

    val rawSecondary = secondaryColor?.copy(alpha = 1f) ?: if (isDark) {
        lerp(Color(0xFF6DB8A6), primary, 0.25f)
    } else {
        lerp(Color(0xFF6C5420), primary, 0.20f)
    }
    val secondary = ensureMinContrastOnBoth(
        candidate = rawSecondary,
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val onSecondary = pickOnColor(secondary)

    val tertiary = ensureMinContrastOnBoth(
        candidate = if (isDark) Color(0xFF9EBBE8) else Color(0xFF3E6188),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val onTertiary = pickOnColor(tertiary)

    val errorColor = ensureMinContrastOnBoth(
        candidate = if (isDark) Color(0xFFEA8478) else Color(0xFFAE3830),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val onError = pickOnColor(errorColor)

    val primaryContainer = if (isDark) {
        lerp(surface, primary, 0.16f)
    } else {
        lerp(surface, primary, 0.14f)
    }
    val onPrimaryContainer = ensureMinContrast(
        candidate = if (isDark) Color(0xFFF3F6F4) else lerp(Color(0xFF0E1D19), primary, 0.30f),
        background = primaryContainer,
        minRatio = 7.0f,
        lighten = isDark
    )

    val secondaryContainer = if (isDark) {
        lerp(surface, secondary, 0.16f)
    } else {
        lerp(surface, secondary, 0.14f)
    }
    val onSecondaryContainer = ensureMinContrast(
        candidate = if (isDark) Color(0xFFF0F6F4) else lerp(Color(0xFF1F1C14), secondary, 0.30f),
        background = secondaryContainer,
        minRatio = 7.0f,
        lighten = isDark
    )

    val tertiaryContainer = if (isDark) {
        lerp(surface, tertiary, 0.16f)
    } else {
        lerp(surface, tertiary, 0.14f)
    }
    val onTertiaryContainer = ensureMinContrast(
        candidate = if (isDark) Color(0xFFE8F1FC) else lerp(Color(0xFF14243A), tertiary, 0.30f),
        background = tertiaryContainer,
        minRatio = 7.0f,
        lighten = isDark
    )

    val errorContainer = if (isDark) Color(0xFF4B1E1A) else Color(0xFFFCE7E5)
    val onErrorContainer = if (isDark) Color(0xFFFFDAD5) else Color(0xFF6B1A14)

    val onBackground = ensureMinContrast(
        candidate = if (isDark) Color(0xFFECF3F1) else Color(0xFF162421),
        background = normalizedBg,
        minRatio = 7.0f,
        lighten = isDark
    )
    val onSurface = ensureMinContrast(
        candidate = if (isDark) Color(0xFFECF3F1) else Color(0xFF162421),
        background = surface,
        minRatio = 7.0f,
        lighten = isDark
    )
    val onSurfaceVariant = ensureMinContrastOnBoth(
        candidate = if (isDark) Color(0xFF9DB2B0) else Color(0xFF465B56),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.6f,
        lighten = isDark
    )

    val surfaceBright = if (isDark) lerp(normalizedBg, Color.White, 0.13f) else Color(0xFFFFFFFF)
    val surfaceDim = if (isDark) lerp(normalizedBg, Color.Black, 0.18f) else lerp(normalizedBg, primary, 0.08f)
    val surfaceContainerLowest = if (isDark) lerp(normalizedBg, Color.Black, 0.16f) else Color(0xFFFFFFFF)
    val surfaceContainerLow = if (isDark) lerp(normalizedBg, Color.White, 0.04f) else lerp(normalizedBg, Color.White, 0.42f)
    val surfaceContainer = if (isDark) lerp(normalizedBg, Color.White, 0.07f) else lerp(normalizedBg, Color.White, 0.22f)
    val surfaceContainerHigh = if (isDark) lerp(normalizedBg, Color.White, 0.10f) else lerp(normalizedBg, Color.White, 0.68f)
    val surfaceContainerHighest = if (isDark) lerp(normalizedBg, Color.White, 0.14f) else lerp(normalizedBg, primary, 0.07f)
    val surfaceVariant = if (isDark) lerp(normalizedBg, primary, 0.13f) else lerp(normalizedBg, primary, 0.09f)

    val inverseSurface = if (isDark) Color(0xFFE6F0EE) else lerp(Color(0xFF1A2825), primary, 0.12f)
    val inverseOnSurface = ensureMinContrast(
        candidate = if (isDark) Color(0xFF132026) else lerp(normalizedBg, Color.White, 0.40f),
        background = inverseSurface,
        minRatio = 7.0f,
        lighten = !isDark
    )
    val inversePrimary = ensureMinContrast(
        candidate = if (isDark) lerp(primary, Color.Black, 0.42f) else lerp(primary, Color.White, 0.48f),
        background = inverseSurface,
        minRatio = 4.6f,
        lighten = !isDark
    )

    val outline = ensureMinContrast(
        candidate = if (isDark) Color(0xFF8FAFAC) else lerp(onSurfaceVariant, surface, 0.18f),
        background = surface,
        minRatio = 3.0f,
        lighten = isDark
    )
    val outlineVariant = if (isDark) Color(0xFF7C9C99) else lerp(onSurfaceVariant, surface, 0.24f)
    val scrim = if (isDark) Color(0xFF000000) else Color(0xFF081214)

    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = inversePrimary,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = normalizedBg,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            surfaceBright = surfaceBright,
            surfaceDim = surfaceDim,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            scrim = scrim,
            error = errorColor,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            inversePrimary = inversePrimary,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = normalizedBg,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceTint = primary,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            surfaceBright = surfaceBright,
            surfaceDim = surfaceDim,
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            scrim = scrim,
            error = errorColor,
            onError = onError,
            errorContainer = errorContainer,
            onErrorContainer = onErrorContainer
        )
    }

    val incomeColor = ensureMinContrastOnBoth(
        candidate = if (isDark) Color(0xFF6DB8A6) else Color(0xFF1A6B54),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val excludedColor = ensureMinContrastOnBoth(
        candidate = if (isDark) Color(0xFF9BB4B2) else Color(0xFF4E645F),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val warningColor = ensureMinContrastOnBoth(
        candidate = if (isDark) Color(0xFFDFC080) else Color(0xFF7A5710),
        surface = surface,
        background = normalizedBg,
        minRatio = 4.5f,
        lighten = isDark
    )
    val cardBorder = if (isDark) lerp(surface, Color.White, 0.16f) else lerp(normalizedBg, primary, 0.22f)
    val softHighlight = if (isDark) lerp(surface, primary, 0.12f) else lerp(surface, primary, 0.10f)
    val badgeBg = if (isDark) lerp(surface, primary, 0.15f) else lerp(surface, primary, 0.12f)
    val goldAccent = if (isDark) primary else Color(0xFFB8924B)

    val extendedColors = TuanJiExtendedColors(
        expenseColor = errorColor,
        incomeColor = incomeColor,
        excludedColor = excludedColor,
        warningColor = warningColor,
        cardBorder = cardBorder,
        softHighlight = softHighlight,
        badgeBg = badgeBg,
        sealRed = errorColor,
        goldAccent = goldAccent,
        chartPalette = listOf(primary, secondary, tertiary, errorColor, excludedColor)
    )

    val clampedCardCorner = cardCorner.coerceIn(4.dp, 28.dp)
    val chipCorner = (clampedCardCorner - 6.dp).coerceAtLeast(4.dp)
    val buttonCorner = (clampedCardCorner - 4.dp).coerceAtLeast(6.dp)
    val heroCorner = (clampedCardCorner + 4.dp).coerceAtMost(28.dp)
    val dialogCorner = (clampedCardCorner + 4.dp).coerceAtMost(28.dp)
    val squareStyle = clampedCardCorner <= 10.dp

    val heroStart = if (isDark) lerp(surface, primary, 0.08f) else lerp(primary, Color.Black, 0.18f)
    val heroEnd = if (isDark) normalizedBg else primary
    val heroOnPrimary = if (isDark) onSurface else onPrimary
    val heroOnSecondary = if (isDark) onSurfaceVariant else onPrimary.copy(alpha = 0.92f)

    val designTokens = TuanJiDesignTokens(
        themeId = if (isDark) AppThemeId.XUANTIAN_STAR else AppThemeId.YUNXIU_JADE,
        cardCorner = clampedCardCorner,
        heroCorner = heroCorner,
        buttonCorner = buttonCorner,
        chipCorner = chipCorner,
        dialogCorner = dialogCorner,
        cardBorderWidth = 1.dp,
        cardElevation = if (isDark || squareStyle) 0.dp else 2.dp,
        backdropStyle = backdropStyle,
        iconBadgeStyle = iconBadgeStyle,
        billListStyle = billListStyle,
        navBarStyle = navBarStyle,
        chartStyle = chartStyle,
        accentGlowStart = lerp(normalizedBg, primary, if (isDark) 0.24f else 0.18f),
        accentGlowEnd = lerp(normalizedBg, secondary, if (isDark) 0.18f else 0.14f),
        amountHeroStyle = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum", letterSpacing = (-0.2).sp),
        amountRowStyle = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
        isDark = isDark,
        titleLetterSpacing = if (isDark) 0.25.sp else 0.15.sp,
        accentEmphasisColor = primary,
        chatTopActionBg = surface,
        chatTopActionBorder = if (isDark) primary.copy(alpha = 0.42f) else cardBorder.copy(alpha = 0.85f),
        chatNewActionBorder = if (isDark) primary.copy(alpha = 0.42f) else cardBorder.copy(alpha = 0.85f),
        chatTopActionInk = if (isDark) primary else onSurface,
        chatPillBg = if (isDark) surfaceContainerHigh else primaryContainer.copy(alpha = 0.68f),
        chatPillBorder = if (isDark) primary.copy(alpha = 0.35f) else cardBorder.copy(alpha = 0.7f),
        chatPillInk = primary,
        chatProviderPillBg = if (isDark) surfaceContainerHigh else primaryContainer.copy(alpha = 0.65f),
        chatProviderPillBorder = if (isDark) primary.copy(alpha = 0.38f) else cardBorder.copy(alpha = 0.7f),
        chatStarterPillBorder = if (isDark) primary.copy(alpha = 0.35f) else cardBorder.copy(alpha = 0.85f),
        chatInputBorder = outline,
        chatUserBubbleBg = if (isDark) primaryContainer else primary,
        chatUserBubbleInk = if (isDark) onPrimaryContainer else onPrimary,
        chatUserBubbleBorder = if (isDark) primary.copy(alpha = 0.55f) else null,
        chatUserBubbleGradientEnd = null,
        chatBubbleTailCorner = if (squareStyle) 2.dp else 6.dp,
        chatDraftCardBorder = cardBorder,
        chatDraftTitleColor = if (isDark) primary else onSurface,
        useSealStampSavedBadge = false,
        chatAttachmentBorder = if (isDark) primary.copy(alpha = 0.35f) else cardBorder,
        dialogBorderColor = if (isDark) primary.copy(alpha = 0.40f) else if (squareStyle) cardBorder else null,
        snackbarBorderColor = if (isDark) primary.copy(alpha = 0.45f) else if (squareStyle) outline else null,
        progressCorner = if (squareStyle) 2.dp else chipCorner,
        progressSquareCap = squareStyle,
        heroGradientStart = heroStart,
        heroGradientMid = null,
        heroGradientEnd = heroEnd,
        heroSoftEndColor = null,
        heroShadowColor = primary,
        heroRingColor = if (isDark || squareStyle) null else Color.White.copy(alpha = 0.08f),
        heroOnPrimary = heroOnPrimary,
        heroOnSecondary = heroOnSecondary,
        surfaceOverlayAlpha = if (isDark || squareStyle) 1.0f else 0.92f,
        backdropDecorPrimary = primary.copy(alpha = if (isDark) 0.10f else 0.12f),
        backdropDecorSecondary = secondary.copy(alpha = if (isDark) 0.08f else 0.09f),
        backdropGradientMid = surface,
        onboardingAccentColor = primary,
        onboardingPreviewSecondary = secondary,
        onboardingHoleCorner = if (squareStyle) clampedCardCorner else 999.dp,
        iconBadgeTint = if (isDark) primary else onSurfaceVariant,
        iconBadgeBg = if (isDark) surfaceContainerHigh else surfaceBright,
        iconBadgeBgEnd = if (isDark) normalizedBg else surfaceBright,
        iconBadgeBorder = if (isDark) primary else cardBorder,
        iconMotifMainOverride = if (isDark) primary else null,
        iconMotifMainBlend = if (isDark) 1f else 0f,
        iconMotifTrimColor = if (isDark) null else secondary
    )

    val baseProfile = ThemeProfile(
        id = id,
        displayName = displayName,
        subtitle = subtitle,
        isDark = isDark,
        colorScheme = colorScheme,
        extendedColors = extendedColors,
        designTokens = designTokens,
        touchpointSpec = null
    )
    return baseProfile.copy(touchpointSpec = SystemTouchpointTheme.specFor(baseProfile))
}
