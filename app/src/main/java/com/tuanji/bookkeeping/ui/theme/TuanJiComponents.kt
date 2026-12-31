package com.tuanji.bookkeeping.ui.theme

import androidx.compose.material3.FilterChipDefaults
import androidx.compose.ui.graphics.luminance
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import android.animation.ValueAnimator
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.domain.FormatUtils
import com.tuanji.bookkeeping.ui.components.LocalToday
import java.time.Instant
import java.time.ZoneOffset

/**
 * 四套独立设计语言的页面背景层（全部经 drawWithCache 预缓存，符合 R18）：
 * 1. 云岫玉露：天青月白玉雾径向柔晕 + 极淡流云金丝弧线
 * 2. 玄天星象：深玄墨青夜空 + 极克制同心鎏金星轨弧线
 * 3. 素笺道卷：温润宣纸纯平明度，零噪点干扰
 * 4. 青碧琉璃：青碧至月白斜向通透流光渐变，文字内容由高不透明度白玉磨砂卡托底
 */
fun Modifier.tuanJiBackdrop(
    design: TuanJiDesignTokens,
    backgroundColor: Color
): Modifier = this
    .background(backgroundColor)
    .drawWithCache {
        when (design.backdropStyle) {
            BackdropStyle.YUNXIU_MIST -> {
                val c1 = Offset(size.width * 0.22f, size.height * 0.08f)
                val r1 = (size.width * 0.72f).coerceAtLeast(1f)
                val b1 = Brush.radialGradient(
                    colors = listOf(design.accentGlowStart.copy(alpha = 0.58f), Color.Transparent),
                    center = c1,
                    radius = r1
                )
                val c2 = Offset(size.width * 0.86f, size.height * 0.24f)
                val r2 = (size.width * 0.58f).coerceAtLeast(1f)
                val b2 = Brush.radialGradient(
                    colors = listOf(design.accentGlowEnd.copy(alpha = 0.42f), Color.Transparent),
                    center = c2,
                    radius = r2
                )
                val cloudStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                val cloudGold = design.backdropDecorPrimary
                val cloudJade = design.backdropDecorSecondary
                val mistArc1 = Path().apply {
                    moveTo(-size.width * 0.05f, size.height * 0.22f)
                    cubicTo(
                        size.width * 0.26f, size.height * 0.17f,
                        size.width * 0.62f, size.height * 0.26f,
                        size.width * 1.05f, size.height * 0.19f
                    )
                }
                val mistArc2 = Path().apply {
                    moveTo(-size.width * 0.05f, size.height * 0.78f)
                    cubicTo(
                        size.width * 0.34f, size.height * 0.73f,
                        size.width * 0.70f, size.height * 0.83f,
                        size.width * 1.05f, size.height * 0.76f
                    )
                }
                onDrawBehind {
                    drawCircle(brush = b1, radius = r1, center = c1)
                    drawCircle(brush = b2, radius = r2, center = c2)
                    drawPath(mistArc1, cloudGold, style = cloudStroke)
                    drawPath(mistArc2, cloudJade, style = cloudStroke)
                }
            }

            BackdropStyle.XUANTIAN_COSMOS -> {
                val c1 = Offset(size.width * 0.5f, size.height * 0.12f)
                val r1 = (size.width * 0.78f).coerceAtLeast(1f)
                val b1 = Brush.radialGradient(
                    colors = listOf(design.accentGlowStart.copy(alpha = 0.62f), Color.Transparent),
                    center = c1,
                    radius = r1
                )
                val orbitCenter = Offset(size.width * 0.5f, size.height * 0.10f)
                val orbitStroke = Stroke(width = 0.8.dp.toPx())
                val orbitGold = design.backdropDecorPrimary
                val orbitJade = design.backdropDecorSecondary
                val rOrbit1 = size.width * 0.42f
                val rOrbit2 = size.width * 0.68f
                onDrawBehind {
                    drawCircle(brush = b1, radius = r1, center = c1)
                    drawCircle(color = orbitGold, radius = rOrbit1, center = orbitCenter, style = orbitStroke)
                    drawCircle(color = orbitJade, radius = rOrbit2, center = orbitCenter, style = orbitStroke)
                }
            }

            BackdropStyle.XUAN_PAPER -> {
                val borderTint = design.backdropDecorPrimary
                val topLineY = 1.dp.toPx()
                onDrawBehind {
                    drawLine(borderTint, Offset(0f, topLineY), Offset(size.width, topLineY), strokeWidth = 1.dp.toPx())
                }
            }

            BackdropStyle.LIQUID_TURQUOISE -> {
                val linear = Brush.linearGradient(
                    colors = listOf(
                        design.backdropDecorPrimary,
                        design.backdropGradientMid,
                        design.backdropDecorSecondary
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(size.width, size.height)
                )
                val c1 = Offset(size.width * 0.85f, size.height * 0.06f)
                val r1 = (size.width * 0.68f).coerceAtLeast(1f)
                val b1 = Brush.radialGradient(
                    colors = listOf(design.accentGlowStart.copy(alpha = 0.45f), Color.Transparent),
                    center = c1,
                    radius = r1
                )
                val c2 = Offset(size.width * 0.14f, size.height * 0.82f)
                val r2 = (size.width * 0.62f).coerceAtLeast(1f)
                val b2 = Brush.radialGradient(
                    colors = listOf(design.accentGlowEnd.copy(alpha = 0.38f), Color.Transparent),
                    center = c2,
                    radius = r2
                )
                onDrawBehind {
                    drawRect(brush = linear)
                    drawCircle(brush = b1, radius = r1, center = c1)
                    drawCircle(brush = b2, radius = r2, center = c2)
                }
            }
        }
    }

/**
 * 随 4 套主题各自切换形制、材质与边框的统一卡片容器：
 * - 云岫玉露：通透白玉琉璃卡 + 浅青细描边 + 轻玉影
 * - 玄天星象：深青玄玉片 + 顶部鎏金渐隐微边
 * - 素笺道卷：宣纸无阴影平贴 + 1dp 松烟细墨边
 * - 青碧琉璃：高不透明度（0.94f）白玉磨砂浮卡 + 晶透顶光边（保证文字高对比度）
 */
@Composable
fun TuanJiCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    cornerRadius: Dp? = null,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val corner = cornerRadius ?: design.cardCorner
    val shape = RoundedCornerShape(corner)

    val effectiveSurfaceColor = when {
        design.backdropStyle == BackdropStyle.LIQUID_TURQUOISE ->
            MaterialTheme.colorScheme.surfaceBright.copy(alpha = design.surfaceOverlayAlpha)
        design.surfaceOverlayAlpha < 1f ->
            containerColor.copy(alpha = design.surfaceOverlayAlpha)
        else -> containerColor
    }

    val outerModifier = modifier.let { base ->
        if (design.cardElevation > 0.dp) {
            base.shadow(
                elevation = design.cardElevation,
                shape = shape,
                ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
            )
        } else {
            base
        }
    }

    val borderStroke = when (design.backdropStyle) {
        BackdropStyle.YUNXIU_MIST -> BorderStroke(design.cardBorderWidth, ext.cardBorder.copy(alpha = 0.85f))
        BackdropStyle.XUANTIAN_COSMOS -> BorderStroke(
            design.cardBorderWidth,
            Brush.verticalGradient(
                listOf(
                    ext.goldAccent.copy(alpha = 0.34f),
                    ext.cardBorder.copy(alpha = 0.65f)
                )
            )
        )
        BackdropStyle.XUAN_PAPER -> BorderStroke(design.cardBorderWidth, ext.cardBorder)
        BackdropStyle.LIQUID_TURQUOISE -> BorderStroke(
            design.cardBorderWidth,
            Brush.verticalGradient(
                listOf(
                    Color.White.copy(alpha = 0.95f),
                    ext.cardBorder.copy(alpha = 0.72f)
                )
            )
        )
    }

    Surface(
        modifier = outerModifier
            .clip(shape)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
        shape = shape,
        color = effectiveSurfaceColor,
        border = borderStroke
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * 返回 Hero 主卡在当前主题下的前景色组（确保深玉青 / 琉璃蓝 / 玄墨 / 宣纸均具备高对比度）。
 */
data class HeroPalette(
    val onHero: Color,
    val onHeroMuted: Color,
    val divider: Color,
    val pillBg: Color
)

@Composable
fun rememberTuanJiHeroPalette(vivid: Boolean): HeroPalette {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    if (!vivid) {
        return HeroPalette(
            onHero = MaterialTheme.colorScheme.onSurface,
            onHeroMuted = MaterialTheme.colorScheme.onSurfaceVariant,
            divider = ext.cardBorder.copy(alpha = 0.65f),
            pillBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        )
    }
    return when (design.backdropStyle) {
        BackdropStyle.YUNXIU_MIST, BackdropStyle.LIQUID_TURQUOISE -> HeroPalette(
            onHero = design.heroOnPrimary,
            onHeroMuted = design.heroOnSecondary,
            divider = Color.White.copy(alpha = 0.22f),
            pillBg = Color.Black.copy(alpha = 0.12f)
        )
        BackdropStyle.XUANTIAN_COSMOS -> HeroPalette(
            onHero = design.heroOnPrimary,
            onHeroMuted = design.heroOnSecondary,
            divider = ext.goldAccent.copy(alpha = 0.26f),
            pillBg = Color.White.copy(alpha = 0.08f)
        )
        BackdropStyle.XUAN_PAPER -> HeroPalette(
            onHero = design.heroOnPrimary,
            onHeroMuted = design.heroOnSecondary,
            divider = ext.cardBorder,
            pillBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
        )
    }
}

/**
 * 顶部核心数据 Hero 卡片（v5/v6 四套独立主卡形制）：
 * - 云岫玉露（vivid）：深玉青渐变实色卡 + 极淡同心玉环 + 白色金融数字
 * - 玄天星象（vivid）：深玄黑曜底 + 1dp 鎏金星轨边
 * - 素笺道卷（vivid）：暖宣纸底 + 1.5dp 松烟墨框（零投影）
 * - 青碧琉璃（vivid）：冰青→晴蓝流体渐变实色卡 + 顶部白光边 + 白色金融数字
 */
@Composable
fun TuanJiHeroCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    @Suppress("UNUSED_PARAMETER") showSeal: Boolean = false,
    vivid: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val shape = RoundedCornerShape(design.heroCorner)

    val heroGradient = listOfNotNull(
        design.heroGradientStart,
        design.heroGradientMid,
        design.heroGradientEnd
    )

    val bgModifier = when (design.backdropStyle) {
        BackdropStyle.YUNXIU_MIST -> if (vivid) {
            Modifier
                .shadow(
                    elevation = 7.dp,
                    shape = shape,
                    ambientColor = design.heroShadowColor.copy(alpha = 0.26f),
                    spotColor = design.heroShadowColor.copy(alpha = 0.26f)
                )
                .clip(shape)
                .background(Brush.linearGradient(heroGradient))
                .border(design.cardBorderWidth, Color.White.copy(alpha = 0.16f), shape)
        } else {
            Modifier
                .shadow(
                    elevation = 5.dp,
                    shape = shape,
                    ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)
                )
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.95f),
                            ext.softHighlight.copy(alpha = 0.92f)
                        )
                    )
                )
                .border(
                    design.cardBorderWidth,
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                            ext.goldAccent.copy(alpha = 0.30f)
                        )
                    ),
                    shape
                )
        }

        BackdropStyle.XUANTIAN_COSMOS -> Modifier
            .clip(shape)
            .background(Brush.linearGradient(heroGradient))
            .border(
                design.cardBorderWidth,
                Brush.linearGradient(
                    listOf(
                        ext.goldAccent.copy(alpha = if (vivid) 0.52f else 0.45f),
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                    )
                ),
                shape
            )

        BackdropStyle.XUAN_PAPER -> Modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = if (vivid) 1.2.dp else 1.dp,
                color = if (vivid) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else ext.cardBorder,
                shape = shape
            )

        BackdropStyle.LIQUID_TURQUOISE -> if (vivid) {
            Modifier
                .shadow(
                    elevation = 7.dp,
                    shape = shape,
                    ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
                    spotColor = ext.goldAccent.copy(alpha = 0.24f)
                )
                .clip(shape)
                .background(Brush.linearGradient(heroGradient))
                .border(
                    1.2.dp,
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.14f))),
                    shape
                )
        } else {
            Modifier
                .shadow(
                    elevation = 6.dp,
                    shape = shape,
                    ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    spotColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                )
                .clip(shape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceBright.copy(alpha = 0.96f),
                            (design.heroSoftEndColor ?: ext.softHighlight).copy(alpha = 0.94f)
                        )
                    )
                )
                .border(
                    1.2.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = 0.95f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)
                        )
                    ),
                    shape
                )
        }
    }

    Box(modifier = modifier.fillMaxWidth().then(bgModifier)) {
        val ringColor = design.heroRingColor
        if (vivid && ringColor != null) {
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val center = Offset(size.width * 0.88f, size.height * 0.26f)
                        val r1 = size.height * 0.62f
                        val r2 = size.height * 0.92f
                        val stroke = Stroke(width = 1.dp.toPx())
                        onDrawBehind {
                            drawCircle(ringColor, radius = r1, center = center, style = stroke)
                            drawCircle(ringColor.copy(alpha = 0.05f), radius = r2, center = center, style = stroke)
                        }
                    }
            )
        } else if (design.backdropStyle == BackdropStyle.XUAN_PAPER && vivid) {
            val innerColor = ext.cardBorder.copy(alpha = 0.85f)
            val sealAccent = ext.sealRed.copy(alpha = 0.72f)
            val innerCorner = (design.heroCorner - 3.dp).coerceAtLeast(4.dp)
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val inset = 4.dp.toPx()
                        val stroke = Stroke(width = 0.65.dp.toPx())
                        val r = androidx.compose.ui.geometry.CornerRadius(innerCorner.toPx(), innerCorner.toPx())
                        val topTickW = 24.dp.toPx()
                        onDrawBehind {
                            drawRoundRect(
                                color = innerColor,
                                topLeft = Offset(inset, inset),
                                size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                                cornerRadius = r,
                                style = stroke
                            )
                            drawLine(
                                color = sealAccent,
                                start = Offset((size.width - topTickW) / 2f, inset),
                                end = Offset((size.width + topTickW) / 2f, inset),
                                strokeWidth = 1.8.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                        }
                    }
            )
        } else if (design.backdropStyle == BackdropStyle.XUAN_PAPER && !vivid) {
            val ruleColor = ext.cardBorder.copy(alpha = 0.7f)
            val accentColor = ext.sealRed.copy(alpha = 0.45f)
            Spacer(
                modifier = Modifier
                    .matchParentSize()
                    .drawWithCache {
                        val inset = 4.dp.toPx()
                        val stroke = 0.7.dp.toPx()
                        val topAccentW = 28.dp.toPx()
                        onDrawBehind {
                            drawLine(
                                accentColor,
                                Offset((size.width - topAccentW) / 2f, inset),
                                Offset((size.width + topAccentW) / 2f, inset),
                                strokeWidth = 1.5.dp.toPx(),
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                ruleColor,
                                Offset(inset, size.height - inset),
                                Offset(size.width - inset, size.height - inset),
                                strokeWidth = stroke
                            )
                        }
                    }
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * 统一开关样式：未选中态保证与背景至少 3:1 可辨。
 */
@Composable
fun TuanJiSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val checkedTrack = if (design.backdropStyle == BackdropStyle.XUAN_PAPER) {
        ext.sealRed
    } else {
        MaterialTheme.colorScheme.primary
    }
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = checkedTrack,
            checkedBorderColor = checkedTrack,
            uncheckedThumbColor = if (design.isDark) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.surfaceBright,
            uncheckedTrackColor = if (design.isDark) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.surfaceDim,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = if (design.isDark) 0.58f else 0.48f),
            disabledUncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
            disabledUncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            disabledUncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
        )
    )
}

