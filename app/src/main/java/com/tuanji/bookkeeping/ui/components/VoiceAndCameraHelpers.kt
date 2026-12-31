package com.tuanji.bookkeeping.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tuanji.bookkeeping.voice.OfflineVoicePluginManager
import com.tuanji.bookkeeping.voice.Pcm16kRecorder
import com.tuanji.bookkeeping.voice.VoiceCapture
import com.tuanji.bookkeeping.voice.VoicePluginState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 为系统相机拍照创建安全的 FileProvider 临时文件 URI（存于 app 私有 cache/camera 目录）
 */
fun createTempCameraUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { if (!exists()) mkdirs() }
    val file = File(dir, "tuanji_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}

internal enum class VoiceMode { HOLD, TAP }

/** 只负责输入。始终从录音前的文字和选区生成预览，绝不触发发送。 */
internal class ChatDictation(
    private val scope: CoroutineScope,
    inputState: MutableState<TextFieldValue>,
    private val capture: (stopOnSilence: Boolean) -> VoiceCapture,
    private val recognize: suspend (FloatArray) -> Result<String>,
    private val previewIntervalMs: Long = 700L
) {
    var input by inputState
    var mode by mutableStateOf<VoiceMode?>(null)
        private set
    var finishing by mutableStateOf(false)
        private set
    val busy get() = mode != null || finishing
    var notice by mutableStateOf<String?>(null)
    var showSetup by mutableStateOf(false)
    var permissionDenied by mutableStateOf(false)

    var startedAt by mutableLongStateOf(0L)
        private set
    private var recorder: VoiceCapture? = null
    private var decoding: Job? = null
    private var original = TextFieldValue()

    fun start(source: VoiceMode) {
        if (busy) return
        notice = null
        original = input
        val session = capture(source == VoiceMode.TAP)
        recorder = session
        startedAt = System.nanoTime()
        mode = source
        session.start(
            scope = scope,
            onAutoStopped = { scope.launch { if (recorder === session) stop() } },
            onError = { error ->
                scope.launch {
                    if (recorder === session) {
                        cancel()
                        notice = error
                    }
                }
            }
        )
        if (recorder !== session) return
        decoding = scope.launch {
            var offset = 0
            var prefix = ""
            while (isActive) {
                delay(previewIntervalMs)
                val segment = withContext(Dispatchers.Default) { session.snapshot(offset) } ?: continue
                val text = recognize(segment.samples).getOrNull()
                if (!isActive || recorder !== session) return@launch
                if (!text.isNullOrBlank()) replacePreview(prefix + text)
                if (segment.complete) {
                    prefix += text.orEmpty()
                    offset += segment.samples.size
                }
            }
        }
    }

    private fun replacePreview(text: String) {
        val from = original.selection.min
        val value = original.text.replaceRange(from, original.selection.max, text)
        input = TextFieldValue(value, TextRange(from + text.length))
    }

    fun stop() {
        val session = recorder ?: return
        if (mode == null) return
        mode = null
        finishing = true
        decoding?.cancel()
        decoding = scope.launch {
            val samples = session.stopAndDrain()
            val result = if (samples.isEmpty()) Result.success("") else recognize(samples)
            if (!isActive || recorder !== session) return@launch
            val text = result.getOrNull()
            if (!text.isNullOrBlank()) {
                replacePreview(text)
            } else {
                input = original
                notice = if (result.isFailure) "识别失败，请重试" else "没听清，请再说一次"
            }
            recorder = null
            finishing = false
        }
    }

    fun cancel() {
        decoding?.cancel()
        recorder?.cancel()
        recorder = null
        if (busy) input = original
        mode = null
        finishing = false
    }
}

@Composable
internal fun rememberChatDictation(): ChatDictation {
    val context = LocalContext.current
    val manager = remember(context) { OfflineVoicePluginManager.getInstance(context) }
    val scope = rememberCoroutineScope()
    val input = rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    val voice = remember(scope, manager) {
        ChatDictation(scope, input, ::Pcm16kRecorder, manager::recognizePcm16k)
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(voice, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) voice.stop()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            voice.cancel()
        }
    }
    return voice
}

/** 权限对话框会中断长按。松手后即使授权成功，也不能自动打开麦克风。 */
@Composable
internal fun rememberVoiceStart(voice: ChatDictation): (VoiceMode) -> Unit {
    val context = LocalContext.current
    val manager = remember(context) { OfflineVoicePluginManager.getInstance(context) }
    var requested by remember { mutableStateOf<VoiceMode?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        voice.permissionDenied = !granted
        if (granted && requested == VoiceMode.TAP) voice.start(VoiceMode.TAP)
        else if (granted) voice.notice = "请重新按住智记说话"
        requested = null
    }
    return { mode ->
        if (!voice.busy && requested == null) {
            voice.notice = null
            voice.permissionDenied = false
            if (!manager.isInstalled()) {
                voice.showSetup = true
            } else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED) {
                requested = mode
                permission.launch(Manifest.permission.RECORD_AUDIO)
            } else {
                voice.showSetup = false
                voice.start(mode)
            }
        }
    }
}

@Composable
internal fun VoiceInputNotice(voice: ChatDictation) {
    val context = LocalContext.current
    if (voice.busy) {
        var elapsed by remember(voice.startedAt) { mutableIntStateOf(0) }
        LaunchedEffect(voice.mode, voice.startedAt) {
            while (voice.mode != null) {
                elapsed = ((System.nanoTime() - voice.startedAt) / 1_000_000_000L).toInt().coerceIn(0, 30)
                delay(200L)
            }
        }
        val hint = when (voice.mode) {
            VoiceMode.HOLD -> "松开停止 · 上滑取消"
            VoiceMode.TAP -> "说完自动停止"
            null -> null
        }
        Text(
            if (hint == null) "已停录 · 正在校正文字…" else "听写 00:${elapsed.toString().padStart(2, '0')}   $hint",
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge
        )
        return
    }
    if (!voice.showSetup && !voice.permissionDenied && voice.notice == null) return
    val manager = remember(context) { OfflineVoicePluginManager.getInstance(context) }
    val plugin by manager.state.collectAsStateWithLifecycle()
    val downloading = plugin as? VoicePluginState.Downloading
    LaunchedEffect(plugin, voice.showSetup) {
        if (voice.showSetup && plugin is VoicePluginState.Ready) {
            voice.showSetup = false
            voice.notice = "语音包已安装，点麦克风开始"
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                voice.permissionDenied -> "语音输入需要麦克风权限"
                !voice.showSetup -> voice.notice.orEmpty()
                downloading != null -> "下载语音包 ${(downloading.progress * 100).toInt()}%"
                plugin is VoicePluginState.Error -> "语音包下载失败"
                else -> "离线语音包 · ${OfflineVoicePluginManager.DISPLAY_MODEL_SIZE}"
            },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodySmall
        )
        if (voice.permissionDenied) {
            TextButton(onClick = {
                voice.permissionDenied = false
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }) { Text("去设置") }
        } else if (voice.showSetup) {
            TextButton(onClick = {
                if (downloading != null) manager.cancelDownload() else manager.startDownload()
            }) { Text(if (downloading != null) "取消" else "下载", maxLines = 1) }
        }
        IconButton(onClick = {
            voice.notice = null
            voice.permissionDenied = false
            voice.showSetup = false
        }) { Icon(Icons.Rounded.Close, contentDescription = "关闭语音提示") }
    }
}
