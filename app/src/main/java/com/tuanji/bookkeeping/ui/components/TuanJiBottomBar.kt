package com.tuanji.bookkeeping.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.tuanji.bookkeeping.R
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.NavBarStyle
import com.tuanji.bookkeeping.ui.theme.rememberReduceMotion
import kotlin.math.cos
import kotlin.math.sin

data class NavDestination(
    val label: String,
    val icon: ImageVector
)

/**
 * v5 中轴对称 5 栏底部导航（账单 · 统计 · 【纯图案中轴智记】 · 资产 · 我的），
 * 四套主题各自拥有独立的底栏结构、选中态标记与动态中轴键（点按入智记，长按呼出离线语音）：
 * 1. 云岫玉露：青铜方孔钱 + 双层四段反向旋转细玉弧（按住加速）+ 浅玉底托选中态
 * 2. 玄天星象：双轨浑天星仪（按住涟漪光晕）+ 鎏金星轨选中态（无多余星点）
 * 3. 素笺道卷：白玉方玺（右下补金 + 朱砂印底，按住微抬）+ 朱砂方框笔触选中态
 * 4. 青碧琉璃：琉璃云纹玉璧（按住聚光）+ 磨砂胶囊底栏与底部折射流光条
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TuanJiThemeBottomBar(
    destinations: List<NavDestination>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    onCenterVoiceTrigger: (Boolean) -> Unit,
    onCancelVoice: () -> Unit,
    onAxisBoundsChanged: (Rect) -> Unit = {},
    onBarBoundsChanged: (Rect) -> Unit = {}
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val centerIndex = destinations.size / 2

    when (design.navBarStyle) {
        NavBarStyle.JADE_ORB_AXIS -> {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        ext.cardBorder,
                                        ext.goldAccent.copy(alpha = 0.45f),
                                        ext.cardBorder,
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    SymmetricalAxisRow(
                        destinations = destinations,
                        selectedIndex = selectedIndex,
                        centerIndex = centerIndex,
                        navBarStyle = design.navBarStyle,
                        onSelect = onSelect,
                        onCenterVoiceTrigger = onCenterVoiceTrigger,
                        onCancelVoice = onCancelVoice,
                        onAxisBoundsChanged = onAxisBoundsChanged,
                        onBarBoundsChanged = onBarBoundsChanged
                    )
                }
            }
        }

        NavBarStyle.FULL_MOON_AXIS -> {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        Color.Transparent,
                                        ext.goldAccent.copy(alpha = 0.28f),
                                        ext.goldAccent.copy(alpha = 0.72f),
                                        ext.goldAccent.copy(alpha = 0.28f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    SymmetricalAxisRow(
                        destinations = destinations,
                        selectedIndex = selectedIndex,
                        centerIndex = centerIndex,
                        navBarStyle = design.navBarStyle,
                        onSelect = onSelect,
                        onCenterVoiceTrigger = onCenterVoiceTrigger,
                        onCancelVoice = onCancelVoice,
                        onAxisBoundsChanged = onAxisBoundsChanged,
                        onBarBoundsChanged = onBarBoundsChanged
                    )
                }
            }
        }

        NavBarStyle.SCHOLAR_SEAL_AXIS -> {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(thickness = 1.dp, color = ext.cardBorder)
                    SymmetricalAxisRow(
                        destinations = destinations,
                        selectedIndex = selectedIndex,
                        centerIndex = centerIndex,
                        navBarStyle = design.navBarStyle,
                        onSelect = onSelect,
                        onCenterVoiceTrigger = onCenterVoiceTrigger,
                        onCancelVoice = onCancelVoice,
                        onAxisBoundsChanged = onAxisBoundsChanged,
                        onBarBoundsChanged = onBarBoundsChanged
                    )
                }
            }
        }

        NavBarStyle.LIQUID_CAPSULE_AXIS -> {
            val glowFraction by animateFloatAsState(
                targetValue = (selectedIndex + 0.5f) / destinations.size.coerceAtLeast(1),
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f),
                label = "glass_glow_pos"
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Transparent)
                    .navigationBarsPadding()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                    border = BorderStroke(
                        LocalTuanJiDesign.current.cardBorderWidth,
                        Brush.verticalGradient(
                            listOf(MaterialTheme.colorScheme.surface, ext.cardBorder.copy(alpha = 0.88f))
                        )
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(
                            elevation = design.cardElevation,
                            shape = RoundedCornerShape(28.dp),
                            ambientColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                            spotColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.22f)
                        )
                ) {
                    Column {
                        SymmetricalAxisRow(
                            destinations = destinations,
                            selectedIndex = selectedIndex,
                            centerIndex = centerIndex,
                            navBarStyle = design.navBarStyle,
                            onSelect = onSelect,
                            onCenterVoiceTrigger = onCenterVoiceTrigger,
                            onCancelVoice = onCancelVoice,
                            onAxisBoundsChanged = onAxisBoundsChanged,
                            onBarBoundsChanged = onBarBoundsChanged
                        )
                        // 青碧琉璃底缘折射流光条：跨中轴平滑滑动
                        val glowColor = MaterialTheme.colorScheme.primary
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .padding(horizontal = 12.dp)
                        ) {
                            val cx = size.width * glowFraction
                            val barW = size.width / destinations.size.coerceAtLeast(1) * 0.55f
                            drawRoundRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        glowColor,
                                        ext.goldAccent,
                                        Color.Transparent
                                    ),
                                    startX = (cx - barW).coerceAtLeast(0f),
                                    endX = (cx + barW).coerceAtMost(size.width)
                                ),
                                topLeft = Offset((cx - barW).coerceAtLeast(0f), 0f),
                                size = Size((barW * 2f).coerceAtMost(size.width), size.height),
                                cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SymmetricalAxisRow(
    destinations: List<NavDestination>,
    selectedIndex: Int,
    centerIndex: Int,
    navBarStyle: NavBarStyle,
    onSelect: (Int) -> Unit,
    onCenterVoiceTrigger: (Boolean) -> Unit,
    onCancelVoice: () -> Unit,
    onAxisBoundsChanged: (Rect) -> Unit = {},
    onBarBoundsChanged: (Rect) -> Unit = {}
) {
    val ext = LocalTuanJiColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) onBarBoundsChanged(coords.boundsInRoot())
            }
            .padding(horizontal = 6.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically
    ) {
        destinations.forEachIndexed { idx, dest ->
            val isSelected = idx == selectedIndex
            val isCenter = idx == centerIndex

            if (isCenter) {
                ChatAxisButton(
                    isSelected = isSelected,
                    navBarStyle = navBarStyle,
                    modifier = Modifier
                        .weight(1.18f)
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) onAxisBoundsChanged(coords.boundsInRoot())
                        },
                    onClick = { onSelect(idx) },
                    onHold = onCenterVoiceTrigger,
                    onCancel = onCancelVoice
                )
            } else {
                val itemCorner = when (navBarStyle) {
                    NavBarStyle.SCHOLAR_SEAL_AXIS -> 4.dp
                    NavBarStyle.LIQUID_CAPSULE_AXIS -> 18.dp
                    NavBarStyle.FULL_MOON_AXIS -> 10.dp
                    NavBarStyle.JADE_ORB_AXIS -> 14.dp
                }
                val itemShape = RoundedCornerShape(itemCorner)
                val selectedTint = when (navBarStyle) {
                    NavBarStyle.SCHOLAR_SEAL_AXIS -> ext.sealRed
                    NavBarStyle.FULL_MOON_AXIS -> ext.goldAccent
                    else -> MaterialTheme.colorScheme.primary
                }
                val selectedBg = when {
                    !isSelected -> Color.Transparent
                    navBarStyle == NavBarStyle.JADE_ORB_AXIS -> ext.softHighlight
                    navBarStyle == NavBarStyle.FULL_MOON_AXIS -> ext.goldAccent.copy(alpha = 0.10f)
                    navBarStyle == NavBarStyle.SCHOLAR_SEAL_AXIS -> ext.sealRed.copy(alpha = 0.08f)
                    navBarStyle == NavBarStyle.LIQUID_CAPSULE_AXIS -> MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                    else -> Color.Transparent
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(itemShape)
                        .background(selectedBg)
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                        }
                        .clickable { onSelect(idx) }
                        .padding(vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (navBarStyle == NavBarStyle.SCHOLAR_SEAL_AXIS && isSelected) {
                        Box(
                            modifier = Modifier
                                .width(18.dp)
                                .height(2.dp)
                                .background(ext.sealRed)
                        )
                        Spacer(Modifier.height(2.dp))
                    } else if (navBarStyle == NavBarStyle.FULL_MOON_AXIS && isSelected) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height(1.5.dp)
                                .clip(CircleShape)
                                .background(ext.goldAccent)
                        )
                        Spacer(Modifier.height(2.dp))
                    }
                    Icon(
                        imageVector = dest.icon,
                        contentDescription = null,
                        tint = if (isSelected) selectedTint else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = dest.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSelected) selectedTint else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** 横竖屏共用手势。松手、手势取消或导航栏离开组合都会结束本次长按。 */