/** 测试可覆盖系统“移除动画 / Reduce Motion”开关。 */
val LocalReduceMotion = staticCompositionLocalOf<Boolean?> { null }

/**
 * 读取系统“移除动画 / 减弱动态效果”状态；恢复前台时自动同步最新系统设置。
 */
@Composable
fun rememberReduceMotion(): Boolean {
    LocalReduceMotion.current?.let { return it }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    fun readSystemReduceMotion(): Boolean = runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale == 0f || !ValueAnimator.areAnimatorsEnabled()
    }.getOrDefault(false)
    var reduced by remember(context) { mutableStateOf(readSystemReduceMotion()) }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reduced = readSystemReduceMotion()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return reduced
}

/**
 * 同步全屏 Dialog 窗口的状态栏/导航栏图标明暗色。
 */
@Composable
fun SyncDialogSystemBars() {
    val isDark = LocalTuanJiDesign.current.isDark
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }
}

/**
 * 四主题统一弹窗容器：沿用主题 dialogCorner、surfaceContainerHigh 浮层底与主题细边，消除默认紫色泄漏。
 */
@Composable
fun TuanJiAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    properties: DialogProperties = DialogProperties()
) {
    val design = LocalTuanJiDesign.current
    val inheritedDensity = LocalDensity.current
    val shape = RoundedCornerShape(design.dialogCorner)
    val screenWidth = with(inheritedDensity) { LocalWindowInfo.current.containerSize.width.toDp() }
    val limit = dialogWidthLimit(screenWidth)
    val dialogModifier = modifier.widthIn(min = minOf(280.dp, limit), max = limit)
    val themedModifier = design.dialogBorderColor?.let { borderColor ->
        dialogModifier.border(design.cardBorderWidth, borderColor, shape)
    } ?: dialogModifier
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = { CompositionLocalProvider(LocalDensity provides inheritedDensity) { confirmButton() } },
        modifier = themedModifier,
        dismissButton = dismissButton?.let { btn -> { CompositionLocalProvider(LocalDensity provides inheritedDensity) { btn() } } },
        icon = icon?.let { ic -> { CompositionLocalProvider(LocalDensity provides inheritedDensity) { ic() } } },
        title = title?.let { t -> { CompositionLocalProvider(LocalDensity provides inheritedDensity) { t() } } },
        text = text?.let { body -> { CompositionLocalProvider(LocalDensity provides inheritedDensity) { body() } } },
        shape = shape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        iconContentColor = MaterialTheme.colorScheme.primary,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 0.dp,
        properties = properties
    )
}

