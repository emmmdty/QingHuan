package com.tuanji.bookkeeping

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.ui.components.shouldAnimateCenterAxis
import com.tuanji.bookkeeping.ui.screens.resolveCategoryBarColor
import com.tuanji.bookkeeping.ui.screens.shouldAnimateStarMandala
import com.tuanji.bookkeeping.ui.screens.shouldCloseChatOverlayOnStop
import com.tuanji.bookkeeping.ui.theme.ChartStyle
import com.tuanji.bookkeeping.ui.theme.NavBarStyle
import com.tuanji.bookkeeping.ui.theme.colorSchemeFor
import com.tuanji.bookkeeping.ui.theme.extendedColorsFor
import com.tuanji.bookkeeping.ui.theme.progressInk
import com.tuanji.bookkeeping.widget.ReceiptCornerStyle
import com.tuanji.bookkeeping.widget.SystemTouchpointTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * 锁定四主题完整 M3 配色角色、正文可读对比度底线（≥3.5:1）、
 * 系统外部触点（小组件/悬浮球/小票）配色一致性，以及 Reduce Motion 与分类占比条纯逻辑。
 */
class ThemeContrastAndTouchpointTest {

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
    fun allFourThemes_defineCompleteM3RolesWithoutDefaultPurpleLeakage() {
        val m3DefaultPurples = setOf(
            0xFF6750A4.toInt(),
            0xFFD0BCFF.toInt(),
            0xFFECE6F0.toInt(),
            0xFFF3EDF7.toInt(),
            0xFF2B2930.toInt(),
            0xFF141218.toInt(),
            0xFFFEF7FF.toInt()
        )
        for (themeId in AppThemeId.entries) {
            val s = colorSchemeFor(themeId)
            val checkedRoles = mapOf(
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
                    "$themeId.$role leaked M3 default purple #${Integer.toHexString(color.toArgb())}",
                    color.toArgb() in m3DefaultPurples
                )
            }
            assertEquals("$themeId previewPrimaryHex out of sync", s.primary.toArgb(), themeId.previewPrimaryHex.toInt())
            assertEquals("$themeId previewBgHex out of sync", s.background.toArgb(), themeId.previewBgHex.toInt())

            val dialogLum = relativeLuminance(s.surfaceContainerHigh.toArgb())
            if (themeId.isDark) {
                assertTrue("$themeId surfaceContainerHigh should be dark", dialogLum < 0.08)
            } else {
                assertTrue("$themeId surfaceContainerHigh should be light", dialogLum > 0.85)
            }
        }
    }

    @Test
    fun allFourThemes_meetReadableTextContrastBaseline() {
        for (themeId in AppThemeId.entries) {
            val s = colorSchemeFor(themeId)
            val e = extendedColorsFor(themeId)
            val prefix = themeId.name

            assertContrastAtLeast("$prefix onBackground/background", s.onBackground, s.background)
            assertContrastAtLeast("$prefix onSurface/surface", s.onSurface, s.surface)
            assertContrastAtLeast("$prefix onSurface/surfaceContainerHigh", s.onSurface, s.surfaceContainerHigh)
            assertContrastAtLeast("$prefix onSurfaceVariant/surface", s.onSurfaceVariant, s.surface)
            assertContrastAtLeast("$prefix onSurfaceVariant/background", s.onSurfaceVariant, s.background)
            assertContrastAtLeast("$prefix onPrimary/primary", s.onPrimary, s.primary)
            assertContrastAtLeast("$prefix onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer)
            assertContrastAtLeast("$prefix onSecondary/secondary", s.onSecondary, s.secondary)
            assertContrastAtLeast("$prefix onTertiary/tertiary", s.onTertiary, s.tertiary)
            assertContrastAtLeast("$prefix onError/error", s.onError, s.error)
            assertContrastAtLeast("$prefix onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer)
            assertContrastAtLeast("$prefix inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface)
            assertContrastAtLeast("$prefix inversePrimary/inverseSurface", s.inversePrimary, s.inverseSurface)

            val semanticTextColors = listOf(
                "primary" to s.primary,
                "secondary" to s.secondary,
                "tertiary" to s.tertiary,
                "error" to s.error,
                "expenseColor" to e.expenseColor,
                "incomeColor" to e.incomeColor,
                "excludedColor" to e.excludedColor,
                "warningColor" to e.warningColor
            )
            for ((fgName, fg) in semanticTextColors) {
                assertContrastAtLeast("$prefix $fgName/surface", fg, s.surface)
                assertContrastAtLeast("$prefix $fgName/background", fg, s.background)
            }
            assertEquals(s.primary, progressInk(s.primary, s))
        }

        val yunxiuExt = extendedColorsFor(AppThemeId.YUNXIU_JADE)
        assertEquals(Color(0xFFB8924B), yunxiuExt.goldAccent)
        assertNotEquals(yunxiuExt.goldAccent, yunxiuExt.warningColor)
    }

    @Test
    fun systemTouchpoints_widgetFloatingBallAndReceiptFollowFourThemesWithContrast() {
        val legacyCoral = 0xFFFF7F6B.toInt()
        val legacyWarmPink = 0xFFFFFBF8.toInt()
        val rootBgs = mutableSetOf<Int>()
        val avatarBgs = mutableSetOf<Int>()
        val primaryBgs = mutableSetOf<Int>()
        val secondaryBgs = mutableSetOf<Int>()

        for (themeId in AppThemeId.entries) {
            val prefix = themeId.name
            val w = SystemTouchpointTheme.widgetFor(themeId)
            val scheme = colorSchemeFor(themeId)
            rootBgs += w.rootBgRes
            avatarBgs += w.avatarBgRes
            primaryBgs += w.primaryBtnBgRes
            secondaryBgs += w.secondaryBtnBgRes
            assertEquals("$prefix widget primary should sync with theme primary", scheme.primary.toArgb(), w.primaryBtnBgColor)
            assertNotEquals("$prefix widget primary still legacy coral", legacyCoral, w.primaryBtnBgColor)
            assertNotEquals("$prefix widget bg still legacy warm pink", legacyWarmPink, w.rootBgColor)
            assertContrastAtLeast("$prefix widget title/root", w.titleColor, w.rootBgColor)
            assertContrastAtLeast("$prefix widget subtitle/root", w.subtitleColor, w.rootBgColor)
            assertContrastAtLeast("$prefix widget primaryBtn", w.primaryBtnTextColor, w.primaryBtnBgColor)
            assertContrastAtLeast("$prefix widget secondaryBtn", w.secondaryBtnTextColor, w.secondaryBtnBgColor)

            val ball = SystemTouchpointTheme.floatingBallFor(themeId)
            assertNotEquals("$prefix floating ball still legacy coral", legacyCoral, ball.fillColor)

            val r = SystemTouchpointTheme.receiptFor(themeId)
            val bg = r.surfaceSampleColor
            assertContrastAtLeast("$prefix receipt title", r.titleColor, bg)
            assertContrastAtLeast("$prefix receipt detail", r.detailColor, bg)
            assertContrastAtLeast("$prefix receipt hint", r.hintColor, bg)
            assertContrastAtLeast("$prefix receipt editBtn", r.editBtnColor, bg)
            assertContrastAtLeast("$prefix receipt undoBtn", r.undoBtnColor, bg)
            assertContrastAtLeast("$prefix receipt expense", r.expenseColor, bg)
            assertContrastAtLeast("$prefix receipt income", r.incomeColor, bg)
            assertContrastAtLeast("$prefix receipt excluded", r.excludedColor, bg)
            if (themeId.isDark) {
                assertTrue("$prefix receipt surface should be dark", relativeLuminance(bg) < 0.08)
            } else {
                assertTrue("$prefix receipt surface should be light", relativeLuminance(bg) > 0.75)
            }
        }
        assertEquals(4, rootBgs.size)
        assertEquals(4, avatarBgs.size)
        assertEquals(4, primaryBgs.size)
        assertEquals(4, secondaryBgs.size)
        assertEquals(ReceiptCornerStyle.SCROLL_SQUARE, SystemTouchpointTheme.receiptFor(AppThemeId.SUJIAN_SCROLL).cornerStyle)
        assertEquals(ReceiptCornerStyle.CRYSTAL_ROUND, SystemTouchpointTheme.receiptFor(AppThemeId.QINGBI_GLASS).cornerStyle)
    }

    @Test
    fun reduceMotion_categoryBarColor_andOverlayLockBehaveAsSpecified() {
        for (style in NavBarStyle.entries) {
            assertFalse("reduceMotion=true must stop $style", shouldAnimateCenterAxis(true, style))
            val expected = style == NavBarStyle.JADE_ORB_AXIS || style == NavBarStyle.FULL_MOON_AXIS
            assertEquals("reduceMotion=false for $style", expected, shouldAnimateCenterAxis(false, style))
        }
        for (style in ChartStyle.entries) {
            assertFalse("reduceMotion=true must stop $style", shouldAnimateStarMandala(true, style))
            assertEquals("reduceMotion=false for $style", style == ChartStyle.STAR_MANDALA, shouldAnimateStarMandala(false, style))
        }

        val foodHex = 0xFFE86F51L
        val transportHex = 0xFF3E7CB1L
        assertEquals(Color(foodHex), resolveCategoryBarColor(foodHex, isDark = false))
        assertEquals(Color(foodHex), resolveCategoryBarColor(foodHex, isDark = true))
        assertEquals(Color(transportHex), resolveCategoryBarColor(transportHex, isDark = false))

        val paleYellowHex = 0xFFFFFFAAL
        val darkenedPale = resolveCategoryBarColor(paleYellowHex, isDark = false)
        assertTrue("overly light category color should darken on light theme", darkenedPale.luminance() < Color(paleYellowHex).luminance())
        assertEquals(Color(paleYellowHex), resolveCategoryBarColor(paleYellowHex, isDark = true))

        assertFalse(shouldCloseChatOverlayOnStop(lockDismiss = true))
        assertTrue(shouldCloseChatOverlayOnStop(lockDismiss = false))
    }
}
