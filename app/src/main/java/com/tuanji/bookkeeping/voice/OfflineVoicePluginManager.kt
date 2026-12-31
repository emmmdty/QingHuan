package com.tuanji.bookkeeping.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.tuanji.bookkeeping.runCatchingCancellable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

sealed interface VoicePluginState {
    data object NotInstalled : VoicePluginState
    data class Downloading(
        val progress: Float,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val stageLabel: String
    ) : VoicePluginState

    data class Ready(val totalBytes: Long) : VoicePluginState
    data class Error(val message: String) : VoicePluginState
}

/**
 * 离线中文语音识别插件管理器（Sherpa-ONNX + 阿里达摩院 SenseVoice-Small 量化模型）。
 * - 模型本体不打入主 APK，由用户按需从国内魔搭社区 ModelScope 下载到应用私有目录；
 * - 支持实时进度回调、随时取消、原子落盘与一键卸载释放空间；
 * - 识别全程在本机离线运行，录音 PCM 数据只在内存处理，不落盘、不上传。
 */
class OfflineVoicePluginManager private constructor(private val appContext: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recognizerMutex = Mutex()
    @Volatile
    private var cachedRecognizer: OfflineRecognizer? = null
    private var downloadJob: Job? = null

    private val pluginDir: File
        get() = File(appContext.filesDir, "plugins/voice/sensevoice-small")

    private val modelFile: File
        get() = File(pluginDir, MODEL_FILE_NAME)

    private val tokensFile: File
        get() = File(pluginDir, TOKENS_FILE_NAME)

    private val _state = MutableStateFlow(computeInstalledState())
    val state: StateFlow<VoicePluginState> = _state.asStateFlow()

    fun isInstalled(): Boolean =
        modelFile.isFile && modelFile.length() > MIN_MODEL_BYTES &&
            tokensFile.isFile && tokensFile.length() > MIN_TOKENS_BYTES

    private fun computeInstalledState(): VoicePluginState =
        if (isInstalled()) VoicePluginState.Ready(modelFile.length() + tokensFile.length())
        else VoicePluginState.NotInstalled

    fun refreshState() {
        if (downloadJob?.isActive == true) return
        _state.value = computeInstalledState()
    }

    fun startDownload() {
        if (downloadJob?.isActive == true) return
        if (isInstalled()) {
            _state.value = computeInstalledState()
            return
        }
        downloadJob = scope.launch {
            try {
                pluginDir.mkdirs()
                val files = listOf(
                    DownloadSpec(
                        url = "$MODELSCOPE_BASE_URL/$TOKENS_FILE_NAME",
                        target = tokensFile,
                        label = "下载词表",
                        fallbackSize = 316_000L
                    ),
                    DownloadSpec(
                        url = "$MODELSCOPE_BASE_URL/$MODEL_FILE_NAME",
                        target = modelFile,
                        label = "下载 SenseVoice 量化语音模型",
                        fallbackSize = 239_235_000L
                    )
                )
                val expectedTotal = files.sumOf { it.fallbackSize }
                var completedBefore = 0L

                for (spec in files) {
                    val tempFile = File(pluginDir, "${spec.target.name}.part")
                    if (tempFile.exists()) tempFile.delete()
                    downloadSingleFile(spec, tempFile) { fileBytes, fileTotal ->
                        val knownTotal = if (spec.target.name == MODEL_FILE_NAME && fileTotal > 0L) {
                            completedBefore + fileTotal
                        } else {
                            expectedTotal
                        }
                        val currentTotal = completedBefore + fileBytes
                        val pct = if (knownTotal > 0L) {
                            (currentTotal.toFloat() / knownTotal.toFloat()).coerceIn(0f, 0.99f)
                        } else 0f
                        _state.value = VoicePluginState.Downloading(
                            progress = pct,
                            downloadedBytes = currentTotal,
                            totalBytes = knownTotal,
                            stageLabel = spec.label
                        )
                    }
                    if (!tempFile.renameTo(spec.target)) {
                        tempFile.copyTo(spec.target, overwrite = true)
                        tempFile.delete()
                    }
                    completedBefore += spec.target.length()
                }

                if (isInstalled()) {
                    _state.value = VoicePluginState.Ready(modelFile.length() + tokensFile.length())
                } else {
                    cleanupIncompleteDownload()
                    _state.value = VoicePluginState.Error("下载文件不完整，请重试")
                }
            } catch (cancel: CancellationException) {
                cleanupIncompleteDownload()
                _state.value = computeInstalledState()
                throw cancel
            } catch (t: Throwable) {
                cleanupIncompleteDownload()
                _state.value = VoicePluginState.Error("下载失败：${t.message ?: "请检查网络连接"}")
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        cleanupIncompleteDownload()
        _state.value = computeInstalledState()
    }

    fun deletePlugin() {
        downloadJob?.cancel()
        downloadJob = null
        scope.launch {
            recognizerMutex.withLock {
                runCatching { cachedRecognizer?.release() }
                cachedRecognizer = null
                runCatching { pluginDir.deleteRecursively() }
            }
            _state.value = VoicePluginState.NotInstalled
        }
    }

    /**
     * 对一段 16kHz 单声道归一化 FloatArray 音频执行本地离线识别（含自动数字反归一化 ITN）。
     */
    suspend fun recognizePcm16k(samples: FloatArray): Result<String> = withContext(Dispatchers.Default) {
        if (samples.isEmpty()) return@withContext Result.failure(IllegalArgumentException("未采集到声音"))
        if (!isInstalled()) return@withContext Result.failure(IllegalStateException("尚未下载离线语音插件"))
        runCatchingCancellable {
            // 预览、最终校正和卸载共用同一把锁，推理期间禁止释放原生对象。
            recognizerMutex.withLock {
                val recognizer = getOrCreateRecognizer()
                val stream = recognizer.createStream()
                try {
                    stream.acceptWaveform(samples, SAMPLE_RATE)
                    recognizer.decode(stream)
                    cleanTranscript(recognizer.getResult(stream).text)
                } finally {
                    stream.release()
                }
            }
        }
    }

    private fun getOrCreateRecognizer(): OfflineRecognizer {
        cachedRecognizer?.let { return it }
        val senseVoice = OfflineSenseVoiceModelConfig(
            model = modelFile.absolutePath,
            language = "zh",
            useInverseTextNormalization = true
        )
        val modelConfig = OfflineModelConfig(
            senseVoice = senseVoice,
            tokens = tokensFile.absolutePath,
            numThreads = 2,
            debug = false,
            provider = "cpu"
        )
        val config = OfflineRecognizerConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = modelConfig,
            decodingMethod = "greedy_search"
        )
        return OfflineRecognizer(assetManager = null, config = config).also {
            cachedRecognizer = it
        }
    }

    private suspend fun downloadSingleFile(
        spec: DownloadSpec,
        tempFile: File,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ) = withContext(Dispatchers.IO) {
        val conn = (URL(spec.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "QinghuanLedger-Android/1.0")
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("服务器返回 HTTP $code")
            }
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var downloaded = 0L
                    var lastEmit = 0L
                    while (isActive) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmit >= 120L) {
                            lastEmit = now
                            onProgress(downloaded, total)
                        }
                    }
                    if (!isActive) throw CancellationException("用户取消下载")
                    output.flush()
                    onProgress(downloaded, total)
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    /**
     * 取消/失败时清理未完成的下载：未安装状态下一并删除已落盘的词表等中间文件，
     * 避免下次下载前残留 tokens.txt 或 .part 文件。
     */
    private fun cleanupIncompleteDownload() {
        runCatching {
            if (!isInstalled()) {
                pluginDir.listFiles()?.forEach { it.delete() }
                if (pluginDir.list().isNullOrEmpty()) pluginDir.delete()
            } else {
                pluginDir.listFiles { f -> f.name.endsWith(".part") }?.forEach { it.delete() }
            }
        }
    }

    private data class DownloadSpec(
        val url: String,
        val target: File,
        val label: String,
        val fallbackSize: Long
    )

    companion object {
        const val SAMPLE_RATE = 16_000
        const val DISPLAY_MODEL_NAME = "中文离线语音包（轻量版）"
        const val DISPLAY_MODEL_SIZE = "约 228 MB"
        private const val MODEL_FILE_NAME = "model_q8.onnx"
        private const val TOKENS_FILE_NAME = "tokens.txt"
        private const val MIN_MODEL_BYTES = 20_000_000L
        private const val MIN_TOKENS_BYTES = 10_000L
        private const val MODELSCOPE_BASE_URL =
            "https://www.modelscope.cn/models/xiaowangge/sherpa-onnx-sense-voice-small/resolve/master"

        @Volatile
        private var instance: OfflineVoicePluginManager? = null

        fun getInstance(context: Context): OfflineVoicePluginManager =
            instance ?: synchronized(this) {
                instance ?: OfflineVoicePluginManager(context.applicationContext).also { instance = it }
            }

        /** 清理 SenseVoice 输出中的语言/事件特殊标签、首尾空白及纯静音标点。 */
        internal fun cleanTranscript(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            val cleaned = raw
                .replace(Regex("<\\|[^|>]+\\|>"), "")
                .replace(Regex("\\s+"), " ")
                .trim()
            if (cleaned.all { it in "。，、？！.,?!;；:：…·-—~ " }) return ""
            return cleaned
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 MB"
            val mb = bytes / (1024.0 * 1024.0)
            return if (mb >= 10.0) String.format(java.util.Locale.ROOT, "%.0f MB", mb)
            else String.format(java.util.Locale.ROOT, "%.1f MB", mb)
        }
    }
}

