package kr.sbkwon.fieldtalk

import com.microsoft.cognitiveservices.speech.CancellationErrorCode
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.toList
import kr.sbkwon.fieldtalk.core.*
import kr.sbkwon.fieldtalk.llm.*
import kr.sbkwon.fieldtalk.stt.*
import kr.sbkwon.fieldtalk.tts.*
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.*
import okio.Buffer
import okio.ByteString
import org.junit.*
import org.junit.Assert.*
import java.util.Base64
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** 문서에서 확인한 형식의 가짜 서버로 요청과 해석을 확인한다. 실제 서비스 호출은 아니다. */
class AdapterTest {
    private val server = MockWebServer()
    private val base get() = server.url("/").toString().trimEnd('/')
    private val p = LlmPrompt("SYS", "USER")
    @Before fun up() = server.start()
    @After fun down() = server.shutdown()

    private fun sse(vararg d: String) = MockResponse().setHeader("Content-Type", "text/event-stream").setBody(d.joinToString("") { "data: $it\n\n" })
    private fun body(): kotlinx.serialization.json.JsonObject = server.takeRequest(3, TimeUnit.SECONDS)!!.let { last = it; parseObj(it.body.readUtf8())!! }
    private lateinit var last: RecordedRequest

    @Test fun openAiLlm() = runBlocking {
        server.enqueue(sse("""{"choices":[{"delta":{"role":"assistant","content":""}}]}""", """{"choices":[{"delta":{"content":"Hel"}}]}""", """{"choices":[{"delta":{"content":"lo"}}]}""", """{"choices":[]}""", "[DONE]"))
        assertEquals(listOf("Hel", "lo"), OpenAiLlm(base).stream("k", "gpt-6-luna", p).toList())
        val b = body()
        assertEquals("none", b.str("reasoning_effort")); assertEquals("Bearer k", last.getHeader("Authorization"))
        server.enqueue(sse("[DONE]")); OpenAiLlm(base).stream("k", "gpt-4o-mini", p).toList()
        assertNull(body().str("reasoning_effort"))
    }

    @Test fun anthropicLlm() = runBlocking {
        val ok = sse("""{"type":"message_start","message":{}}""", """{"type":"content_block_delta","index":0,"delta":{"type":"thinking_delta","thinking":"no"}}""",
            """{"type":"content_block_delta","index":1,"delta":{"type":"text_delta","text":"Hi"}}""", """{"type":"message_delta","delta":{"stop_reason":"end_turn"}}""", """{"type":"message_stop"}""")
        server.enqueue(ok); assertEquals(listOf("Hi"), AnthropicLlm(base).stream("k", "claude-haiku-5-5", p).toList())
        assertEquals("disabled", body().obj("thinking")?.str("type")); assertEquals("k", last.getHeader("x-api-key"))
        server.enqueue(ok); AnthropicLlm(base).stream("k", "claude-sonnet-5-6", p).toList()
        body().let { assertNull(it.obj("thinking")); assertEquals("low", it.obj("output_config")?.str("effort")) }
        server.enqueue(ok); AnthropicLlm(base).stream("k", "claude-sonnet-5-5", p).toList()
        assertEquals("between_tools", body().obj("thinking")?.str("type"))
        server.enqueue(sse("""{"type":"message_delta","delta":{"stop_reason":"refusal"}}"""))
        assertTrue(runCatching { AnthropicLlm(base).stream("k", "claude-haiku-5-5", p).toList() }.exceptionOrNull() is ApiException)
    }

    @Test fun geminiLlm() = runBlocking {
        server.enqueue(sse("""{"candidates":[{"content":{"parts":[{"text":"x","thought":true},{"text":"Xin "}]}}]}""", """{"candidates":[{"content":{"parts":[{"text":"chào"}]},"finishReason":"STOP"}]}""", """{"candidates":[{"finishReason":"STOP"}]}"""))
        assertEquals("Xin chào", GeminiLlm(base).stream("k", "gemini-3.5-flash-lite", p).toList().joinToString(""))
        val b = body()
        assertEquals("minimal", b.obj("generationConfig")?.obj("thinkingConfig")?.str("thinkingLevel"))
        assertFalse(last.path!!.contains("key=")); assertEquals("k", last.getHeader("x-goog-api-key"))
    }

