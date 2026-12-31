package kr.sbkwon.fieldtalk

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kr.sbkwon.fieldtalk.audio.*
import kr.sbkwon.fieldtalk.core.*
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.llm.LlmEngine
import kr.sbkwon.fieldtalk.stt.*
import kr.sbkwon.fieldtalk.tts.*
import okhttp3.Request
import org.junit.*
import org.junit.Assert.*
import java.util.concurrent.CopyOnWriteArrayList

class PipelineTest {
    private val played = CopyOnWriteArrayList<String>()
    private var slowPlay = 0L

    private inner class FakeAudio(bt: String?) : AudioIo {
        override val glasses = MutableStateFlow(bt)
        override suspend fun apply(mic: Endpoint, out: Endpoint) = if (glasses.value == null) Route(Endpoint.PHONE, Endpoint.PHONE) else Route(mic, out)
        override fun mic(sampleRate: Int, from: Endpoint): Flow<ByteArray> = flow { while (true) { emit(ByteArray(1280)); delay(40) } }
        override val player = object : Player {
            override suspend fun write(pcm: ByteArray, sampleRate: Int) { played += String(pcm); delay(slowPlay) }
            override suspend fun drain() {}
            override fun stopNow() {}
            override fun release() {}
        }
        override fun release() {}
    }
    private class FakeStt : SttEngine {
        override val id = "deepgram"; override val label = "f"; override val secret = Secret.DEEPGRAM; override val defaultModel = "m"; override val sampleRate = 16000
        val opens = CopyOnWriteArrayList<SttConfig>()
        @Volatile var on: (SttEvent) -> Unit = {}
        override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession {
            this.on = on; opens += cfg; on(SttEvent.Ready)
            return object : SttSession { override fun send(pcm: ByteArray) {}; override fun close() {} }
        }
        override fun probe(key: String, region: String) = Request.Builder().url("http://127.0.0.1:1/").build()
    }
    private class FakeLlm(val reply: suspend FlowCollector<String>.(String) -> Unit) : LlmEngine {
        override val id = "gemini"; override val label = "f"; override val secret = Secret.GEMINI; override val models = listOf("m")
        override fun stream(key: String, model: String, prompt: LlmPrompt) = flow { reply(prompt.user) }
        override fun probe(key: String) = Request.Builder().url("http://127.0.0.1:1/").build()
    }
    private class FakeTts(override val id: String, override val secret: Secret?, val fail: Boolean = false) : TtsEngine {
        override val label = id; override val models = listOf("m")
        override fun stream(r: TtsRequest) = flow { if (fail) throw ApiException(500, "down"); emit(TtsChunk("$id:${r.text.trim()}".toByteArray(), 24000)) }
        override suspend fun voices(key: String, lang: Lang, region: String) = emptyList<Voice>()
        override fun probe(key: String, region: String): Request? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val stt = FakeStt()
    private val settings = MutableStateFlow(Settings(tts = "cartesia"))
    private val saved = CopyOnWriteArrayList<Turn>()
    private fun make(llm: LlmEngine, cloudFails: Boolean = false, key: String = "k", bt: String? = "Glasses") = Interpreter(
        scope, FakeAudio(bt), Registry(FakeTts("android", null), listOf(stt), listOf(llm), listOf(FakeTts("cartesia", Secret.CARTESIA, cloudFails))),
        settings, MutableStateFlow(Glossary()), { key }, { saved += it })
    private suspend fun until(what: String, c: () -> Boolean) { withTimeoutOrNull(5000) { while (!c()) delay(10) } ?: fail("시간 초과: $what") }
    @After fun end() = scope.cancel()

    @Test fun playsInSpokenOrderEvenIfTranslationsFinishOutOfOrder() = runBlocking<Unit> {
        val i = make(FakeLlm { u -> if ("first" in u && "second" !in u) { delay(400); emit("One. "); emit("Two.") } else emit("Three.") })
        i.start(); until("listening") { i.state.value.phase == Phase.LISTENING }
        stt.on(SttEvent.Final("first")); stt.on(SttEvent.Final("second"))
        until("done") { played.size >= 3 }
        assertEquals("cartesia:Three.", played.last())
        until("saved") { i.state.value.turns.all { it.done && it.latency.tts != null } }
        assertEquals("One. Two.", i.state.value.turns[0].translation)
        i.stop(); until("idle") { !i.state.value.running }
    }

    @Test fun bargeInDropsQueuedSpeechButKeepsText() = runBlocking<Unit> {
        slowPlay = 300
        val i = make(FakeLlm { u -> if ("later" in u) emit("Later.") else for (n in 1..5) emit("Sentence number $n is here. ") })
        i.start(); until("listening") { i.state.value.phase == Phase.LISTENING }
        stt.on(SttEvent.Final("long")); until("speaking") { i.state.value.speaking }
        i.stopSpeaking(); val n = played.size
        delay(700); assertTrue("$played", played.size <= n + 1)
        assertTrue(i.state.value.turns[0].translation.contains("number 5"))
        stt.on(SttEvent.Final("later")); until("later") { played.last() == "cartesia:Later." }
    }

    @Test fun fallsBackToDeviceVoiceAndRetriesTransientLlmError() = runBlocking<Unit> {
        var calls = 0
        val i = make(FakeLlm { if (calls++ == 0) throw ApiException(503, "busy"); emit("OK.") }, cloudFails = true)
        i.start(); until("listening") { i.state.value.phase == Phase.LISTENING }
        stt.on(SttEvent.Final("x")); until("played") { played.isNotEmpty() }
        assertEquals("android:OK.", played[0]); assertEquals(2, calls)
        assertTrue(i.state.value.notice!!.contains("기기 음성"))
    }

    @Test fun reconnectsAndSwitchesLanguage() = runBlocking<Unit> {
        val i = make(FakeLlm { emit("x") }, bt = null)
        i.start(); until("listening") { i.state.value.phase == Phase.LISTENING }
        assertEquals(Route(Endpoint.PHONE, Endpoint.PHONE), i.state.value.route)
        stt.on(SttEvent.Closed("net", false)); until("reconnect") { stt.opens.size == 2 }
        settings.value = settings.value.copy(src = Lang.VI, tgt = Lang.KO); until("switch") { stt.opens.last().lang == Lang.VI }
        stt.on(SttEvent.Closed("bad key", true)); until("idle") { !i.state.value.running }
        assertEquals("bad key", i.state.value.notice)
        i.start(); until("restart") { i.state.value.phase == Phase.LISTENING }
    }

    @Test fun missingKeyStopsWithMessage() = runBlocking<Unit> {
        val i = make(FakeLlm { }, key = ""); i.start().join()
        assertTrue(i.state.value.notice!!.contains("Deepgram API 키가 없습니다")); assertFalse(i.state.value.running)
    }
}