/**
 * 四主题统一进度条：方角平头/圆角由主题令牌驱动；始终关闭末端圆点。
 * 浅色三主题默认轨道取 outline 以清晰区分页面背景，暗色主题取 outlineVariant。
 */
@Composable
fun TuanJiProgressBar(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = defaultTuanJiProgressTrackColor(),
    height: Dp = 5.dp
) {
    val design = LocalTuanJiDesign.current
    val corner = design.progressCorner
    val cap = if (design.progressSquareCap) StrokeCap.Butt else StrokeCap.Round
    LinearProgressIndicator(
        progress = { progress().coerceIn(0f, 1f) },
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(corner)),
        color = progressInk(color, MaterialTheme.colorScheme),
        trackColor = trackColor,
        strokeCap = cap,
        gapSize = 4.dp,
        drawStopIndicator = {}
    )
}

@Composable
internal fun defaultTuanJiProgressTrackColor(): Color {
    return progressTrack(MaterialTheme.colorScheme, LocalTuanJiDesign.current.isDark)
}

internal fun progressTrack(colors: ColorScheme, isDark: Boolean): Color =
    if (isDark) colors.outlineVariant else colors.outline

internal fun progressTrack(colors: ColorScheme, theme: AppThemeId): Color =
    progressTrack(colors, theme.isDark)

