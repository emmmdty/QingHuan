package com.tuanji.bookkeeping.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.R
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiColors
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.colorSchemeFor
import com.tuanji.bookkeeping.ui.theme.designTokensFor
import com.tuanji.bookkeeping.ui.theme.tuanJiBackdrop

private data class ThemePreviewSpec(
    val id: AppThemeId,
    val title: String,
    val tag: String,
    val bgColor: Color,
    val cardColor: Color,
    val accentColor: Color,
    val subColor: Color
)

private data class CoachStepSpec(
    val title: String,
    val body: String,
    val badge: String
)

/** 主界面实时采集的引导锚点（根坐标系 boundsInRoot）；缺失时不强行挖洞。 */
data class OnboardingAnchors(
    val composerBounds: Rect? = null,
    val axisBounds: Rect? = null,
    val navBounds: Rect? = null
)

/**
 * 新手引导（两段式：先选主题直入主界面 → 真实界面实时锚点镂空高亮 + 气泡引导线）：
 * - stage 0：全屏实时预览 4 套独立主题，选完立刻点「进入账本」进入真实主界面；
 * - stage 1..3：按 MainActivity 采集的 boundsInRoot 实时矩形挖洞与连线，分别指引
 *   ① 智记输入栏 ② 中轴主题图案长按语音 ③ 五栏导航（底栏/宽屏侧栏）与历史账单导入；
 *   缺失锚点时只展示说明卡片不强行挖洞；随时可点「跳过」或系统返回逐级回退。
 */
@Composable
fun OnboardingGuideOverlay(
    currentTheme: AppThemeId,
    @Suppress("UNUSED_PARAMETER") initialNickname: String,
    onSelectTheme: (AppThemeId) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSaveNickname: (String) -> Unit,
    onFinishToAi: () -> Unit,
    onFinishToImportBackup: () -> Unit,
    onSkip: () -> Unit,
    anchors: OnboardingAnchors = OnboardingAnchors()
) {
    // 0 = 全屏选主题；1 = 真实界面气泡指引第1步；2 = 第2步；3 = 第3步
    var stage by rememberSaveable { mutableIntStateOf(0) }

    BackHandler {
        if (stage <= 0) onSkip() else stage--
    }

    if (stage == 0) {
        ThemeFirstPickerScreen(
            currentTheme = currentTheme,
            onSelectTheme = onSelectTheme,
            onEnterApp = { stage = 1 },
            onImportBackup = onFinishToImportBackup,
            onSkip = onSkip
        )
    } else {
        LiveCoachMarkOverlay(
            stepIndex = stage - 1,
            anchors = anchors,
            onPrev = { stage-- },
            onNext = {
                if (stage < 3) stage++ else onFinishToAi()
            },
            onImportBackup = onFinishToImportBackup,
            onSkip = onSkip
        )
    }
}

