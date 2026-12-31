package kr.sbkwon.fieldtalk.stt

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kr.sbkwon.fieldtalk.core.ApiException
import kr.sbkwon.fieldtalk.core.Segmenter
import kr.sbkwon.fieldtalk.core.Vad
import kr.sbkwon.fieldtalk.core.arr
import kr.sbkwon.fieldtalk.core.bool
import kr.sbkwon.fieldtalk.core.explain
import kr.sbkwon.fieldtalk.core.obj
import kr.sbkwon.fieldtalk.core.parseObj
import kr.sbkwon.fieldtalk.core.request
import kr.sbkwon.fieldtalk.core.str
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.core.wav
import kr.sbkwon.fieldtalk.data.Secret
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okio.ByteString.Companion.toByteString
import java.util.Base64

private const val DOMAIN = "Footwear R&D, materials, tooling and factory operations meeting."

class DeepgramStt(private val base: String = "https://api.deepgram.com") : SttEngine {
    override val id = "deepgram"
    override val label = "Deepgram"
    override val secret = Secret.DEEPGRAM
    override val defaultModel = "nova-3"
    override val sampleRate = 16_000
    override fun probe(key: String, region: String) = Request.Builder().url("$base/v1/projects").header("Authorization", "Token $key").build()

    override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession {
        val url = "$base/v1/listen".toHttpUrl().newBuilder()
            .addQueryParameter("model", cfg.model).addQueryParameter("language", cfg.lang.code)
            .addQueryParameter("encoding", "linear16").addQueryParameter("sample_rate", "$sampleRate").addQueryParameter("channels", "1")
            .addQueryParameter("interim_results", "true").addQueryParameter("smart_format", "true")
            .addQueryParameter("endpointing", "300").addQueryParameter("utterance_end_ms", "1000").addQueryParameter("vad_events", "true")
            // 문서 권장량은 20~50개, 한도는 500토큰
            .apply { if (cfg.model.startsWith("nova-3")) cfg.boost.take(40).forEach { addQueryParameter("keyterm", it) } }
            .build()
        val req = Request.Builder().url(url).header("Authorization", "Token ${cfg.key}").build()
        return object : WsSession(req, on) {
            private val done = StringBuilder()
            override fun onOpened(ws: WebSocket) = emit(SttEvent.Ready)
            override fun send(pcm: ByteArray) { if (open) ws.send(pcm.toByteString()) }
            override fun goodbye(ws: WebSocket) { ws.send("""{"type":"CloseStream"}""") }

            override fun onText(ws: WebSocket, text: String) {
                val m = parseObj(text) ?: return
                when (m.str("type")) {
                    "Results" -> {
                        val t = (m.obj("channel")?.arr("alternatives")?.firstOrNull() as? JsonObject)?.str("transcript").orEmpty().trim()
                        if (m.bool("is_final")) {
                            if (t.isNotEmpty()) { if (done.isNotEmpty()) done.append(' '); done.append(t) }
                            if (m.bool("speech_final")) end() else if (done.isNotEmpty()) emit(SttEvent.Interim(done.toString()))
                        } else if (t.isNotEmpty()) emit(SttEvent.Interim("$done $t".trim()))
                    }
                    "UtteranceEnd" -> end()
                    "Error" -> fail("Deepgram: ${m.str("description") ?: m.str("message")}", false)
                }
            }
            private fun end() { val s = done.toString().trim(); done.clear(); if (s.isNotEmpty()) emit(SttEvent.Final(s)) }
        }
    }
}

