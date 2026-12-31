package com.tuanji.bookkeeping

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.tuanji.bookkeeping.data.model.AppThemeId
import com.tuanji.bookkeeping.ui.components.ChatDictation
import com.tuanji.bookkeeping.ui.components.VoiceMode
import com.tuanji.bookkeeping.voice.VoiceCapture
import com.tuanji.bookkeeping.voice.DictationBuffer
import com.tuanji.bookkeeping.voice.VoicePreview
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import com.tuanji.bookkeeping.ui.theme.CartoonIconCatalog
import com.tuanji.bookkeeping.voice.OfflineVoicePluginManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePluginAndThemeTest {
    private class Recording : VoiceCapture {
        lateinit var timeout: () -> Unit
        lateinit var fail: (String) -> Unit
        var stops = 0
        var cancelled = false
        override fun start(scope: CoroutineScope, onAutoStopped: () -> Unit, onError: (String) -> Unit) {
            timeout = onAutoStopped
            fail = onError
        }
        override fun snapshot(from: Int) = VoicePreview(floatArrayOf(.5f), complete = false)
        override suspend fun stopAndDrain(): FloatArray {
            stops++
            return floatArrayOf(.5f, .6f)
        }
        override fun cancel() { cancelled = true }
    }

    private val quiet = ShortArray(1600)
    private val speech = ShortArray(1600) { if (it % 2 == 0) 2400 else -2400 }

    @Test
    fun tapWaitsSixSecondsBeforeSpeechAndDoesNotDecodeSilence() {
        val buffer = DictationBuffer(true)
        repeat(59) { assertFalse(buffer.append(quiet, quiet.size)) }
        assertEquals(null, buffer.preview(0))
        assertTrue(buffer.append(quiet, quiet.size))
        assertTrue(buffer.finish().isEmpty())
    }

    @Test
    fun constantBackgroundSoundDoesNotShortenInitialWait() {
        val buffer = DictationBuffer(true)
        val fan = ShortArray(1600) { if (it % 2 == 0) 180 else -180 }
        repeat(59) { assertFalse(buffer.append(fan, fan.size)) }
        assertTrue(buffer.append(fan, fan.size))
        assertTrue(buffer.finish().isEmpty())
    }

    @Test
    fun pauseOfTwoSecondsStopsTapOnlyAndNewSpeechRestartsTheTimer() {
        for (tap in listOf(false, true)) {
            val buffer = DictationBuffer(tap)
            repeat(8) { assertFalse(buffer.append(quiet, quiet.size)) }
            repeat(2) {
                repeat(6) { assertFalse(buffer.append(speech, speech.size)) }
                repeat(19) { assertFalse(buffer.append(quiet, quiet.size)) }
            }
            assertEquals(tap, buffer.append(quiet, quiet.size))
            assertEquals(16_000 * 39 / 10 + 4_000, buffer.finish().size)
        }
    }

    @Test
    fun previewBreaksAtPauseSkipsIdleAudioAndCapsLongSpeech() {
        val buffer = DictationBuffer(false)
        repeat(4) { assertFalse(buffer.append(quiet, quiet.size)) }
        repeat(4) {
            repeat(7) { assertFalse(buffer.append(speech, speech.size)) }
            repeat(2) { assertFalse(buffer.append(quiet, quiet.size)) }
        }
        assertFalse(buffer.append(quiet, quiet.size))
        val first = requireNotNull(buffer.preview(0))
        assertTrue(first.complete)
        assertEquals(41 * 1600, first.samples.size)
        assertEquals(null, buffer.preview(first.samples.size))
        repeat(10) {
            repeat(6) { assertFalse(buffer.append(speech, speech.size)) }
            assertFalse(buffer.append(quiet, quiet.size))
        }
        val second = requireNotNull(buffer.preview(first.samples.size))
        assertTrue(second.complete)
        assertEquals(6 * 16000, second.samples.size)
        assertTrue(buffer.finish().size > first.samples.size + second.samples.size)
    }

    @Test
    fun holdKeepsThirtySecondLimitAndBriefClicksDoNotCountAsSpeech() {
        val buffer = DictationBuffer(false)
        assertFalse(buffer.append(speech, 320))
        assertFalse(buffer.append(quiet, 1280))
        repeat(298) { assertFalse(buffer.append(quiet, quiet.size)) }
        assertTrue(buffer.append(quiet, quiet.size))
        assertTrue(buffer.finish().isEmpty())
    }

    private suspend fun until(check: () -> Boolean) {
        withTimeout(3_000) { while (!check()) delay(2) }
    }

    @Test
    fun voicePreviewReplacesSelectionAndFinalCorrectsItOnce() = runBlocking {
        val source = Recording()
        val original = TextFieldValue("昨天午餐XX元", TextRange(4, 6))
        val voice = ChatDictation(this, mutableStateOf(original), { source },
            { Result.success(if (it.size == 1) "三" else "35.8") }, 10)
        voice.start(VoiceMode.HOLD)
        until { voice.input.text == "昨天午餐三元" }
        assertTrue(voice.busy)
        voice.stop()
        voice.stop()
        until { !voice.busy }
        assertEquals("昨天午餐35.8元", voice.input.text)
        assertEquals(TextRange(8), voice.input.selection)
        assertEquals(1, source.stops)
    }

    @Test
    fun tapTimeoutAndStaleCallbacksNeverStopTheNextRecording() = runBlocking {
        val first = Recording()
        val second = Recording()
        val sources = listOf(first, second).iterator()
        val voice = ChatDictation(this, mutableStateOf(TextFieldValue()), { sources.next() },
            { Result.success("车费") })
        voice.start(VoiceMode.TAP)
        voice.start(VoiceMode.HOLD)
        assertEquals(VoiceMode.TAP, voice.mode)
        first.timeout()
        until { !voice.busy }
        voice.start(VoiceMode.TAP)
        first.timeout()
        first.fail("过期")
        delay(10)
        assertEquals(VoiceMode.TAP, voice.mode)
        second.fail("麦克风不可用")
        until { !voice.busy }
        assertTrue(second.cancelled)
        assertEquals("车费", voice.input.text)
        assertEquals("麦克风不可用", voice.notice)
    }

    @Test
    fun stoppingCancelsPendingPreviewAndSilenceKeepsOriginalText() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val never = CompletableDeferred<Unit>()
        val original = TextFieldValue("原文", TextRange(2))
        val voice = ChatDictation(this, mutableStateOf(original), { Recording() }, { pcm ->
            if (pcm.size == 1) {
                started.complete(Unit)
                never.await()
            }
            Result.success("")
        }, 10)
        voice.start(VoiceMode.TAP)
        withTimeout(3_000) { started.await() }
        voice.stop()
        until { !voice.busy }
        assertEquals(original, voice.input)
        assertTrue(voice.notice.orEmpty().contains("没听清"))
    }

    @Test
    fun cancelledPreviewCannotOverwriteSubsequentEdits() = runBlocking {
        val original = TextFieldValue("早餐", TextRange(2))
        val voice = ChatDictation(this, mutableStateOf(original), { Recording() }, { Result.success("豆浆") }, 10)
        voice.start(VoiceMode.HOLD)
        until { voice.input.text == "早餐豆浆" }
        voice.cancel()
        assertEquals(original, voice.input)
        voice.input = TextFieldValue("午餐")
        delay(30)
        assertEquals("午餐", voice.input.text)
        assertFalse(voice.busy)
    }


    @Test
    fun cleanTranscript_stripsSenseVoiceMetaTagsAndNormalizesSpaces() {
        val raw = "<|zh|><|NEUTRAL|><|Speech|><|withitn|>  午饭牛肉面   28.5元 微信付  "
        assertEquals("午饭牛肉面 28.5元 微信付", OfflineVoicePluginManager.cleanTranscript(raw))
        assertEquals("", OfflineVoicePluginManager.cleanTranscript("<|nospeech|>   "))
        assertEquals("", OfflineVoicePluginManager.cleanTranscript(null))
    }

    @Test
    fun formatBytes_formatsReadableMbValues() {
        assertEquals("0 MB", OfflineVoicePluginManager.formatBytes(0L))
        assertEquals("2.5 MB", OfflineVoicePluginManager.formatBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("228 MB", OfflineVoicePluginManager.formatBytes(228L * 1024L * 1024L))
    }

    @Test
    fun builtInThemes_matchFourIndependentApprovedDirections() {
        val ids = AppThemeId.entries.map { it.name }
        assertEquals(
            listOf("YUNXIU_JADE", "XUANTIAN_STAR", "SUJIAN_SCROLL", "QINGBI_GLASS"),
            ids
        )
        assertFalse(AppThemeId.YUNXIU_JADE.isDark)
        assertTrue(AppThemeId.XUANTIAN_STAR.isDark)
        assertFalse(AppThemeId.SUJIAN_SCROLL.isDark)
        assertFalse(AppThemeId.QINGBI_GLASS.isDark)
    }

    @Test
    fun vectorIconCatalog_coversAllRegisteredKeysAndFallbacksSafely() {
        assertTrue(CartoonIconCatalog.allIcons.size >= 80)
        CartoonIconCatalog.allIcons.forEach { def ->
            assertNotNull(CartoonIconCatalog.vectorFor(def.key))
        }
        assertNotNull(CartoonIconCatalog.vectorFor("pending_help"))
        assertNotNull(CartoonIconCatalog.vectorFor("unknown_custom_key"))
    }
}
