package com.tuanji.bookkeeping

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.ui.theme.ThemeRegistry
import com.tuanji.bookkeeping.ui.theme.colorSchemeFor
import com.tuanji.bookkeeping.ui.theme.createCustomThemeProfile
import com.tuanji.bookkeeping.ui.theme.designTokensFor
import com.tuanji.bookkeeping.ui.theme.extendedColorsFor
import com.tuanji.bookkeeping.widget.ReceiptCornerStyle
import com.tuanji.bookkeeping.widget.SystemTouchpointTheme
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

class ThemeProfileTest {

    @After
    fun tearDown() {
        ThemeRegistry.clearCustom()
    }

    private fun linearChannel(channel8: Int): Double {
        val s = channel8 / 255.0
        return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(argb: Int): Double {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return 0.2126 * linearChannel(r) + 0.7152 * linearChannel(g) + 0.0722 * linearChannel(b)
    }

    private fun contrastRatio(fgArgb: Int, bgArgb: Int): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }

    private fun assertContrastAtLeast(label: String, fg: Int, bg: Int, minRatio: Double = 3.5) {
        val actual = contrastRatio(fg, bg)
        assertTrue(
            "$label contrast=${"%.2f".format(actual)} < $minRatio " +
                "(fg=#${Integer.toHexString(fg)}, bg=#${Integer.toHexString(bg)})",
            actual >= minRatio
        )
    }

    private fun assertContrastAtLeast(label: String, fg: Color, bg: Color, minRatio: Double = 3.5) {
        assertContrastAtLeast(label, fg.toArgb(), bg.toArgb(), minRatio)
    }

    @Test
    fun builtInThemes_resolveByStringIdMatchOriginalProvidersExactly() {
        assertEquals(4, ThemeRegistry.BuiltInThemes.size)
        assertEquals(
            listOf("YUNXIU_JADE", "XUANTIAN_STAR", "SUJIAN_SCROLL", "QINGBI_GLASS"),
            ThemeRegistry.BuiltInThemes.map { it.id }
        )

        for (themeId in AppThemeId.entries) {
            val profile = ThemeRegistry.resolve(themeId.name)
            assertEquals(themeId.name, profile.id)
            assertEquals(themeId.displayName, profile.displayName)
            assertEquals(themeId.subtitle, profile.subtitle)
            assertEquals(themeId.isDark, profile.isDark)
            assertEquals(colorSchemeFor(themeId), profile.colorScheme)
            assertEquals(extendedColorsFor(themeId), profile.extendedColors)
            assertEquals(designTokensFor(themeId), profile.designTokens)
            assertEquals(themeId.isDark, profile.designTokens.isDark)

            // Built-in touchpoint overloads must match enum API bit-for-bit.
            assertEquals(SystemTouchpointTheme.widgetFor(themeId), SystemTouchpointTheme.widgetFor(profile))
            assertEquals(SystemTouchpointTheme.floatingBallFor(themeId), SystemTouchpointTheme.floatingBallFor(profile))
            val expectedReceipt = SystemTouchpointTheme.receiptFor(themeId)
            val actualReceipt = SystemTouchpointTheme.receiptFor(profile)
            assertArrayEquals(expectedReceipt.gradientColors, actualReceipt.gradientColors)
            assertEquals(expectedReceipt.surfaceSampleColor, actualReceipt.surfaceSampleColor)
            assertEquals(expectedReceipt.borderColor, actualReceipt.borderColor)
            assertEquals(expectedReceipt.cornerStyle, actualReceipt.cornerStyle)
            assertEquals(expectedReceipt.titleColor, actualReceipt.titleColor)
            assertEquals(expectedReceipt.editBtnColor, actualReceipt.editBtnColor)
            assertEquals(expectedReceipt.undoBtnColor, actualReceipt.undoBtnColor)
        }

        assertEquals(ThemeRegistry.defaultProfile, ThemeRegistry.resolve("UNKNOWN_THEME_ID"))
        assertEquals(AppThemeId.YUNXIU_JADE.name, ThemeRegistry.resolve("").id)
    }

