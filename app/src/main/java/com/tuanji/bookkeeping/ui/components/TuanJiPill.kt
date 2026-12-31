package com.tuanji.bookkeeping.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign

/**
 * 统一静态标签胶囊：
 * - 圆角始终跟随主题 design.chipCorner（素笺保持 6dp 方角，不混入圆胶囊）；
 * - 内部居中对齐，尺寸紧贴文字，确保同级标签高度与边距一致。
 */
@Composable
fun TuanJiTag(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    border: BorderStroke? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    iconSize: Dp = 12.dp,
    compact: Boolean = false,
    fontWeight: FontWeight = FontWeight.Medium,
    textStyle: TextStyle = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
    wrap: Boolean = false
) {
    val shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner)
    val hPad = if (compact) 6.dp else 9.dp
    val vPad = if (compact) 2.dp else 4.dp
    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        border = border,
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = hPad, vertical = vPad),
            horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    leadingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
            }
            Text(
                text = text,
                style = textStyle,
                fontWeight = fontWeight,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = if (wrap) Int.MAX_VALUE else 1,
                softWrap = wrap,
                overflow = TextOverflow.Ellipsis
            )
            if (trailingIcon != null) {
                Icon(
                    trailingIcon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

/**
 * 统一可点击操作胶囊：
 * - 外层透明容器保证 ≥48dp 无障碍触控热区；
 * - 内层视觉胶囊紧贴文字且严格居中，避免把视觉气泡撑高或导致文字贴左上角。
 */
@Composable
fun TuanJiActionPill(
    text: String,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    border: BorderStroke? = null,
    leadingIcon: ImageVector? = null,
    leadingIconDescription: String? = null,
    trailingIcon: ImageVector? = null,
    trailingIconDescription: String? = null,
    iconSize: Dp = 14.dp,
    horizontalPadding: Dp = 12.dp,
    verticalPadding: Dp = 6.dp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    textStyle: TextStyle = MaterialTheme.typography.labelMedium
) {
    val shape = RoundedCornerShape(LocalTuanJiDesign.current.chipCorner)
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .widthIn(min = 48.dp)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = shape,
            color = containerColor,
            contentColor = contentColor,
            border = border
        ) {
            Row(
                modifier = Modifier.padding(horizontal = horizontalPadding, vertical = verticalPadding),
                horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (leadingIcon != null) {
                    Icon(
                        leadingIcon,
                        contentDescription = leadingIconDescription,
                        tint = contentColor,
                        modifier = Modifier.size(iconSize)
                    )
                }
                Text(
                    text = text,
                    style = textStyle,
                    fontWeight = fontWeight,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                if (trailingIcon != null) {
                    Icon(
                        trailingIcon,
                        contentDescription = trailingIconDescription,
                        tint = contentColor,
                        modifier = Modifier.size(iconSize)
                    )
                }
            }
        }
    }
}
