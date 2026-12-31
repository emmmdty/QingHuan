package com.tuanji.bookkeeping.ui.screens

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.tuanji.bookkeeping.ai.AiRequestPolicy
import com.tuanji.bookkeeping.data.security.AttachmentStorage
import com.tuanji.bookkeeping.domain.BillDocument
import com.tuanji.bookkeeping.runCatchingCancellable
import com.tuanji.bookkeeping.ui.TuanJiUiState
import com.tuanji.bookkeeping.ui.theme.LocalTuanJiDesign
import com.tuanji.bookkeeping.ui.theme.SyncDialogSystemBars
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun shouldCloseChatOverlayOnStop(lockDismiss: Boolean): Boolean = !lockDismiss

@Composable
private fun ChatOverlay(
    onClose: () -> Unit,
    lockDismiss: Boolean = false,
    content: @Composable () -> Unit
) {
    val owner = LocalLifecycleOwner.current
    val close by rememberUpdatedState(onClose)
    DisposableEffect(owner, lockDismiss) {
        if (!shouldCloseChatOverlayOnStop(lockDismiss)) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) close()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    Dialog(
        onDismissRequest = if (lockDismiss) ({}) else onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = !lockDismiss,
            dismissOnBackPress = !lockDismiss
        )
    ) {
        SyncDialogSystemBars()
        content()
    }
}

@Composable
internal fun ExpandedChatInput(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, onClose: () -> Unit) {
    ChatOverlay(onClose) {
        val focus = remember { FocusRequester() }
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.FullscreenExit, "收起编辑") }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("完成") }
                }
                BasicTextField(
                    value = value, onValueChange = onValueChange,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(bottom = 16.dp)
                        .focusRequester(focus).semantics { contentDescription = "编辑长文" }
                )
            }
        }
        LaunchedEffect(focus) { focus.requestFocus() }
    }
}

@Composable
internal fun PendingDocument(document: BillDocument, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(LocalTuanJiDesign.current.cardCorner))
        .background(MaterialTheme.colorScheme.surfaceVariant), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).clickable(onClickLabel = "预览文件", onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Description, null, tint = MaterialTheme.colorScheme.primary)
            Text(document.name, Modifier.weight(1f).padding(horizontal = 8.dp),
                style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(document.summary, style = MaterialTheme.typography.labelSmall)
        }
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "移除文件") }
    }
}

@Composable
internal fun DocumentPreview(
    document: BillDocument, instruction: String, state: TuanJiUiState,
    confirming: Boolean, onClose: () -> Unit, onConfirm: () -> Unit
) {
    val provider = state.onlineProvider
    val blocked = when {
        !AiRequestPolicy.shouldCallOnline(provider) -> "请先设置在线服务商"
        document.pages.isNotEmpty() && !state.aiSendScopes.sendImages -> "发送扫描件需开启图片识图授权"
        document.pages.isNotEmpty() && provider?.supportsVision != true -> "请切换到支持识图的模型"
        else -> null
    }
    val design = LocalTuanJiDesign.current
    ChatOverlay(onClose = onClose, lockDismiss = confirming) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.safeDrawingPadding().padding(horizontal = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(document.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, "关闭文件预览") }
                }
                Text(if (confirming) blocked ?: "发给 ${provider?.name} · ${provider?.modelId}"
                     else "本机预览 · ${document.summary}",
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                if (confirming && blocked == null) {
                    val payload = if (document.pages.isEmpty()) "提取的文字" else "整页图片"
                    Text("本机数据库不会自动整库上传。将发送本次要求和${payload}，可能含完整明细和姓名，不会自动遮盖或过滤。请先核对，识别后还需确认入账。", style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (confirming) item {
                        Text(instruction.ifBlank { "逐笔整理为待核对的记账草稿" },
                            color = MaterialTheme.colorScheme.primary)
                    }
                    if (document.text.isNotEmpty()) item {
                        Surface(
                            shape = RoundedCornerShape(design.cardCorner),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(design.cardBorderWidth, design.chatAttachmentBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            SelectionContainer {
                                Text(
                                    document.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    itemsIndexed(document.pages) { index, bytes ->
                        var show by remember { mutableStateOf(false) }
                        val bitmap by produceState<Bitmap?>(null, bytes) {
                            value = withContext(Dispatchers.IO) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                        }
                        bitmap?.let {
                            Image(it.asImageBitmap(), "第 ${index + 1} 页", Modifier.fillMaxWidth()
                                .clickable { show = true }, contentScale = ContentScale.FillWidth)
                            if (show) ImageViewer(it) { show = false }
                        } ?: CircularProgressIndicator()
                    }
                }
                if (confirming && blocked == null) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = onClose,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) { Text("返回修改") }
                        Button(
                            onClick = onConfirm,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            enabled = !state.isAiThinking,
                            shape = RoundedCornerShape(design.buttonCorner),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                        ) {
                            Text("确认发送")
                        }
                    }
                }
            }
        }
    }
}