internal interface VoiceCapture {
    fun start(scope: CoroutineScope, onAutoStopped: () -> Unit, onError: (String) -> Unit)
    fun snapshot(from: Int): VoicePreview?
    suspend fun stopAndDrain(): FloatArray
    fun cancel()
}

/**
 * 16kHz 单声道内存录音器（仅在内存缓冲 PCM，最长 30 秒，停录即释）。
 */
internal class Pcm16kRecorder(stopOnSilence: Boolean) : VoiceCapture {
    @Volatile
    private var recording = false
    private var recordJob: Job? = null
    private val buffer = DictationBuffer(stopOnSilence)

    @SuppressLint("MissingPermission")
    override fun start(
        scope: CoroutineScope,
        onAutoStopped: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (recording) return
        val minBuf = AudioRecord.getMinBufferSize(
            OfflineVoicePluginManager.SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            onError("当前设备音频采样初始化失败")
            return
        }
        val bufSize = (minBuf * 2).coerceAtLeast(4096)
        val audioRecord = runCatching {
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                OfflineVoicePluginManager.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize
            )
            if (rec.state == AudioRecord.STATE_INITIALIZED) rec
            else {
                rec.release()
                AudioRecord(
                    MediaRecorder.AudioSource.MIC,
                    OfflineVoicePluginManager.SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufSize
                )
            }
        }.getOrElse {
            onError("无法打开麦克风：${it.message ?: "请检查权限"}")
            return
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            onError("麦克风未授权或被其他应用占用，请检查系统麦克风权限")
            return
        }
        recording = true
        recordJob = scope.launch(Dispatchers.IO) {
            try {
                audioRecord.startRecording()
                check(audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "麦克风未开始录音" }
                val buf = ShortArray(1600)
                while (recording && isActive) {
                    val read = audioRecord.read(buf, 0, buf.size)
                    if (!recording || !isActive) break
                    check(read >= 0) { "麦克风读取失败，请重试" }
                    if (read > 0 && buffer.append(buf, read)) {
                        recording = false
                        onAutoStopped()
                        break
                    }
                }
            } catch (cancel: CancellationException) {
                recording = false
                throw cancel
            } catch (t: Throwable) {
                recording = false
                onError("录音异常：${t.message ?: "未知错误"}")
            } finally {
                runCatching { audioRecord.stop() }
                runCatching { audioRecord.release() }
            }
        }
    }

    override suspend fun stopAndDrain(): FloatArray {
        recording = false
        recordJob?.join()
        recordJob = null
        return withContext(Dispatchers.Default) { buffer.finish() }
    }

    override fun cancel() {
        recording = false
        recordJob?.cancel()
        recordJob = null
    }

    override fun snapshot(from: Int): VoicePreview? = buffer.preview(from)
}
