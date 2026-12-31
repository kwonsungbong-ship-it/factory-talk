package kr.sbkwon.fieldtalk

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.runBlocking
import kr.sbkwon.fieldtalk.audio.*
import kr.sbkwon.fieldtalk.core.*
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.llm.LlmEngine
import kr.sbkwon.fieldtalk.stt.*
import kr.sbkwon.fieldtalk.tts.*
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 지연을 아는 가짜 엔진으로 측정값이 맞는지 확인한다. */
class ComboTestTest {
    private fun req() = Request.Builder().url("http://127.0.0.1:1/").build()
    private fun pcm(ms: Int, amp: Int) = ByteArray(CLIP_RATE * ms / 1000 * 2).also { b ->
        for (i in 0 until b.size / 2) { val v = (amp * sin(2 * PI * 300 * i / CLIP_RATE)).toInt(); b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte() }
    }
    /** 소리가 멈추고 [quiet]ms 지나면 문장을 확정한다. */
    private class Stt(val quiet: Int, val fail: Boolean = false) : SttEngine {
        override val id = "deepgram"; override val label = "S"; override val secret = Secret.DEEPGRAM; override val defaultModel = "m"; override val sampleRate = 16000
        override fun probe(key: String, region: String) = Request.Builder().url("http://127.0.0.1:1/").build()
        override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession {
            if (fail) on(SttEvent.Closed("키 거부", true)) else on(SttEvent.Ready)
            return object : SttSession {
                var heard = false; var q = 0
                override fun send(pcm: ByteArray) {
                    if (Vad.rms(pcm) > 500) { heard = true; q = 0 } else if (heard) { q += 40; if (q >= quiet) { heard = false; on(SttEvent.Final("페바 샘플")) } }
                }
                override fun close() {}
            }
        }
    }
    private inner class Llm : LlmEngine {
        override val id = "gemini"; override val label = "L"; override val secret = Secret.GEMINI; override val models = listOf("m")
        override fun stream(key: String, model: String, prompt: LlmPrompt) = flow { delay(200); emit("Hello. "); delay(500); emit("Bye.") }
        override fun probe(key: String) = req()
    }
    private var asked: TtsRequest? = null
    private inner class Tts : TtsEngine {
        override val id = "cartesia"; override val label = "T"; override val secret = Secret.CARTESIA; override val models = listOf("m")
        override fun stream(r: TtsRequest) = flow { asked = r; delay(100); emit(TtsChunk(ByteArray(2), 24000)); delay(5000) }
        override suspend fun voices(key: String, lang: Lang, region: String) = emptyList<Voice>()
        override fun probe(key: String, region: String): Request? = null
    }
    private val audio = object : AudioIo {
        var released = 0
        override val glasses = MutableStateFlow<String?>(null)
        override suspend fun apply(mic: Endpoint, out: Endpoint) = Route(Endpoint.PHONE, Endpoint.PHONE)
        override fun mic(sampleRate: Int, from: Endpoint) = (List(10) { pcm(40, 20) } + List(20) { pcm(40, 8000) } + List(40) { pcm(40, 20) }).asFlow()
        override val player = object : Player { override suspend fun write(pcm: ByteArray, sampleRate: Int) {}; override suspend fun drain() {}; override fun stopNow() {}; override fun release() {} }
        override fun release() { released++ }
    }
    private fun combo(stt: Stt, key: String = "k") = ComboTest(Registry(Tts(), listOf(stt), listOf(Llm()), listOf(Tts())), audio) { key }

    @Test fun measuresEachStageWithoutWaitingForTheWholeTranslation() = runBlocking<Unit> {
        val g = Glossary(presets = mapOf("general" to Preset(terms = listOf(Term("p", "PEBA", regexFix = mapOf("페바" to "PEBA"))))))
        val r = combo(Stt(400)).run(Settings(speed = 1.2f), g, pcm(300, 20) + pcm(800, 8000) + pcm(100, 20))
        assertNull(r.error)
        assertTrue("$r", r.stt in 360..520); assertTrue("$r", r.llm in 190..300); assertTrue("$r", r.tts in 90..200)
        assertEquals("PEBA 샘플", r.heard); assertEquals("Hello. Bye.", r.translated)
        assertEquals("Hello.", asked!!.text); assertEquals(1.2f, asked!!.speed)
    }

    @Test fun nameTellsModelsApart() {
        val c = combo(Stt(400))
        assertEquals("S + L + T", c.name(Settings()))
        assertEquals("S + L big + T 1.2배", c.name(Settings(models = mapOf("gemini" to "big"), speed = 1.2f)))
    }

    @Test fun reportsErrors() = runBlocking<Unit> {
        assertTrue(combo(Stt(400), "").run(Settings(), Glossary(), pcm(100, 20)).error!!.contains("Deepgram API 키가 없습니다"))
        assertEquals("키 거부", combo(Stt(400, true)).run(Settings(), Glossary(), pcm(100, 20)).error)
    }

    @Test fun recordsOneSentenceAndReleasesAudio() = runBlocking<Unit> {
        val c = combo(Stt(400)).record(Endpoint.PHONE, Endpoint.PHONE)!!
        assertTrue(c.size / (CLIP_RATE * 2 / 1000) in 1500..2200); assertEquals(1, audio.released)
    }

    @Test fun downsampleKeepsLengthAndLevel() {
        val a = pcm(1000, 8000)
        for (rate in listOf(16000, 24000)) downsample(a, rate).let { assertEquals(rate * 2, it.size); assertEquals(Vad.rms(a), Vad.rms(it), 60.0) }
    }
}