class SonioxStt(
    private val wsBase: String = "https://stt-rt.soniox.com",
    private val apiBase: String = "https://api.soniox.com",
) : SttEngine {
    override val id = "soniox"
    override val label = "Soniox"
    override val secret = Secret.SONIOX
    override val defaultModel = "stt-rt-v6"
    override val sampleRate = 16_000
    override fun probe(key: String, region: String) = Request.Builder().url("$apiBase/v1/models").header("Authorization", "Bearer $key").build()

    override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession {
        // 키를 첫 메시지에 넣는 옛 방식은 2027-01-15부터 거부되므로 헤더로 보낸다.
        val req = Request.Builder().url("$wsBase/transcribe-websocket").header("Authorization", "Bearer ${cfg.key}").build()
        return object : WsSession(req, on) {
            private val done = StringBuilder()
            override fun onOpened(ws: WebSocket) {
                ws.send(buildJsonObject {
                    put("model", cfg.model); put("audio_format", "pcm_s16le"); put("sample_rate", sampleRate); put("num_channels", 1)
                    putJsonArray("language_hints") { add(cfg.lang.code) }
                    put("enable_endpoint_detection", true)
                    put("max_endpoint_delay_ms", 700)
                    putJsonObject("context") {
                        put("text", DOMAIN)
                        if (cfg.boost.isNotEmpty()) putJsonArray("terms") { cfg.boost.take(150).forEach { add(it) } }
                    }
                }.toString())
                emit(SttEvent.Ready)
            }
            override fun send(pcm: ByteArray) { if (open) ws.send(pcm.toByteString()) }
            override fun goodbye(ws: WebSocket) { ws.send("") }

            override fun onText(ws: WebSocket, text: String) {
                val m = parseObj(text) ?: return
                m.str("error_code")?.let { c ->
                    val code = c.toIntOrNull() ?: 0
                    return fail(explain(code, m.str("error_message").orEmpty()), code in listOf(400, 401, 402, 403))
                }
                val tail = StringBuilder()
                for (e in m.arr("tokens")) {
                    val o = e as? JsonObject ?: continue
                    val t = o.str("text").orEmpty()
                    when {
                        t == "<end>" || t == "<fin>" -> end()
                        o.bool("is_final") -> done.append(t)
                        else -> tail.append(t)
                    }
                }
                val now = "$done$tail".trim()
                if (now.isNotEmpty()) emit(SttEvent.Interim(now))
            }
            private fun end() { val s = done.toString().trim(); done.clear(); if (s.isNotEmpty()) emit(SttEvent.Final(s)) }
        }
    }
}

/** 말하는 동안 자막이 나오고, 말이 끝나면 앱이 직접 commit을 보내 문장을 확정한다 (이 모델에는 서버 VAD가 없다). */
class OpenAiRealtimeStt(private val base: String = "https://api.openai.com") : SttEngine {
    override val id = "openai_realtime"
    override val label = "OpenAI Realtime"
    override val secret = Secret.OPENAI
    override val defaultModel = "gpt-live-transcribe"
    override val sampleRate = 24_000
    override fun probe(key: String, region: String) = Request.Builder().url("$base/v1/models").header("Authorization", "Bearer $key").build()