/** 自定义分类色可能与卡底同色。只替换无法辨识的图形，保留原始分类数据。 */
internal fun progressInk(color: Color, colors: ColorScheme): Color {
    val ink = color.luminance()
    val background = if (colors.surface.luminance() < 0.5f) {
        colors.surfaceContainerHighest.luminance()
    } else {
        minOf(colors.surfaceVariant.luminance(), colors.surfaceContainerHighest.luminance())
    }
    val contrast = (maxOf(ink, background) + 0.05f) / (minOf(ink, background) + 0.05f)
    return if (color.alpha == 1f && contrast >= 3f) color else colors.primary
}

internal fun dialogWidthLimit(width: Dp): Dp =
    when {
        width <= 0.dp -> 560.dp // 首帧窗口尚未测量，由父约束决定实际可用宽度。
        width >= 600.dp -> minOf(560.dp, width * 0.7f)
        else -> minOf(width, 560.dp)
    }

/**
 * 四主题统一底部轻提示条，使用各主题反色角色并遵循主题阴影层级（素笺/玄天零阴影，云岫/青碧轻影）。
 */
@Composable
fun TuanJiSnackbarHost(
    hostState: SnackbarHostState,
    modifier: Modifier = Modifier
) {
    val design = LocalTuanJiDesign.current
    val shape = RoundedCornerShape(design.chipCorner)
    val elevation = if (design.cardElevation == 0.dp) 0.dp else 4.dp
    val border = design.snackbarBorderColor?.let { BorderStroke(design.cardBorderWidth, it) }
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        val hasTrailing = data.visuals.actionLabel != null || data.visuals.withDismissAction
        Surface(
            modifier = Modifier
                .padding(12.dp)
                .fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.inverseSurface,
            contentColor = MaterialTheme.colorScheme.inverseOnSurface,
            border = border,
            shadowElevation = elevation
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = if (hasTrailing) 6.dp else 16.dp, top = 6.dp, bottom = 6.dp)
                    .heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = data.visuals.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.inverseOnSurface,
                    modifier = Modifier.weight(1f)
                )
                data.visuals.actionLabel?.let { label ->
                    Spacer(Modifier.width(4.dp))
                    TextButton(
                        onClick = { data.performAction() },
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = label,
                            color = MaterialTheme.colorScheme.inversePrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (data.visuals.withDismissAction) {
                    IconButton(
                        onClick = { data.dismiss() },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "关闭提示",
                            tint = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 统一的二次确认弹窗（仅用于不可逆删除/清空/明文导出等高风险确认）。
 */
@Composable
fun TuanJiConfirmDialog(
    title: String,
    message: String,
    confirmText: String = "确认删除",
    isDestructive: Boolean = true,
    dismissOnConfirm: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    TuanJiAlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnClickOutside = !isDestructive,
            dismissOnBackPress = !isDestructive
        ),
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = { Text(message, Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm()
                    if (dismissOnConfirm) onDismiss()
                },
                shape = RoundedCornerShape(design.buttonCorner),
                modifier = Modifier.heightIn(min = 50.dp),
                colors = if (isDestructive) {
                    ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                } else {
                    ButtonDefaults.buttonColors()
                }
            ) {
                Text(confirmText, maxLines = 1, softWrap = false)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 50.dp)
            ) { Text("取消") }
        }
    )
}