    @Test fun errorIsReadable() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"message":"bad key"}}"""))
        val e = runCatching { OpenAiLlm(base).stream("SECRETKEY", "gpt-6-luna", p).toList() }.exceptionOrNull()!!
        assertTrue(e.userMessage().contains("API 키가 거부") && e.userMessage().contains("bad key") && !e.userMessage().contains("SECRETKEY"))
    }

    @Test fun cancelReturnsQuickly() = runBlocking {
        server.enqueue(MockResponse().setHeadersDelay(3, TimeUnit.SECONDS).setBody("x"))
        val j = launch(Dispatchers.Default) { OpenAiLlm(base).stream("k", "gpt-6-luna", p).toList() }
        delay(400); val t0 = System.currentTimeMillis(); j.cancelAndJoin()
        assertTrue(System.currentTimeMillis() - t0 < 1000)
    }

    @Test fun cartesiaPicksNativeVoiceAndKeepsSamplesWhole() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"data":[{"id":"en1","name":"E","language":"en"},{"id":"vi1","name":"V","language":"vi"}]}"""))
        val pcm = ByteArray(20001) { it.toByte() }
        server.enqueue(MockResponse().setChunkedBody(Buffer().write(pcm), 777))
        val out = CartesiaTts(base).stream(TtsRequest("k", "sonic-3.6", "chào", Lang.VI)).toList()
        assertTrue(out.all { it.pcm.size % 2 == 0 && it.sampleRate == 24000 })
        assertArrayEquals(pcm.copyOf(20000), out.fold(ByteArray(0)) { a, c -> a + c.pcm })
        server.takeRequest(); val b = body()
        assertEquals("vi1", b.obj("voice")?.str("id")); assertEquals("vi", b.str("language"))
    }

    @Test fun speechSpeedReachesEachEngine() = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(10))))
        CartesiaTts(base).stream(TtsRequest("k", "sonic-3.6", "hi", Lang.EN, voice = "v", speed = 1.2f)).toList()
        assertEquals("1.2", body().obj("generation_config")?.str("speed"))
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(10))))
        AzureTts { base }.stream(TtsRequest("k", "neural", "hi", Lang.EN, region = "r", speed = 0.8f)).toList()
        assertTrue(server.takeRequest().body.readUtf8().contains("<prosody rate='-20%'>hi</prosody>"))
        ws(onText = { w, t -> if ("response.create" in t) w.send("""{"type":"response.done","response":{"status":"completed"}}""") })
        OpenAiTts(base).stream(TtsRequest("k", "m", "hi", Lang.EN, speed = 1.3f)).toList()
        assertEquals("1.3", parseObj(got.poll() as String)!!.obj("session")!!.obj("audio")!!.obj("output")!!.str("speed"))
    }

    @Test fun azureSttErrors() {
        assertTrue(azureError(CancellationErrorCode.AuthenticationFailure, "x").fatal)
        assertFalse(azureError(CancellationErrorCode.ConnectionFailure, null).fatal)
        assertEquals("https://koreacentral.api.cognitive.microsoft.com/sts/v1.0/issueToken", AzureStt().probe("k", "koreacentral").url.toString())
    }

    @Test fun azureEscapesSsml() = runBlocking {
        server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(100))))
        AzureTts { base }.stream(TtsRequest("k", "neural", "A&B <5>", Lang.KO, region = "koreacentral")).toList()
        val r = server.takeRequest()
        val s = r.body.readUtf8()
        assertTrue(s.contains("A&amp;B &lt;5&gt;") && s.contains("ko-KR-SunHiNeural"))
        assertEquals("application/ssml+xml", r.getHeader("Content-Type"))
    }

    // ---- WebSocket ----

    private val got = LinkedBlockingQueue<Any>()
    private fun ws(onOpen: (WebSocket) -> Unit = {}, onText: (WebSocket, String) -> Unit = { _, _ -> }) = server.enqueue(MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) = onOpen(webSocket)
        override fun onMessage(webSocket: WebSocket, text: String) { got.add(text); onText(webSocket, text) }
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) { got.add(bytes) }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null) }
    }))
    private val events = LinkedBlockingQueue<SttEvent>()
    private fun next() = events.poll(5, TimeUnit.SECONDS)
    private fun cfg(model: String) = SttConfig("k", model, Lang.KO, listOf("PEBA", "미드솔 폼"))

    @Test fun deepgram() {
        fun res(t: String, f: Boolean, sf: Boolean) = """{"type":"Results","is_final":$f,"speech_final":$sf,"channel":{"alternatives":[{"transcript":"$t"}]}}"""
        ws({ it.send(res("미드", false, false)); it.send(res("미드솔은", true, false)); it.send(res("좋", false, false)); it.send(res("좋아요", true, true)); it.send("""{"type":"UtteranceEnd"}""") })
        val s = DeepgramStt(base).open(cfg("nova-3"), events::add)
        assertEquals(listOf(SttEvent.Ready, SttEvent.Interim("미드"), SttEvent.Interim("미드솔은"), SttEvent.Interim("미드솔은 좋"), SttEvent.Final("미드솔은 좋아요")), List(5) { next() })
        s.send(ByteArray(4)); assertEquals(4, (got.poll(3, TimeUnit.SECONDS) as ByteString).size)
        s.close(); assertNull(events.poll(500, TimeUnit.MILLISECONDS))
        val r = server.takeRequest()
        assertEquals("Token k", r.getHeader("Authorization"))
        assertEquals(listOf("PEBA", "미드솔 폼"), r.requestUrl!!.queryParameterValues("keyterm"))
    }

    @Test fun badKeyIsFatal() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"err_msg":"Invalid credentials."}"""))
        DeepgramStt(base).open(cfg("nova-3"), events::add)
        val c = next() as SttEvent.Closed
        assertTrue(c.fatal && c.reason.contains("API 키가 거부")); assertNull(events.poll(300, TimeUnit.MILLISECONDS))
    }

    @Test fun soniox() {
        ws(onText = { w, _ ->
            w.send("""{"tokens":[{"text":"안녕","is_final":true},{"text":"하세","is_final":false}]}""")
            w.send("""{"tokens":[{"text":"하세요","is_final":true},{"text":"<end>","is_final":true},{"text":"네","is_final":false}]}""")
            w.send("""{"tokens":[],"error_code":503,"error_message":"busy"}""")
        })
        SonioxStt(base, base).open(cfg("stt-rt-v6"), events::add)
        assertEquals(listOf(SttEvent.Ready, SttEvent.Interim("안녕하세"), SttEvent.Final("안녕하세요"), SttEvent.Interim("네")), List(4) { next() })
        assertFalse((next() as SttEvent.Closed).fatal)
        val first = parseObj(got.poll() as String)!!
        assertNull(first.str("api_key")); assertEquals("Bearer k", server.takeRequest().getHeader("Authorization"))
    }

    @Test fun openAiRealtimeCommitsAfterSilence() {
        ws(onText = { w, t -> when {
            "session.update" in t -> w.send("""{"type":"session.updated"}""")
            "buffer.commit" in t -> {
                w.send("""{"type":"conversation.item.input_audio_transcription.delta","item_id":"i","delta":"안녕"}""")
                w.send("""{"type":"conversation.item.input_audio_transcription.completed","item_id":"i","transcript":"안녕하세요"}""")
            }
        } })
        val s = OpenAiRealtimeStt(base).open(cfg("gpt-live-transcribe"), events::add)
        assertEquals(SttEvent.Ready, next())
        val loud = ByteArray(1920) { if (it % 2 == 1) (if (it / 40 % 2 == 0) 30 else -30).toByte() else 0 }
        repeat(10) { s.send(ByteArray(1920)) }; repeat(10) { s.send(loud) }; repeat(12) { s.send(ByteArray(1920)) }
        assertEquals(SttEvent.Interim("안녕"), next()); assertEquals(SttEvent.Final("안녕하세요"), next())
        s.close()
        assertEquals(1, got.count { it is String && "buffer.commit" in it })
    }

    @Test fun openAiTtsRealtime() = runBlocking {
        val b64 = Base64.getEncoder().encodeToString(ByteArray(480))
        ws(onText = { w, _ -> w.send("""{"type":"response.output_audio.delta","delta":"$b64"}"""); w.send("""{"type":"response.done","response":{"status":"completed"}}""") })
        assertEquals(480, OpenAiTts(base).stream(TtsRequest("k", "gpt-realtime-2.1-mini", "hi", Lang.EN)).toList().single().pcm.size)
    }
}