    override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession {
        val req = Request.Builder().url("$base/v1/realtime?intent=transcription").header("Authorization", "Bearer ${cfg.key}").build()
        return object : WsSession(req, on) {
            private val vad = Vad()
            private var voiceMs = 0
            private var quietMs = 0
            private val items = LinkedHashMap<String, StringBuilder>()

            override fun onOpened(ws: WebSocket) {
                ws.send(buildJsonObject {
                    put("type", "session.update")
                    putJsonObject("session") {
                        put("type", "transcription")
                        putJsonObject("audio") { putJsonObject("input") {
                            putJsonObject("format") { put("type", "audio/pcm"); put("rate", sampleRate) }
                            putJsonObject("noise_reduction") { put("type", "far_field") }
                            putJsonObject("transcription") {
                                put("model", cfg.model)
                                if (cfg.model in SINGLE_LANGUAGE) put("language", cfg.lang.code)
                                else {
                                    putJsonArray("languages") { add(cfg.lang.code) }
                                    put("prompt", DOMAIN)
                                    if (cfg.boost.isNotEmpty()) putJsonArray("keywords") { cfg.boost.take(50).forEach { add(it) } }
                                }
                            }
                            put("turn_detection", JsonNull)
                        } }
                    }
                }.toString())
            }

            override fun send(pcm: ByteArray) {
                if (!open) return
                ws.send(buildJsonObject {
                    put("type", "input_audio_buffer.append"); put("audio", Base64.getEncoder().encodeToString(pcm))
                }.toString())
                val ms = pcm.size * 1000 / (sampleRate * 2)
                if (vad.isVoice(pcm)) { voiceMs += ms; quietMs = 0 } else quietMs += ms
                if (voiceMs >= 200 && quietMs >= 400) commit() else if (voiceMs < 200 && quietMs >= 400) voiceMs = 0
            }
            private fun commit() { voiceMs = 0; quietMs = 0; ws.send("""{"type":"input_audio_buffer.commit"}""") }

            override fun onText(ws: WebSocket, text: String) {
                val m = parseObj(text) ?: return
                val item = m.str("item_id").orEmpty()
                when (m.str("type")) {
                    "session.updated" -> emit(SttEvent.Ready)
                    "conversation.item.input_audio_transcription.delta" -> {
                        items.getOrPut(item) { StringBuilder() }.append(m.str("delta").orEmpty())
                        emit(SttEvent.Interim(items.values.last().toString().trim()))
                    }
                    "conversation.item.input_audio_transcription.completed" -> {
                        items.remove(item)
                        m.str("transcript")?.trim()?.takeIf { it.isNotEmpty() }?.let { emit(SttEvent.Final(it)) }
                    }
                    "conversation.item.input_audio_transcription.failed" -> items.remove(item)
                    "error" -> {
                        val e = m.obj("error")
                        val code = e?.str("code").orEmpty()
                        // 빈 버퍼 commit은 무시해도 되는 오류다.
                        if (!code.contains("commit_empty")) fail("OpenAI: ${e?.str("message")}", e?.str("type") == "invalid_request_error" || "api_key" in code)
                    }
                }
            }
        }
    }
    private companion object {
        val SINGLE_LANGUAGE = setOf("gpt-realtime-whisper", "gpt-4o-transcribe", "gpt-4o-mini-transcribe", "whisper-1")
    }
}

/** 문장이 끝난 뒤 통째로 보내는 방식. 임시 자막이 없고 느리지만 스트리밍이 불안정할 때 쓸 수 있다. */
class OpenAiWhisperStt(private val base: String = "https://api.openai.com") : SttEngine {
    override val id = "openai_whisper"
    override val label = "OpenAI Whisper (문장 단위)"
    override val secret = Secret.OPENAI
    override val defaultModel = "gpt-transcribe"
    override val sampleRate = 16_000
    override fun probe(key: String, region: String) = Request.Builder().url("$base/v1/models").header("Authorization", "Bearer $key").build()

    override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession = object : SttSession {
        private val seg = Segmenter(sampleRate)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val queue = Channel<ByteArray>(8)

        init {
            scope.launch {
                on(SttEvent.Ready)
                for (pcm in queue) {
                    try {
                        val t = parseObj(request(build(pcm)))?.str("text")?.trim().orEmpty()
                        if (t.isNotEmpty()) on(SttEvent.Final(t))
                    } catch (e: Exception) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        on(SttEvent.Closed(e.userMessage(), e is ApiException && e.code in listOf(400, 401, 403, 404)))
                        return@launch
                    }
                }
            }
        }

        private fun build(pcm: ByteArray): Request {
            val multi = cfg.model == "gpt-transcribe"
            val body = MultipartBody.Builder().setType(MultipartBody.FORM)
                .addFormDataPart("file", "a.wav", wav(pcm, sampleRate).toRequestBody("audio/wav".toMediaType()))
                .addFormDataPart("model", cfg.model)
                .addFormDataPart(if (multi) "languages[]" else "language", cfg.lang.code)
                .addFormDataPart("prompt", if (multi) DOMAIN else (listOf(DOMAIN) + cfg.boost.take(40)).joinToString(" "))
                .apply { if (multi) cfg.boost.take(50).forEach { addFormDataPart("keywords[]", it) } }
                .build()
            return Request.Builder().url("$base/v1/audio/transcriptions").header("Authorization", "Bearer ${cfg.key}").post(body).build()
        }

        override fun send(pcm: ByteArray) { seg.push(pcm)?.let { queue.trySend(it) } }
        override fun close() { scope.cancel() }
    }
}