/**
 * 快捷日期选择行：今天 / 昨天 / 前天 + 日历选择。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TuanJiDateSelectorRow(
    selectedMillis: Long,
    onDateMillisChanged: (Long) -> Unit,
    label: String = "日期",
    modifier: Modifier = Modifier
) {
    var showCalendar by remember { mutableStateOf(false) }
    val today by LocalToday.current
    val selectedDate = FormatUtils.toLocalDate(selectedMillis)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Surface(
                shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(LocalTuanJiDesign.current.chipCorner))
                    .clickable { showCalendar = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.CalendarMonth,
                        contentDescription = "选择日期",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        FormatUtils.formatFullDate(selectedMillis),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val presets = listOf(
                "今天" to today,
                "昨天" to today.minusDays(1),
                "前天" to today.minusDays(2)
            )
            presets.forEach { (title, date) ->
                item(key = title) {
                    TuanJiFilterChip(
                        selected = selectedDate == date,
                        onClick = {
                            onDateMillisChanged(FormatUtils.localDateToMillisKeepingTime(date, selectedMillis))
                        },
                        label = { Text(title, maxLines = 1, softWrap = false) }
                    )
                }
            }
            item(key = "custom") {
                TuanJiFilterChip(
                    selected = selectedDate != today && selectedDate != today.minusDays(1) && selectedDate != today.minusDays(2),
                    onClick = { showCalendar = true },
                    label = { Text("选日期", maxLines = 1, softWrap = false) }
                )
            }
        }
    }

    if (showCalendar) {
        val initialUtcMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)
        DatePickerDialog(
            onDismissRequest = { showCalendar = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { utcMillis ->
                            val pickedDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
                            onDateMillisChanged(FormatUtils.localDateToMillisKeepingTime(pickedDate, selectedMillis))
                        }
                        showCalendar = false
                    }
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showCalendar = false }) { Text("取消") }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

/** 分类、账户及用户配色的 ARGB 数据入口。 */
internal fun categoryColor(colorHex: Long): Color = Color(colorHex)