@Composable
private fun ThemeFirstPickerScreen(
    currentTheme: AppThemeId,
    onSelectTheme: (AppThemeId) -> Unit,
    onEnterApp: () -> Unit,
    onImportBackup: () -> Unit,
    onSkip: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current

    val themes = remember {
        listOf(
            AppThemeId.YUNXIU_JADE to "日间主打 · 青铜方孔钱",
            AppThemeId.XUANTIAN_STAR to "暗夜鎏金 · 浑天星仪",
            AppThemeId.SUJIAN_SCROLL to "雅致人文 · 五龙玉玺",
            AppThemeId.QINGBI_GLASS to "流体冰青 · 流星晶核"
        ).map { (id, tag) ->
            val scheme = colorSchemeFor(id)
            val tokens = designTokensFor(id)
            ThemePreviewSpec(
                id = id,
                title = id.displayName,
                tag = tag,
                bgColor = scheme.background,
                cardColor = scheme.surface,
                accentColor = scheme.primary,
                subColor = tokens.onboardingPreviewSecondary
            )
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .tuanJiBackdrop(design, MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onSkip,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("跳过", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.qinghuan_mascot),
                    contentDescription = "清欢账本",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .border(design.cardBorderWidth, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f), CircleShape)
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "先挑一套顺眼的主题",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "点选即刻切换配色、材质与中轴图案，选完直接进账本。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))

                themes.chunked(2).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { spec ->
                            val selected = currentTheme == spec.id
                            val preview = colorSchemeFor(spec.id)
                            val textColor = preview.onSurface
                            Surface(
                                shape = RoundedCornerShape(design.cardCorner),
                                color = spec.cardColor,
                                border = BorderStroke(
                                    width = if (selected) design.cardBorderWidth * 2 else design.cardBorderWidth,
                                    color = if (selected) spec.accentColor else ext.cardBorder
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(design.cardCorner))
                                    .clickable { onSelectTheme(spec.id) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(spec.bgColor).border(design.cardBorderWidth, textColor.copy(alpha = 0.2f), CircleShape))
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(spec.accentColor))
                                            Box(Modifier.size(14.dp).clip(CircleShape).background(spec.subColor))
                                        }
                                        if (selected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(20.dp)
                                                    .clip(CircleShape)
                                                    .background(spec.accentColor),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Check,
                                                    contentDescription = "已选",
                                                    tint = preview.onPrimary,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        spec.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        spec.tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = textColor.copy(alpha = 0.72f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onEnterApp,
                shape = RoundedCornerShape(design.buttonCorner),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text("选好了，进入账本", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onImportBackup,
                shape = RoundedCornerShape(design.buttonCorner),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("已有旧账本？直接导入 / 恢复备份")
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * 真实界面实时锚点镂空高亮 + 引导线气泡指引层（覆盖在主界面上方）。
 * 无有效锚点时仅展示居中说明卡，绝不使用硬编码坐标挖洞。
 */
@Composable
private fun LiveCoachMarkOverlay(
    stepIndex: Int,
    anchors: OnboardingAnchors,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onImportBackup: () -> Unit,
    onSkip: () -> Unit
) {
    val design = LocalTuanJiDesign.current
    val ext = LocalTuanJiColors.current
    val density = LocalDensity.current
    val accent = design.onboardingAccentColor
    val steps = remember {
        listOf(
            CoachStepSpec(
                badge = "指引 1 / 3 · 智记对话栏",
                title = "一句话记多笔",
                body = "试试「午餐28 咖啡19」，核对后入账。点顶部「本地规则」配置并开启外部 AI，也能直接点键盘手工记账。"
            ),
            CoachStepSpec(
                badge = "指引 2 / 3 · 中轴主题图案",
                title = "按住说话，松开停录",
                body = "点中轴回到智记。也可点麦克风开始，再点停止。转写可修改，点发送才记账。"
            ),
            CoachStepSpec(
                badge = "指引 3 / 3 · 五栏切换与导入",
                title = "左右横滑切换账单、统计与资产",
                body = "五栏导航支持直接点击或左右横滑；如果手里有旧账单或加密备份，现在就可以一键导入。"
            )
        )
    }
    val step = steps[stepIndex.coerceIn(0, steps.lastIndex)]
    var overlayOrigin by remember { mutableStateOf(Offset.Zero) }
    var cardLocalRect by remember { mutableStateOf<Rect?>(null) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) overlayOrigin = coords.positionInRoot()
            }
    ) {
        val overlayW = with(density) { maxWidth.toPx() }
        val overlayH = with(density) { maxHeight.toPx() }
        val haloPx = with(density) { 4.dp.toPx() }
        val rawTarget = when (stepIndex) {
            0 -> anchors.composerBounds
            1 -> anchors.axisBounds
            else -> anchors.navBounds
        }
        val holeRect: Rect? = remember(rawTarget, overlayOrigin, overlayW, overlayH) {
            rawTarget
                ?.translate(-overlayOrigin.x, -overlayOrigin.y)
                ?.takeIf { it.width > 1f && it.height > 1f }
                ?.let { local ->
                    val left = (local.left - haloPx).coerceIn(0f, overlayW)
                    val top = (local.top - haloPx).coerceIn(0f, overlayH)
                    val right = (local.right + haloPx).coerceIn(0f, overlayW)
                    val bottom = (local.bottom + haloPx).coerceIn(0f, overlayH)
                    if (right - left > 4f && bottom - top > 4f) Rect(left, top, right, bottom) else null
                }
        }
        val isLeftRailAnchor = holeRect != null &&
            holeRect.right < overlayW * 0.45f &&
            overlayW > overlayH
        val holeRadiusPx = with(density) {
            when {
                holeRect == null -> 0f
                stepIndex == 1 -> design.onboardingHoleCorner.toPx().coerceAtMost(minOf(holeRect.width, holeRect.height) / 2f)
                else -> design.cardCorner.toPx().coerceAtMost(minOf(holeRect.width, holeRect.height) / 2f)
            }
        }

        // 先在主题底色上合成不透明遮罩，再仅为当前锚点镂空，气泡边缘不会切过底层字形。
        val scrim = MaterialTheme.colorScheme.scrim.copy(alpha = 0.62f)
            .compositeOver(MaterialTheme.colorScheme.background)
        val shortDash = remember(density) {
            with(density) { PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()), 0f) }
        }
        val dashEffect = remember(density) {
            with(density) { PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx()), 0f) }
        }
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
        ) {
            drawRect(color = scrim)
            val hole = holeRect ?: return@Canvas

            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(hole.left, hole.top),
                size = Size(hole.width, hole.height),
                cornerRadius = CornerRadius(holeRadiusPx, holeRadiusPx),
                blendMode = BlendMode.Clear
            )
            drawRoundRect(
                color = accent,
                topLeft = Offset(hole.left, hole.top),
                size = Size(hole.width, hole.height),
                cornerRadius = CornerRadius(holeRadiusPx, holeRadiusPx),
                style = Stroke(width = 2.4.dp.toPx())
            )

            val card = cardLocalRect
            val gapPx = 4.dp.toPx()
            val minLinePx = 10.dp.toPx()
            if (isLeftRailAnchor) {
                val targetX = (hole.right + gapPx).coerceAtMost(size.width - gapPx)
                val targetY = hole.center.y.coerceIn(gapPx, size.height - gapPx)
                val startX = (card?.left?.minus(gapPx) ?: (targetX + 36.dp.toPx()))
                    .coerceAtMost(size.width - gapPx)
                if (startX - targetX >= minLinePx) {
                    drawLine(
                        color = accent,
                        start = Offset(startX, targetY),
                        end = Offset(targetX, targetY),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = dashEffect
                    )
                    drawCircle(color = accent, radius = 5.dp.toPx(), center = Offset(targetX, targetY))
                }
            } else {
                val targetX = hole.center.x.coerceIn(gapPx, size.width - gapPx)
                val cardAbove = card == null || card.bottom <= hole.top
                if (cardAbove) {
                    val targetY = (hole.top - gapPx).coerceAtLeast(gapPx)
                    val startY = (card?.bottom?.plus(gapPx) ?: (targetY - 40.dp.toPx()))
                        .coerceAtLeast(gapPx)
                    if (targetY - startY >= minLinePx) {
                        drawLine(
                            color = accent,
                            start = Offset(targetX, startY),
                            end = Offset(targetX, targetY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = if (kotlin.math.abs(targetY - startY) < 36.dp.toPx()) shortDash else dashEffect
                        )
                        drawCircle(color = accent, radius = 5.dp.toPx(), center = Offset(targetX, targetY))
                    }
                } else {
                    val targetY = (hole.bottom + gapPx).coerceAtMost(size.height - gapPx)
                    val startY = (card.top - gapPx).coerceAtMost(size.height - gapPx)
                    if (startY - targetY >= minLinePx) {
                        drawLine(
                            color = accent,
                            start = Offset(targetX, startY),
                            end = Offset(targetX, targetY),
                            strokeWidth = 2.dp.toPx(),
                            cap = StrokeCap.Round,
                            pathEffect = if (kotlin.math.abs(targetY - startY) < 36.dp.toPx()) shortDash else dashEffect
                        )
                        drawCircle(color = accent, radius = 5.dp.toPx(), center = Offset(targetX, targetY))
                    }
                }
            }
        }

        val compactHeight = maxHeight <= 460.dp
        val wideCompact = compactHeight && maxWidth >= 560.dp
        // 锚点可见性标记（供 UI 测试断言实时锚点生效，不改动无障碍读屏树）
        Box(
            modifier = Modifier.testTag(
                if (holeRect != null) "onboarding-spotlight-anchored" else "onboarding-spotlight-fallback"
            )
        )
        // 顶部跳过按钮（热区 ≥48dp，实色主题胶囊避免透出底层顶栏图标，圆角随主题）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = if (compactHeight) 4.dp else 8.dp),
            horizontalArrangement = Arrangement.End
        ) {
            val skipShape = RoundedCornerShape(design.buttonCorner)
            val skipContainer = if (design.isDark) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                MaterialTheme.colorScheme.inverseSurface
            }
            val skipContent = if (design.isDark) {
                MaterialTheme.colorScheme.onSurface
            } else {
                MaterialTheme.colorScheme.inverseOnSurface
            }
            val skipBorder = if (design.isDark) {
                ext.goldAccent.copy(alpha = 0.65f)
            } else {
                skipContent.copy(alpha = 0.24f)
            }
            Surface(
                shape = skipShape,
                color = skipContainer,
                border = BorderStroke(design.cardBorderWidth, skipBorder),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(skipShape)
                    .clickable(onClick = onSkip)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 16.dp)
                ) {
                    Text(
                        "跳过引导",
                        style = MaterialTheme.typography.labelLarge,
                        color = skipContent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 按实测锚点位置自动避让排布说明卡；无锚点时居中展示
        val topClearance = if (compactHeight) 56.dp else 64.dp
        val cardContainerModifier = when {
            holeRect == null -> Modifier
                .align(Alignment.Center)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 18.dp, end = 18.dp, top = topClearance, bottom = 12.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
            isLeftRailAnchor -> {
                val startPad = with(density) { holeRect.right.toDp() } + 20.dp
                Modifier
                    .align(Alignment.CenterEnd)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(start = startPad, end = 16.dp, top = if (compactHeight) 52.dp else 60.dp, bottom = 8.dp)
                    .widthIn(max = 440.dp)
                    .fillMaxWidth()
            }
            else -> {
                val spaceAboveDp = with(density) { holeRect.top.toDp() }
                val spaceBelowDp = with(density) { (overlayH - holeRect.bottom).toDp() }
                if (spaceAboveDp >= spaceBelowDp || spaceAboveDp >= 160.dp) {
                    val gap = when {
                        !compactHeight && spaceAboveDp >= 240.dp -> 36.dp
                        wideCompact -> 22.dp
                        else -> 16.dp
                    }
                    val bottomPad = with(density) { (overlayH - holeRect.top).toDp() } + gap
                    Modifier
                        .align(Alignment.BottomCenter)
                        .statusBarsPadding()
                        .padding(
                            start = 18.dp,
                            end = if (wideCompact) 140.dp else 18.dp,
                            top = if (wideCompact) 12.dp else topClearance,
                            bottom = bottomPad
                        )
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                } else {
                    val topPad = with(density) { holeRect.bottom.toDp() } + 16.dp
                    Modifier
                        .align(Alignment.TopCenter)
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = topPad, bottom = 12.dp)
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                }
            }
        }

        val cardScroll = rememberScrollState()
        LaunchedEffect(stepIndex) { cardScroll.scrollTo(0) }
        Surface(
            shape = RoundedCornerShape(design.cardCorner),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(design.cardBorderWidth, accent.copy(alpha = 0.65f)),
            shadowElevation = design.cardElevation,
            modifier = cardContainerModifier
                .testTag("onboarding-coach-card")
                .onGloballyPositioned { coords ->
                    if (coords.isAttached) {
                        val pos = coords.positionInRoot() - overlayOrigin
                        cardLocalRect = Rect(
                            pos.x,
                            pos.y,
                            pos.x + coords.size.width,
                            pos.y + coords.size.height
                        )
                    }
                }
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(cardScroll)
                    .padding(
                        horizontal = if (compactHeight) 14.dp else 16.dp,
                        vertical = if (compactHeight) 12.dp else 16.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 4.dp else 8.dp)
            ) {
                Text(
                    text = step.badge,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
                Text(
                    text = step.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = step.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!compactHeight) {
                    Spacer(Modifier.height(4.dp))
                }
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    if (stepIndex == 2) {
                        OutlinedButton(
                            onClick = onImportBackup,
                            shape = RoundedCornerShape(design.buttonCorner),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("导入历史账单", maxLines = 1, softWrap = false)
                        }
                    } else {
                        TextButton(
                            onClick = onPrev,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(if (stepIndex == 0) "换主题" else "上一步")
                        }
                    }
                    Button(
                        onClick = onNext,
                        shape = RoundedCornerShape(design.buttonCorner),
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text(
                            if (stepIndex < 2) "下一步" else "开始记账",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
