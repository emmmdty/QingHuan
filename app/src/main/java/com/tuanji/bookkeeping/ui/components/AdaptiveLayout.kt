package com.tuanji.bookkeeping.ui.components

import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class AdaptiveWidthClass(val label: String) {
    COMPACT("单屏紧凑模式 (<600dp)"),
    MEDIUM("折叠屏/小平板双栏模式 (600-839dp)"),
    EXPANDED("大屏展开模式 (≥840dp)");

    val isDualPane: Boolean get() = this != COMPACT
}

fun calculateWidthClass(maxWidth: Dp): AdaptiveWidthClass = when {
    maxWidth < 600.dp -> AdaptiveWidthClass.COMPACT
    maxWidth < 840.dp -> AdaptiveWidthClass.MEDIUM
    else -> AdaptiveWidthClass.EXPANDED
}

/**
 * 为单屏手机与折叠屏展开态预留的响应式双栏容器：
 * - 单屏手机 (COMPACT): 仅渲染主栏，详情以弹窗或子页呈现
 * - 折叠屏展开/平板 (MEDIUM / EXPANDED): 左右双栏并行显示
 */
@Composable
fun AdaptiveTwoPane(
    modifier: Modifier = Modifier,
    primaryWeight: Float = 0.54f,
    secondaryWeight: Float = 0.46f,
    primaryPane: @Composable (AdaptiveWidthClass) -> Unit,
    secondaryPane: @Composable (AdaptiveWidthClass) -> Unit
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val widthClass = calculateWidthClass(maxWidth)
        if (widthClass.isDualPane) {
            Row(modifier = Modifier.fillMaxSize()) {
                Box(modifier = Modifier.weight(primaryWeight).fillMaxHeight()) {
                    primaryPane(widthClass)
                }
                Spacer(Modifier.width(12.dp))
                Box(modifier = Modifier.weight(secondaryWeight).fillMaxHeight()) {
                    secondaryPane(widthClass)
                }
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                primaryPane(widthClass)
            }
        }
    }
}

/**
 * 内存安全的本地图片加载组件，用于备注图片与 AI 票据截图展示
 */
@Composable
fun LocalAttachmentImage(
    path: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }

    LaunchedEffect(path) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists()) return@runCatching null
                val bytes = AttachmentStorage.readPlainBytes(file)
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > 1080 || bounds.outHeight / sampleSize > 1080) {
                    sampleSize *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
            }.getOrNull()
        }
    }

    val loaded = bitmap
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = contentDescription,
            modifier = modifier,
            contentScale = contentScale
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.Image, contentDescription = contentDescription)
        }
    }
}