@Composable
fun TuanJiFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(design.chipCorner)
    val bgColor = when {
        selected -> colors.primary
        design.backdropStyle == BackdropStyle.LIQUID_TURQUOISE -> colors.surfaceBright.copy(alpha = 0.88f)
        else -> colors.surfaceVariant.copy(alpha = 0.55f)
    }
    val fgColor = if (selected) colors.onPrimary else colors.onSurface
    val border = if (selected) {
        BorderStroke(design.cardBorderWidth, colors.primary)
    } else {
        BorderStroke(0.8.dp, ext.cardBorder.copy(alpha = 0.85f))
    }
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(shape)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = shape,
            color = bgColor,
            contentColor = fgColor,
            border = border
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                leadingIcon?.invoke()
                CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides fgColor) {
                    androidx.compose.material3.ProvideTextStyle(
                        MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    ) {
                        label()
                    }
                }
            }
        }
    }
}

/**
 * iOS 化 × 四主题适配的分段控制器：
 * 外层保证 ≥48dp 触控热区，内层保持精致 38dp 视觉高度，选中滑块随四主题切换材质。
 */
@Composable
fun <T> TuanJiSegmentedControl(
    options: List<T>,
    selectedOption: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    fillWidth: Boolean = false
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val colors = MaterialTheme.colorScheme
    val outerCorner = design.chipCorner
    val innerCorner = (outerCorner - 2.dp).coerceAtLeast(4.dp)
    val outerShape = RoundedCornerShape(outerCorner)
    val innerShape = RoundedCornerShape(innerCorner)

    val trackBg = when (design.backdropStyle) {
        BackdropStyle.XUANTIAN_COSMOS -> colors.surfaceContainerLow
        BackdropStyle.LIQUID_TURQUOISE -> colors.surfaceVariant.copy(alpha = 0.62f)
        BackdropStyle.XUAN_PAPER -> colors.surfaceVariant.copy(alpha = 0.80f)
        BackdropStyle.YUNXIU_MIST -> colors.surfaceVariant.copy(alpha = 0.72f)
    }
    val trackBorder = BorderStroke(
        width = 0.7.dp,
        color = if (design.backdropStyle == BackdropStyle.XUANTIAN_COSMOS) {
            ext.cardBorder.copy(alpha = 0.75f)
        } else {
            ext.cardBorder.copy(alpha = 0.68f)
        }
    )

    Box(
        modifier = modifier.heightIn(min = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = outerShape,
            color = trackBg,
            border = trackBorder,
            modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier
        ) {
            Row(
                modifier = (if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                options.forEach { option ->
                    val picked = option == selectedOption
                    val thumbBg = when {
                        !picked -> Color.Transparent
                        design.backdropStyle == BackdropStyle.XUANTIAN_COSMOS -> colors.surfaceContainerHighest
                        design.backdropStyle == BackdropStyle.LIQUID_TURQUOISE -> Color.White.copy(alpha = 0.96f)
                        design.backdropStyle == BackdropStyle.XUAN_PAPER -> colors.surfaceBright
                        else -> colors.surfaceBright
                    }
                    val thumbBorder = when {
                        !picked -> null
                        design.backdropStyle == BackdropStyle.XUANTIAN_COSMOS -> BorderStroke(0.9.dp, ext.goldAccent.copy(alpha = 0.52f))
                        design.backdropStyle == BackdropStyle.XUAN_PAPER -> BorderStroke(1.dp, colors.primary.copy(alpha = 0.72f))
                        design.backdropStyle == BackdropStyle.LIQUID_TURQUOISE -> BorderStroke(0.8.dp, Color.White)
                        else -> BorderStroke(0.6.dp, ext.cardBorder.copy(alpha = 0.75f))
                    }
                    val thumbElevation = when {
                        !picked -> 0.dp
                        design.cardElevation == 0.dp -> 0.dp
                        design.backdropStyle == BackdropStyle.LIQUID_TURQUOISE -> 3.dp
                        else -> 2.dp
                    }
                    val textColor = when {
                        !picked -> colors.onSurfaceVariant
                        design.backdropStyle == BackdropStyle.XUANTIAN_COSMOS -> ext.goldAccent
                        design.backdropStyle == BackdropStyle.XUAN_PAPER -> ext.sealRed
                        else -> colors.primary
                    }
                    val itemModifier = (if (fillWidth) Modifier.weight(1f) else Modifier.widthIn(min = 52.dp))
                        .heightIn(min = 38.dp)
                        .let { base ->
                            if (thumbElevation > 0.dp) {
                                base.shadow(
                                    elevation = thumbElevation,
                                    shape = innerShape,
                                    ambientColor = colors.primary.copy(alpha = 0.14f),
                                    spotColor = colors.primary.copy(alpha = 0.14f)
                                )
                            } else base
                        }
                        .clip(innerShape)
                        .selectable(picked, role = Role.Tab) { onSelect(option) }

                    Surface(
                        shape = innerShape,
                        color = thumbBg,
                        border = thumbBorder,
                        modifier = itemModifier
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label(option),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                color = textColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * iOS 风格柔底搜索条：替代生硬硬描边空框，随四主题圆角与材质自然融合。
 */
@Composable
fun TuanJiSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(design.buttonCorner)
    val bg = when (design.backdropStyle) {
        BackdropStyle.LIQUID_TURQUOISE -> colors.surfaceBright.copy(alpha = 0.88f)
        BackdropStyle.XUANTIAN_COSMOS -> colors.surfaceContainerHigh
        BackdropStyle.XUAN_PAPER -> colors.surface
        BackdropStyle.YUNXIU_MIST -> colors.surface.copy(alpha = 0.92f)
    }
    Surface(
        shape = shape,
        color = bg,
        border = BorderStroke(0.8.dp, ext.cardBorder.copy(alpha = 0.85f)),
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                    cursorBrush = SolidColor(colors.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChange("") }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "清除搜索",
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