@Composable
internal fun ChatAxisButton(
    isSelected: Boolean,
    navBarStyle: NavBarStyle,
    modifier: Modifier,
    onClick: () -> Unit,
    onHold: (Boolean) -> Unit,
    onCancel: () -> Unit = { onHold(false) }
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val currentHold by rememberUpdatedState(onHold)
    val cancelHold by rememberUpdatedState(onCancel)
    val haptic = LocalHapticFeedback.current
    CenterAxisDestination(
        isSelected = isSelected,
        isPressed = pressed,
        navBarStyle = navBarStyle,
        modifier = modifier
            .semantics(mergeDescendants = true) {
                selected = isSelected
                contentDescription = "智记"
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .pointerInput(Unit) {
                // 轻点交给外层 clickable，长按直接跟踪手指。切页重组不重启手势。
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val hold = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                    var discard = false
                    try {
                        currentHold(true)
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        while (true) {
                            val changes = awaitPointerEvent().changes
                            val finger = changes.firstOrNull { it.id == hold.id } ?: break
                            changes.forEach { it.consume() }
                            discard = down.position.y - finger.position.y >= 56.dp.toPx()
                            if (discard || !finger.pressed) break
                        }
                    } finally {
                        if (discard) cancelHold() else currentHold(false)
                    }
                }
            }
    )
}