/** 直接读取原 URI 或解密历史附件，不在磁盘上生成预览副本。 */
private fun readPreview(resolver: ContentResolver, uri: Uri?, path: String?): Bitmap? {
    val bytes = path?.let { AttachmentStorage.readPlainBytes(File(it)) }
    if (Build.VERSION.SDK_INT >= 28) {
        val source = if (bytes != null) ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            else ImageDecoder.createSource(resolver, requireNotNull(uri))
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = minOf(1.0, 8192.0 / maxOf(w, h), sqrt(6_000_000.0 / w / h))
            decoder.setTargetSize((scale * w).toInt().coerceAtLeast(1), (scale * h).toInt().coerceAtLeast(1))
        }
    }
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    fun decode() = (bytes?.inputStream() ?: resolver.openInputStream(requireNotNull(uri)))?.use {
        BitmapFactory.decodeStream(it, null, options)
    }
    decode()
    if (options.outWidth <= 0 || options.outHeight <= 0) return null
    while (options.outWidth.toLong() * options.outHeight / options.inSampleSize / options.inSampleSize > 6_000_000 ||
        maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 8192) options.inSampleSize *= 2
    options.inJustDecodeBounds = false
    return decode()
}

@Composable
internal fun AttachmentPreview(uri: Uri? = null, path: String? = null, onClose: () -> Unit) {
    val resolver = LocalContext.current.contentResolver
    var failed by remember(uri, path) { mutableStateOf(false) }
    val image by produceState<Bitmap?>(null, uri, path) {
        value = withContext(Dispatchers.IO) { runCatchingCancellable { readPreview(resolver, uri, path) }.getOrNull() }
        failed = value == null
    }
    image?.let { ImageViewer(it, onClose) } ?: ChatOverlay(onClose) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).clickable(onClick = onClose), Alignment.Center) {
            if (failed) Text("图片无法打开，轻点返回", color = MaterialTheme.colorScheme.onSurface)
            else CircularProgressIndicator(color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun ImageViewer(bitmap: Bitmap, onClose: () -> Unit) {
    ChatOverlay(onClose) {
        var scale by remember(bitmap) { mutableFloatStateOf(1f) }
        var pan by remember(bitmap) { mutableStateOf(Offset.Zero) }
        fun transform(width: Int, height: Int, point: Offset, delta: Offset, zoom: Float) {
            val next = (scale * zoom).coerceIn(1f, 8f)
            val fit = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
            val dx = ((bitmap.width * fit * next - width) / 2).coerceAtLeast(0f)
            val dy = ((bitmap.height * fit * next - height) / 2).coerceAtLeast(0f)
            val origin = point - Offset(width / 2f, height / 2f)
            val moved = origin + (pan - origin) * (next / scale) + delta
            pan = Offset(moved.x.coerceIn(-dx, dx), moved.y.coerceIn(-dy, dy))
            scale = next
        }
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
            Box(Modifier.fillMaxSize().semantics { stateDescription = "缩放 ${(scale * 100).roundToInt()}%" }
                .pointerInput(bitmap) {
                    detectTransformGestures { center, delta, zoom, _ ->
                        transform(size.width, size.height, center, delta, zoom)
                    }
                }.pointerInput(bitmap) {
                    detectTapGestures(onTap = { onClose() }, onDoubleTap = {
                        transform(size.width, size.height, it, Offset.Zero, if (scale > 1f) 1f / scale else 2.5f)
                    })
                }) {
                Image(bitmap.asImageBitmap(), "图片预览", Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = pan.x
                    translationY = pan.y
                }, contentScale = ContentScale.Fit)
            }
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).safeDrawingPadding()
                .padding(8.dp).size(48.dp).background(MaterialTheme.colorScheme.primary, RoundedCornerShape(LocalTuanJiDesign.current.buttonCorner))) {
                Icon(Icons.Rounded.Close, "关闭图片预览", tint = MaterialTheme.colorScheme.onPrimary)
            }
        }
    }
}