    @Test
    fun customThemeProfiles_lightAndDarkHaveReadableContrastNoDefaultPurpleAndValidTouchpoints() {
        val m3DefaultPurples = setOf(
            0xFF6750A4.toInt(),
            0xFFD0BCFF.toInt(),
            0xFFECE6F0.toInt(),
            0xFFF3EDF7.toInt(),
            0xFF2B2930.toInt(),
            0xFF141218.toInt(),
            0xFFFEF7FF.toInt()
        )
        val lightCustom = createCustomThemeProfile(
            id = "CUSTOM_BAMBOO_LIGHT",
            displayName = "竹韵清风",
            primaryColor = Color(0xFF256D4E),
            backgroundColor = Color(0xFFF2F7F4),
            isDark = false,
            cardCorner = 18.dp
        )
        val darkCustom = createCustomThemeProfile(
            id = "CUSTOM_INDIGO_DARK",
            displayName = "青黛夜雨",
            primaryColor = Color(0xFF8CC4E8),
            backgroundColor = Color(0xFF0B141C),
            isDark = true,
            cardCorner = 10.dp
        )

        ThemeRegistry.registerCustom(lightCustom)
        ThemeRegistry.registerCustom(darkCustom)
        assertEquals(6, ThemeRegistry.allProfiles().size)
        assertEquals(lightCustom, ThemeRegistry.resolve("CUSTOM_BAMBOO_LIGHT"))
        assertEquals(darkCustom, ThemeRegistry.resolve("CUSTOM_INDIGO_DARK"))

        for (profile in listOf(lightCustom, darkCustom)) {
            val s = profile.colorScheme
            val e = profile.extendedColors
            val d = profile.designTokens
            val prefix = profile.id

            assertEquals(profile.isDark, d.isDark)
            assertNotNull(profile.touchpointSpec)

            val checkedRoles = listOf(
                "primary" to s.primary,
                "secondary" to s.secondary,
                "tertiary" to s.tertiary,
                "surface" to s.surface,
                "surfaceContainerLowest" to s.surfaceContainerLowest,
                "surfaceContainerLow" to s.surfaceContainerLow,
                "surfaceContainer" to s.surfaceContainer,
                "surfaceContainerHigh" to s.surfaceContainerHigh,
                "surfaceContainerHighest" to s.surfaceContainerHighest,
                "outlineVariant" to s.outlineVariant,
                "errorContainer" to s.errorContainer,
                "onErrorContainer" to s.onErrorContainer,
                "inverseSurface" to s.inverseSurface,
                "inverseOnSurface" to s.inverseOnSurface,
                "inversePrimary" to s.inversePrimary
            )
            checkedRoles.forEach { (role, color) ->
                assertFalse(
                    "$prefix.$role leaked M3 default purple #${Integer.toHexString(color.toArgb())}",
                    color.toArgb() in m3DefaultPurples
                )
            }

            assertContrastAtLeast("$prefix onBackground/background", s.onBackground, s.background, 4.5)
            assertContrastAtLeast("$prefix onSurface/surface", s.onSurface, s.surface, 4.5)
            assertContrastAtLeast("$prefix onSurface/surfaceContainerHigh", s.onSurface, s.surfaceContainerHigh, 4.5)
            assertContrastAtLeast("$prefix onSurfaceVariant/surface", s.onSurfaceVariant, s.surface, 4.5)
            assertContrastAtLeast("$prefix onPrimary/primary", s.onPrimary, s.primary, 4.5)
            assertContrastAtLeast("$prefix onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer, 4.5)
            assertContrastAtLeast("$prefix onSecondary/secondary", s.onSecondary, s.secondary, 4.5)
            assertContrastAtLeast("$prefix onTertiary/tertiary", s.onTertiary, s.tertiary, 4.5)
            assertContrastAtLeast("$prefix onError/error", s.onError, s.error, 4.5)
            assertContrastAtLeast("$prefix inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface, 4.5)
            assertContrastAtLeast("$prefix inversePrimary/inverseSurface", s.inversePrimary, s.inverseSurface, 4.5)

            for ((fgName, fg) in listOf(
                "primary" to s.primary,
                "expenseColor" to e.expenseColor,
                "incomeColor" to e.incomeColor,
                "excludedColor" to e.excludedColor,
                "warningColor" to e.warningColor
            )) {
                assertContrastAtLeast("$prefix $fgName/surface", fg, s.surface, 4.5)
                assertContrastAtLeast("$prefix $fgName/background", fg, s.background, 4.5)
            }

            // Dynamic touchpoint generation without cached touchpointSpec.
            val dynamicProfile = profile.copy(touchpointSpec = null)
            val ball = SystemTouchpointTheme.floatingBallFor(dynamicProfile)
            assertContrastAtLeast("$prefix floatingBall stroke/fill", ball.strokeColor, ball.fillColor, 4.5)

            val receipt = SystemTouchpointTheme.receiptFor(dynamicProfile)
            val bg = receipt.surfaceSampleColor
            assertEquals(3, receipt.gradientColors.size)
            assertContrastAtLeast("$prefix receipt title", receipt.titleColor, bg, 4.5)
            assertContrastAtLeast("$prefix receipt detail", receipt.detailColor, bg, 4.5)
            assertContrastAtLeast("$prefix receipt editBtn", receipt.editBtnColor, bg, 4.5)
            assertContrastAtLeast("$prefix receipt undoBtn", receipt.undoBtnColor, bg, 4.5)
            assertContrastAtLeast("$prefix receipt expense", receipt.expenseColor, bg, 4.5)
            assertContrastAtLeast("$prefix receipt income", receipt.incomeColor, bg, 4.5)
            assertContrastAtLeast("$prefix receipt excluded", receipt.excludedColor, bg, 4.5)

            val widget = SystemTouchpointTheme.widgetFor(dynamicProfile)
            assertContrastAtLeast("$prefix widget title/root", widget.titleColor, widget.rootBgColor, 4.5)
            assertContrastAtLeast("$prefix widget primaryBtn", widget.primaryBtnTextColor, widget.primaryBtnBgColor, 4.5)
        }

        assertEquals(
            ReceiptCornerStyle.SCROLL_SQUARE,
            SystemTouchpointTheme.receiptFor(darkCustom.copy(touchpointSpec = null)).cornerStyle
        )
    }
}