/** 仅在未开启系统「移除动画」且当前主题中轴需要旋转（云岫/玄天）时启动无限旋转动画。 */
internal fun shouldAnimateCenterAxis(reduceMotion: Boolean, navBarStyle: NavBarStyle): Boolean =
    !reduceMotion && (navBarStyle == NavBarStyle.JADE_ORB_AXIS || navBarStyle == NavBarStyle.FULL_MOON_AXIS)

/**
 * 纯图案中轴按键（不显示文字标签，不加按压三条竖线；无障碍读屏保留「智记」）。
 */
@Composable
internal fun CenterAxisDestination(
    isSelected: Boolean,
    isPressed: Boolean,
    navBarStyle: NavBarStyle,
    modifier: Modifier = Modifier
) {
    val reduceMotion = rememberReduceMotion()
    val animateAxis = shouldAnimateCenterAxis(reduceMotion, navBarStyle)
    // 尊重系统「移除动画」，并按当前主题按需启动旋转过渡，避免素笺/青碧空跑无限动画
    val jadeOuterAngle: State<Float>
    val jadeInnerAngle: State<Float>
    val astroSpinCw: State<Float>
    val astroSpinCcw: State<Float>
    if (animateAxis && navBarStyle == NavBarStyle.JADE_ORB_AXIS) {
        val infinite = rememberInfiniteTransition(label = "center_axis_jade")
        jadeOuterAngle = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 23_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "jade_outer"
        )
        jadeInnerAngle = infinite.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 18_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "jade_inner"
        )
        astroSpinCw = remember { mutableFloatStateOf(0f) }
        astroSpinCcw = remember { mutableFloatStateOf(360f) }
    } else if (animateAxis && navBarStyle == NavBarStyle.FULL_MOON_AXIS) {
        val infinite = rememberInfiniteTransition(label = "center_axis_astro")
        jadeOuterAngle = remember { mutableFloatStateOf(0f) }
        jadeInnerAngle = remember { mutableFloatStateOf(360f) }
        astroSpinCw = infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 24_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "astro_spin_cw"
        )
        astroSpinCcw = infinite.animateFloat(
            initialValue = 360f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 32_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "astro_spin_ccw"
        )
    } else {
        jadeOuterAngle = remember { mutableFloatStateOf(0f) }
        jadeInnerAngle = remember { mutableFloatStateOf(360f) }
        astroSpinCw = remember { mutableFloatStateOf(0f) }
        astroSpinCcw = remember { mutableFloatStateOf(360f) }
    }
    val pressBoost by animateFloatAsState(
        targetValue = if (isPressed) 1f else 0f,
        animationSpec = tween(220),
        label = "press_boost"
    )
    val liftDp by animateDpAsState(
        targetValue = 0.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
        label = "seal_lift"
    )
    val scale by animateFloatAsState(
        targetValue = when {
            isPressed && navBarStyle == NavBarStyle.SCHOLAR_SEAL_AXIS -> 1.04f
            isPressed -> 0.94f
            isSelected -> 1.02f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 460f),
        label = "center_scale"
    )

    Box(
        modifier = modifier
            .testTag(if (animateAxis) "center-axis-animating" else "center-axis-static")
            .height(50.dp)
            .offset { IntOffset(0, liftDp.roundToPx()) }
            .scale(scale),
        contentAlignment = Alignment.Center
    ) {
        when (navBarStyle) {
            NavBarStyle.JADE_ORB_AXIS -> {
                // 云岫玉露：青铜方孔钱 + 双层四段玉弧（视觉尺度统一至 ~40dp，与两侧导航栏协调）
                Canvas(modifier = Modifier.size(44.dp)) {
                    val u = size.minDimension / 64f
                    val cx = 32f * u
                    val cy = 32f * u
                    val outerR = 29.55f * u
                    val innerR = 25.0f * u
                    val coinR = 20.6f * u
                    val angleOuter = jadeOuterAngle.value + pressBoost * 75f
                    val angleInner = jadeInnerAngle.value - pressBoost * 95f

                    val jadeBrush = Brush.linearGradient(
                        colors = listOf(Color(0xFF0C675A), Color(0xFF5BC5A4), Color(0xFF219178), Color(0xFF095747)),
                        start = Offset(0f, 0f),
                        end = Offset(size.width, size.height * 0.75f)
                    )
                    val celadonBrush = Brush.linearGradient(
                        colors = listOf(Color(0xFF227E6C), Color(0xFF8DDDBA), Color(0xFF288676)),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.9f, size.height * 0.25f)
                    )
                    val rimGoldBrush = Brush.linearGradient(
                        colors = listOf(Color(0xFFFFF1B0), Color(0xFFCB9147), Color(0xFFFFE6A0), Color(0xFF98602B), Color(0xFFE1AD5D)),
                        start = Offset(0f, 0f),
                        end = Offset(size.width * 0.65f, size.height)
                    )
                    val arcAlpha = if (isSelected) 1f else 0.74f

                    // 外层双玉弧 + 金珠端点（顺时针）
                    for (degOffset in listOf(0f, 180f)) {
                        val startA = angleOuter + degOffset - 152f
                        drawArc(
                            brush = jadeBrush,
                            startAngle = startA,
                            sweepAngle = 124f,
                            useCenter = false,
                            topLeft = Offset(cx - outerR, cy - outerR),
                            size = Size(outerR * 2f, outerR * 2f),
                            alpha = arcAlpha,
                            style = Stroke(width = 2.1f * u, cap = StrokeCap.Round)
                        )
                        val tipRad = Math.toRadians((startA + 124f).toDouble())
                        drawCircle(
                            brush = rimGoldBrush,
                            radius = 1.15f * u,
                            center = Offset(cx + cos(tipRad).toFloat() * outerR, cy + sin(tipRad).toFloat() * outerR),
                            alpha = arcAlpha
                        )
                    }

                    // 内层双青翠玉弧 + 金珠端点（逆时针）
                    for (degOffset in listOf(90f, 270f)) {
                        val startA = angleInner + degOffset - 148f
                        drawArc(
                            brush = celadonBrush,
                            startAngle = startA,
                            sweepAngle = 116f,
                            useCenter = false,
                            topLeft = Offset(cx - innerR, cy - innerR),
                            size = Size(innerR * 2f, innerR * 2f),
                            alpha = arcAlpha * 0.94f,
                            style = Stroke(width = 1.55f * u, cap = StrokeCap.Round)
                        )
                        val tipRad = Math.toRadians((startA + 116f).toDouble())
                        drawCircle(
                            brush = rimGoldBrush,
                            radius = 0.88f * u,
                            center = Offset(cx + cos(tipRad).toFloat() * innerR, cy + sin(tipRad).toFloat() * innerR),
                            alpha = arcAlpha * 0.94f
                        )
                    }

                    // 青铜币底影与古铜径向渐变主体
                    drawCircle(
                        color = Color(0xFF573E25).copy(alpha = 0.50f),
                        radius = coinR,
                        center = Offset(cx, cy + 1.05f * u)
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFFAE9055), Color(0xFF92713A), Color(0xFF705834), Color(0xFF41492E)),
                            center = Offset(cx - coinR * 0.28f, cy - coinR * 0.52f),
                            radius = coinR * 1.6f
                        ),
                        radius = coinR,
                        center = Offset(cx, cy)
                    )
                    // 有机铜绿包浆斑块
                    val patina1 = Path().apply {
                        moveTo(15f * u, 26f * u); lineTo(17f * u, 22f * u); lineTo(19f * u, 21f * u)
                        lineTo(18f * u, 24f * u); lineTo(23f * u, 23f * u); lineTo(21f * u, 26f * u)
                        lineTo(19f * u, 25f * u); lineTo(18f * u, 28f * u); close()
                    }
                    val patina2 = Path().apply {
                        moveTo(38f * u, 48f * u); lineTo(43f * u, 42f * u); lineTo(45f * u, 43f * u)
                        lineTo(41f * u, 47f * u); close()
                    }
                    val patina3 = Path().apply {
                        moveTo(41f * u, 17f * u); lineTo(46f * u, 21f * u); lineTo(45f * u, 25f * u)
                        lineTo(42f * u, 21f * u); lineTo(39f * u, 22f * u); close()
                    }
                    drawPath(patina1, color = Color(0xFF317566).copy(alpha = 0.78f))
                    drawPath(patina2, color = Color(0xFF317566).copy(alpha = 0.72f))
                    drawPath(patina3, color = Color(0xFF317566).copy(alpha = 0.60f))
                    drawCircle(Color(0xFF317566).copy(alpha = 0.68f), radius = 1.2f * u, center = Offset(23f * u, 29f * u))
                    drawCircle(Color(0xFF317566).copy(alpha = 0.62f), radius = 0.9f * u, center = Offset(45f * u, 40f * u))

                    // 外郭金缘与内暗线
                    drawCircle(
                        brush = rimGoldBrush,
                        radius = 19.7f * u,
                        center = Offset(cx, cy),
                        style = Stroke(width = 1.65f * u)
                    )
                    drawCircle(
                        color = Color(0xFF59432A).copy(alpha = 0.66f),
                        radius = 18.4f * u,
                        center = Offset(cx, cy),
                        style = Stroke(width = 0.8f * u)
                    )

                    // 居中立体金郭方孔（外金框 + 左上阴线 + 右下阳线高光）
                    drawRect(
                        brush = rimGoldBrush,
                        topLeft = Offset(25.9f * u, 25.9f * u),
                        size = Size(12.2f * u, 12.2f * u)
                    )
                    drawRect(
                        color = Color(0xFF544025),
                        topLeft = Offset(25.9f * u, 25.9f * u),
                        size = Size(12.2f * u, 12.2f * u),
                        style = Stroke(width = 0.65f * u)
                    )
                    drawRect(
                        color = Color(0xFFEFF6F3),
                        topLeft = Offset(27.3f * u, 27.3f * u),
                        size = Size(9.4f * u, 9.4f * u)
                    )
                    val innerShadow = Path().apply {
                        moveTo(27.4f * u, 36.4f * u); lineTo(27.4f * u, 27.4f * u); lineTo(36.6f * u, 27.4f * u)
                    }
                    drawPath(innerShadow, color = Color(0xFF483822), style = Stroke(width = 1.1f * u))
                    val innerLight = Path().apply {
                        moveTo(27.0f * u, 37.0f * u); lineTo(37.0f * u, 37.0f * u); lineTo(37.0f * u, 27.0f * u)
                    }
                    drawPath(innerLight, color = Color(0xFFFFDF96), style = Stroke(width = 0.7f * u))

                    // 四字正向铸文「開元通寶」（上開、下元、左寶、右通）
                    drawIntoCanvas { canvas ->
                        val textSizePx = 10.4f * u
                        val shadowPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                            color = 0xFF513D23.toInt()
                            textSize = textSizePx
                            textAlign = android.graphics.Paint.Align.CENTER
                            typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD)
                        }
                        val goldPaint = android.graphics.Paint(shadowPaint).apply {
                            color = 0xFFF3D697.toInt()
                        }
                        val chars = listOf(
                            Triple("開", 32.0f * u, 24.3f * u),
                            Triple("元", 32.0f * u, 48.2f * u),
                            Triple("寶", 19.7f * u, 35.6f * u),
                            Triple("通", 44.4f * u, 35.6f * u)
                        )
                        chars.forEach { (ch, tx, ty) ->
                            canvas.nativeCanvas.drawText(ch, tx + 0.35f * u, ty + 0.85f * u, shadowPaint)
                            canvas.nativeCanvas.drawText(ch, tx, ty, goldPaint)
                        }
                    }
                }
            }

            NavBarStyle.FULL_MOON_AXIS -> {
                // 玄天星象：黑曜金边浑天盘 + 12 刻线 + 双倾椭圆星轨 + 北极星芒（视觉尺度统一至 ~40dp）
                Canvas(modifier = Modifier.size(44.dp)) {
                    val u = size.minDimension / 50f
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val gold = Color(0xFFDFC080)
                    val moonCyan = Color(0xFF6DB8A6)
                    val rDial = 24.0f * u

                    if (pressBoost > 0.01f) {
                        drawCircle(
                            color = gold.copy(alpha = 0.45f * pressBoost),
                            radius = rDial + 3.5f * u * pressBoost,
                            center = Offset(cx, cy),
                            style = Stroke(width = 1.8f * u)
                        )
                    }
                    // 选中态外圈微金光晕
                    if (isSelected) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(gold.copy(alpha = 0.26f), Color.Transparent),
                                center = Offset(cx, cy),
                                radius = rDial + 3.5f * u
                            ),
                            radius = rDial + 3.5f * u,
                            center = Offset(cx, cy)
                        )
                    }

                    // 黑曜径向表盘底
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = if (isSelected) {
                                listOf(Color(0xFF243C44), Color(0xFF101E24), Color(0xFF071014))
                            } else {
                                listOf(Color(0xFF1B2E35), Color(0xFF0D191E), Color(0xFF071014))
                            },
                            center = Offset(cx - rDial * 0.32f, cy - rDial * 0.40f),
                            radius = rDial * 1.45f
                        ),
                        radius = rDial,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = gold.copy(alpha = if (isSelected) 0.96f else 0.46f),
                        radius = rDial,
                        center = Offset(cx, cy),
                        style = Stroke(width = if (isSelected) 1.5f * u else 1.2f * u)
                    )

                    // 12 根精细放射黄铜刻线（四正向更长更粗）
                    for (i in 0 until 12) {
                        val rad = Math.toRadians(i * 30.0)
                        val isCardinal = i % 3 == 0
                        val r1 = (if (isCardinal) 19.2f else 20.2f) * u
                        val r2 = 22.2f * u
                        drawLine(
                            color = gold.copy(alpha = if (isSelected) 0.86f else 0.46f),
                            start = Offset(cx + cos(rad).toFloat() * r1, cy + sin(rad).toFloat() * r1),
                            end = Offset(cx + cos(rad).toFloat() * r2, cy + sin(rad).toFloat() * r2),
                            strokeWidth = (if (isCardinal) 1.3f else 0.8f) * u,
                            cap = StrokeCap.Round
                        )
                    }

                    // 双倾椭圆浑天星轨 + 轨道行星亮珠（1:1 对齐 v7 原型 qh-astro-spin 24s 顺 / qh-astro-spin-rev 32s 逆）
                    val orbitRx = 15.6f * u
                    val orbitRy = 6.3f * u
                    rotate(degrees = 32f + astroSpinCw.value, pivot = Offset(cx, cy)) {
                        drawOval(
                            color = gold.copy(alpha = if (isSelected) 0.90f else 0.50f),
                            topLeft = Offset(cx - orbitRx, cy - orbitRy),
                            size = Size(orbitRx * 2f, orbitRy * 2f),
                            style = Stroke(width = 1.15f * u)
                        )
                        // 暖金行星珠
                        drawCircle(
                            color = Color(0xFFFFF3CE),
                            radius = 1.75f * u,
                            center = Offset(cx + orbitRx * 0.88f, cy + orbitRy * 0.45f)
                        )
                    }
                    rotate(degrees = -32f + astroSpinCcw.value, pivot = Offset(cx, cy)) {
                        drawOval(
                            color = gold.copy(alpha = if (isSelected) 0.64f else 0.34f),
                            topLeft = Offset(cx - orbitRx, cy - orbitRy),
                            size = Size(orbitRx * 2f, orbitRy * 2f),
                            style = Stroke(width = 1.0f * u)
                        )
                        // 月青行星珠
                        drawCircle(
                            color = moonCyan,
                            radius = 1.5f * u,
                            center = Offset(cx - orbitRx * 0.84f, cy + orbitRy * 0.50f)
                        )
                    }

                    // 中心切面四角北极星芒（Polaris Star）
                    val arm = 9.8f * u
                    val waist = 2.4f * u
                    val starPath = Path().apply {
                        moveTo(cx, cy - arm)
                        lineTo(cx + waist, cy - waist)
                        lineTo(cx + arm, cy)
                        lineTo(cx + waist, cy + waist)
                        lineTo(cx, cy + arm)
                        lineTo(cx - waist, cy + waist)
                        lineTo(cx - arm, cy)
                        lineTo(cx - waist, cy - waist)
                        close()
                    }
                    drawPath(
                        path = starPath,
                        color = if (isSelected) Color(0xFFFFF1C8) else gold
                    )
                    // 上方白金高光切面
                    val topFacet = Path().apply {
                        moveTo(cx, cy - arm)
                        lineTo(cx + waist, cy - waist)
                        lineTo(cx, cy)
                        lineTo(cx - waist, cy - waist)
                        close()
                    }
                    drawPath(path = topFacet, color = Color.White.copy(alpha = 0.72f))
                }
            }

            NavBarStyle.SCHOLAR_SEAL_AXIS -> {
                // 素笺道卷「悬印落章」：其他页面时玉玺右上→左下斜举悬空并投下柔和悬影；
                // 点进智记时「咚」地平正砸下，压实阴影并绽出朱砂方印（按住听写时顺势微抬蓄力）。
                val sealTilt by animateFloatAsState(
                    targetValue = when {
                        isPressed -> 20f
                        isSelected -> 0f
                        else -> 16f
                    },
                    animationSpec = spring(
                        dampingRatio = if (isSelected && !isPressed) 0.56f else 0.74f,
                        stiffness = if (isSelected && !isPressed) 540f else 380f
                    ),
                    label = "seal_tilt"
                )
                val sealHoverY by animateDpAsState(
                    targetValue = when {
                        isPressed -> (-5).dp
                        isSelected -> (-1).dp
                        else -> (-4.2).dp
                    },
                    animationSpec = spring(
                        dampingRatio = if (isSelected && !isPressed) 0.52f else 0.74f,
                        stiffness = if (isSelected && !isPressed) 580f else 380f
                    ),
                    label = "seal_hover_y"
                )
                val sealStampScale by animateFloatAsState(
                    targetValue = if (isSelected && !isPressed) 1.01f else 0.95f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
                    label = "seal_stamp_scale"
                )
                Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.matchParentSize()) {
                        val w = size.width
                        val h = size.height
                        if (isSelected && !isPressed) {
                            // 落章态：压实的底影 + 玉玺下缘外露的清晰朱砂印蜕（含白文篆书印框）
                            drawOval(
                                color = Color(0xFF47270C).copy(alpha = 0.20f),
                                topLeft = Offset(w * 0.14f, h * 0.85f),
                                size = Size(w * 0.72f, h * 0.11f)
                            )
                            val markPath = Path().apply {
                                moveTo(w * 0.18f, h * 0.80f)
                                lineTo(w * 0.84f, h * 0.81f)
                                lineTo(w * 0.76f, h * 0.97f)
                                lineTo(w * 0.11f, h * 0.96f)
                                close()
                            }
                            drawPath(markPath, color = Color(0xFFB52F1C).copy(alpha = 0.94f))
                            val insetMark = Path().apply {
                                moveTo(w * 0.23f, h * 0.832f)
                                lineTo(w * 0.77f, h * 0.842f)
                                lineTo(w * 0.71f, h * 0.938f)
                                lineTo(w * 0.17f, h * 0.928f)
                                close()
                            }
                            drawPath(insetMark, color = Color(0xFFFBEFD4).copy(alpha = 0.92f), style = Stroke(width = 0.95.dp.toPx()))
                            drawLine(
                                color = Color(0xFFFBEFD4).copy(alpha = 0.86f),
                                start = Offset(w * 0.48f, h * 0.84f),
                                end = Offset(w * 0.45f, h * 0.932f),
                                strokeWidth = 0.95.dp.toPx()
                            )
                        } else {
                            // 悬印态：略偏向左下的双层悬空投影，凸显玉玺斜举待落之势
                            drawOval(
                                color = Color(0xFF58330F).copy(alpha = if (isPressed) 0.12f else 0.16f),
                                topLeft = Offset(w * 0.10f, h * 0.80f),
                                size = Size(w * 0.72f, h * 0.16f)
                            )
                            drawOval(
                                color = Color(0xFF47270C).copy(alpha = if (isPressed) 0.18f else 0.28f),
                                topLeft = Offset(w * 0.18f, h * 0.83f),
                                size = Size(w * 0.54f, h * 0.11f)
                            )
                        }
                    }
                    Image(
                        painter = painterResource(R.drawable.qh_jade_seal),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(35.dp)
                            .graphicsLayer {
                                alpha = if (isSelected || isPressed) 1f else 0.92f
                                rotationZ = sealTilt
                                translationY = sealHoverY.toPx()
                                scaleX = sealStampScale
                                scaleY = sealStampScale
                            }
                    )
                }
            }

            NavBarStyle.LIQUID_CAPSULE_AXIS -> {
                // 中国传统琉璃中轴：琉璃云纹玉璧（呼应青铜方孔钱 / 浑天星仪 / 五龙玉玺东方器物谱系）
                LiuliCloudBiDiscIcon(
                    isSelected = isSelected,
                    isPressed = isPressed
                )
            }
        }
    }
}

