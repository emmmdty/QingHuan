package com.tuanji.bookkeeping.voice

import kotlin.math.sqrt

internal class VoicePreview(val samples: FloatArray, val complete: Boolean)

/**
 * 单次 16 kHz 听写的内存缓冲。按采样数计时，识别线程繁忙不影响录音和停录。
 * 20 ms 一帧，用最近两秒较安静帧的电平估计底噪，连续三帧越过阈值才计作说话。
 */
internal class DictationBuffer(private val stopOnSilence: Boolean) {
    private val audio = FloatArray(RATE * 30)
    private val levels = IntArray(100)
    private val sorted = IntArray(levels.size)
    private var frames = 0
    private var size = 0
    private var loudFrames = 0
    private var lastSpeech = 0
    private var lastPause = 0
    private var previewEnd = 0
    private var threshold = MIN_RMS

    @Synchronized
    fun append(samples: ShortArray, count: Int): Boolean {
        for (i in 0 until count) {
            audio[size++] = samples[i] / 32768f
            if (size % FRAME == 0) {
                measureFrame()
                val silent = if (lastSpeech == 0) size >= RATE * 6 else size - lastSpeech >= RATE * 2
                if (stopOnSilence && silent) return true
            }
            if (size == audio.size) return true
        }
        return false
    }

    private fun measureFrame() {
        var sum = 0.0
        var energy = 0.0
        for (i in size - FRAME until size) {
            val value = audio[i].toDouble()
            sum += value
            energy += value * value
        }
        val mean = sum / FRAME
        val rms = (32768 * sqrt((energy / FRAME - mean * mean).coerceAtLeast(0.0))).toInt()
        levels[frames++ % levels.size] = rms
        if (frames % 10 == 0) {
            val n = minOf(frames, levels.size)
            levels.copyInto(sorted, endIndex = n)
            sorted.sort(0, n)
            threshold = maxOf(MIN_RMS, sorted[n / 10] * 2)
            // 启动时持续的空调等底噪不能触发更短的句尾计时。
            if (frames == 10 && sorted[n - 1] < threshold) lastSpeech = 0
        }
        loudFrames = if (rms >= threshold) loudFrames + 1 else 0
        if (loudFrames >= 3) lastSpeech = size
        if (lastSpeech > 0 && size - lastSpeech == RATE * 3 / 10) lastPause = size
    }

    /** 优先在停顿处分段。只预览新增语音，单段不超过六秒，结束时仍校正整句。 */
    @Synchronized
    fun preview(from: Int): VoicePreview? {
        if (lastSpeech <= from) return null
        val limit = from + RATE * 6
        val end = when {
            lastPause in (from + RATE * 3)..limit -> lastPause
            else -> minOf(size, lastSpeech + RATE / 4, limit)
        }
        val complete = end == limit || end == lastPause
        if (end <= previewEnd || end - from < RATE / 4) return null
        previewEnd = end
        return VoicePreview(audio.copyOfRange(from, end), complete)
    }

    @Synchronized
    fun finish(): FloatArray {
        val end = if (lastSpeech == 0) 0 else minOf(size, lastSpeech + RATE / 4)
        return audio.copyOf(end)
    }

    private companion object {
        const val RATE = OfflineVoicePluginManager.SAMPLE_RATE
        const val FRAME = RATE / 50
        const val MIN_RMS = 90
    }
}