/**
 * 青碧琉璃中轴 · 琉璃云纹玉璧：
 * 传统青碧窑变中空琉璃圆璧 + 如意卷云流光与细金弧 + 璧心明珠。
 */
@Composable
private fun LiuliCloudBiDiscIcon(
    isSelected: Boolean,
    isPressed: Boolean
) {
    Canvas(modifier = Modifier.size(44.dp)) {
        val u = size.minDimension / 56f
        val cx = 28f * u
        val cy = 28f * u
        val active = isSelected || isPressed

        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFF7BECE8).copy(alpha = if (active) 0.50f else 0.16f),
                    Color(0xFF1F8EC4).copy(alpha = 0f)
                ),
                center = Offset(cx, cy),
                radius = 26f * u
            ),
            radius = 26f * u,
            center = Offset(cx, cy)
        )

        val midR = 16.5f * u
        val ringW = 9.4f * u
        drawCircle(
            brush = Brush.sweepGradient(
                colors = listOf(
                    Color(0xFF0B6B82),
                    Color(0xFF2CC5BF),
                    Color(0xFF9DF7F2),
                    Color(0xFF1C7DB5),
                    Color(0xFF095876),
                    Color(0xFF22B1B4),
                    Color(0xFF0B6B82)
                ),
                center = Offset(cx, cy)
            ),
            radius = midR,
            center = Offset(cx, cy),
            style = Stroke(width = ringW)
        )
        drawCircle(
            color = Color(0xFF07546B).copy(alpha = 0.72f),
            radius = midR + ringW * 0.5f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.05f * u)
        )
        drawCircle(
            color = Color(0xFFEAFFFF).copy(alpha = 0.85f),
            radius = midR - ringW * 0.5f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.0f * u)
        )

        for (rot in listOf(0f, 180f)) {
            rotate(degrees = rot, pivot = Offset(cx, cy)) {
                val cloud = Path().apply {
                    moveTo(cx - 8f * u, cy - 16.5f * u)
                    cubicTo(cx - 2f * u, cy - 19.6f * u, cx + 6f * u, cy - 18.4f * u, cx + 11.5f * u, cy - 12.2f * u)
                }
                drawPath(
                    path = cloud,
                    color = Color(0xFFEFFFFF).copy(alpha = if (active) 0.90f else 0.72f),
                    style = Stroke(width = 1.6f * u, cap = StrokeCap.Round)
                )
                val goldArc = Path().apply {
                    moveTo(cx + 14.5f * u, cy - 6.8f * u)
                    cubicTo(cx + 17.5f * u, cy - 1.5f * u, cx + 17.2f * u, cy + 4.5f * u, cx + 14.2f * u, cy + 8.8f * u)
                }
                drawPath(
                    path = goldArc,
                    color = Color(0xFFF3D586).copy(alpha = if (active) 0.92f else 0.62f),
                    style = Stroke(width = 1.25f * u, cap = StrokeCap.Round)
                )
            }
        }

        val coreR = (if (active) 5.2f else 4.2f) * u
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0xFFFFFFFF), Color(0xFF6FECE4), Color(0xFF0E7D9A)),
                center = Offset(cx - 1.4f * u, cy - 1.6f * u),
                radius = coreR * 1.4f
            ),
            radius = coreR,
            center = Offset(cx, cy)
        )
        if (active) {
            drawCircle(
                color = Color(0xFFF5D88B).copy(alpha = 0.85f),
                radius = coreR + 2.2f * u,
                center = Offset(cx, cy),
                style = Stroke(width = 0.95f * u)
            )
        }
    }
}
