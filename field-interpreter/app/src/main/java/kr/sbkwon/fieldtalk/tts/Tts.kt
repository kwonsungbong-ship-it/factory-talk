package kr.sbkwon.fieldtalk.tts

import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kr.sbkwon.fieldtalk.core.ApiException
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.apiError
import kr.sbkwon.fieldtalk.core.arr
import kr.sbkwon.fieldtalk.core.http
import kr.sbkwon.fieldtalk.core.obj
import kr.sbkwon.fieldtalk.core.parseObj
import kr.sbkwon.fieldtalk.core.pcm
import kr.sbkwon.fieldtalk.core.request
import kr.sbkwon.fieldtalk.core.str
import kr.sbkwon.fieldtalk.core.toBody
import kr.sbkwon.fieldtalk.data.Secret
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap

/** 16비트 모노 PCM. */
class TtsChunk(val pcm: ByteArray, val sampleRate: Int)

data class Voice(val id: String, val name: String)

data class TtsRequest(
    val key: String, val model: String, val text: String, val lang: Lang,
    /** 비어 있으면 엔진이 언어에 맞는 기본 목소리를 고른다. */
    val voice: String = "",
    val region: String = "",
    /** 말하기 속도. 1이 보통. */
    val speed: Float = 1f,
)

/** 새 TTS를 추가하려면 이 인터페이스를 구현하고 Registry에 등록한다. */
interface TtsEngine {
    val id: String
    val label: String
    /** null이면 키가 필요 없다 (기기 내장). */
    val secret: Secret?
    val models: List<String>
    fun stream(r: TtsRequest): Flow<TtsChunk>
    suspend fun voices(key: String, lang: Lang, region: String): List<Voice>
    fun probe(key: String, region: String): Request?
}

private const val RATE = 24_000
/** 화면에서 고르는 범위. 네 엔진이 모두 지원하는 범위 안에 있다. */
val SPEEDS = 0.7f..1.5f
private fun Float.tenths() = Math.round(this * 10) / 10.0

class CartesiaTts(private val base: String = "https://api.cartesia.ai") : TtsEngine {
    override val id = "cartesia"
    override val label = "Cartesia"
    override val secret = Secret.CARTESIA
    override val models = listOf("sonic-3.6", "sonic-latest", "sonic-3")
    private val cache = ConcurrentHashMap<String, List<Voice>>()

    private fun builder(key: String) = Request.Builder().header("Authorization", "Bearer $key").header("Cartesia-Version", "2026-08-14")
    override fun probe(key: String, region: String) = builder(key).url("$base/whoami").build()

    override fun stream(r: TtsRequest): Flow<TtsChunk> = flow {
        val voice = r.voice.ifBlank {
            voices(r.key, r.lang, "").firstOrNull()?.id ?: throw ApiException(0, "Cartesia에 ${r.lang.label} 목소리가 없습니다")
        }
        val body = buildJsonObject {
            put("model_id", r.model); put("transcript", r.text); put("language", r.lang.code)
            putJsonObject("voice") { put("id", voice) }
            putJsonObject("output_format") { put("container", "raw"); put("encoding", "pcm_s16le"); put("sample_rate", RATE) }
            if (r.speed != 1f) putJsonObject("generation_config") { put("speed", r.speed.tenths()) }
        }
        emitAll(pcm(builder(r.key).url("$base/tts/bytes").post(body.toBody()).build()).map { TtsChunk(it, RATE) })
    }

    override suspend fun voices(key: String, lang: Lang, region: String): List<Voice> = cache["$key/${lang.code}"] ?: run {
        val url = "$base/voices".toHttpUrl().newBuilder().addQueryParameter("language", lang.code).addQueryParameter("limit", "100").build()
        val list = parseObj(request(builder(key).url(url).build()))?.arr("data").orEmpty().mapNotNull { it as? JsonObject }
        fun native(o: JsonObject) = o.arr("locales").any { l -> (l as? JsonObject)?.let { it.str("locale").orEmpty().startsWith(lang.code) && it.str("is_native") == "true" } == true }
        // 서버가 언어 필터를 무시할 수도 있으므로 한 번 더 거른다.
        list.filter { it.str("language").orEmpty().startsWith(lang.code) || native(it) }
            .sortedByDescending { native(it) || it.str("language").orEmpty().startsWith(lang.code) }
            .mapNotNull { o -> o.str("id")?.let { Voice(it, o.str("name") ?: it) } }
            .also { if (it.isNotEmpty()) cache["$key/${lang.code}"] = it }
    }
}

class AzureTts(private val baseFor: (String) -> String = { "https://$it.tts.speech.microsoft.com" }) : TtsEngine {
    override val id = "azure"
    override val label = "Azure Speech"
    override val secret = Secret.AZURE
    override val models = listOf("neural")
    override fun probe(key: String, region: String) =
        Request.Builder().url("${baseFor(region)}/cognitiveservices/voices/list").header("Ocp-Apim-Subscription-Key", key).build()

    override fun stream(r: TtsRequest): Flow<TtsChunk> {
        val voice = r.voice.ifBlank { VOICES.getValue(r.lang).first().id }
        val rate = Math.round((r.speed - 1) * 100)
        val text = if (rate == 0) escape(r.text) else "<prosody rate='${if (rate > 0) "+" else ""}$rate%'>${escape(r.text)}</prosody>"
        val ssml = "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='${r.lang.locale}'>" +
            "<voice name='${escape(voice)}'>$text</voice></speak>"
        val req = Request.Builder().url("${baseFor(r.region)}/cognitiveservices/v1")
            .header("Ocp-Apim-Subscription-Key", r.key).header("X-Microsoft-OutputFormat", "raw-24khz-16bit-mono-pcm").header("User-Agent", "FieldInterpreter")
            .post(ssml.toByteArray().toRequestBody("application/ssml+xml".toMediaType())).build()
        return pcm(req).map { TtsChunk(it, RATE) }
    }

    override suspend fun voices(key: String, lang: Lang, region: String) = VOICES.getValue(lang)

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("'", "&apos;").replace("\"", "&quot;")

    private companion object {
        fun v(vararg ids: String) = ids.map { Voice(it, it.substringAfterLast('-').removeSuffix("Neural")) }
        val VOICES = mapOf(
            Lang.KO to v("ko-KR-SunHiNeural", "ko-KR-InJoonNeural"),
            Lang.EN to v("en-US-JennyNeural", "en-US-AndrewNeural"),
            Lang.VI to v("vi-VN-HoaiMyNeural", "vi-VN-NamMinhNeural"),
            Lang.ZH to v("zh-CN-XiaoxiaoNeural", "zh-CN-YunxiNeural"),
            Lang.JA to v("ja-JP-NanamiNeural", "ja-JP-KeitaNeural"),
        )
    }
}

/**
 * OpenAI의 기존 TTS 주소(/v1/audio/speech)는 2027-01-06에 종료되어 Realtime 방식을 쓴다.
 * 대화형 모델이라 문장을 그대로 읽지 않을 가능성이 있다. 정확도가 중요하면 Cartesia나 Azure를 권장.
 */
class OpenAiTts(private val base: String = "https://api.openai.com") : TtsEngine {
    override val id = "openai_tts"
    override val label = "OpenAI (Realtime)"
    override val secret = Secret.OPENAI
    override val models = listOf("gpt-realtime-2.1-mini")
    override fun probe(key: String, region: String) = Request.Builder().url("$base/v1/models").header("Authorization", "Bearer $key").build()
    override suspend fun voices(key: String, lang: Lang, region: String) =
        listOf("marin", "cedar", "coral", "sage", "alloy", "ash", "ballad", "echo", "shimmer", "verse").map { Voice(it, it) }

    override fun stream(r: TtsRequest): Flow<TtsChunk> = callbackFlow {
        val url = "$base/v1/realtime".toHttpUrl().newBuilder().addQueryParameter("model", r.model).build()
        val ws = http.newWebSocket(Request.Builder().url(url).header("Authorization", "Bearer ${r.key}").build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                // 속도는 응답이 아니라 세션 설정에만 넣을 수 있다.
                if (r.speed != 1f) webSocket.send(buildJsonObject {
                    put("type", "session.update")
                    putJsonObject("session") { put("type", "realtime"); putJsonObject("audio") { putJsonObject("output") { put("speed", r.speed.tenths()) } } }
                }.toString())
                webSocket.send(buildJsonObject {
                    put("type", "response.create")
                    putJsonObject("response") {
                        put("conversation", "none")
                        putJsonArray("output_modalities") { add("audio") }
                        put("instructions", "Read the user's text aloud exactly as written, in ${r.lang.english}. Do not translate, answer, or add anything.")
                        putJsonObject("audio") { putJsonObject("output") {
                            putJsonObject("format") { put("type", "audio/pcm"); put("rate", RATE) }
                            put("voice", r.voice.ifBlank { "marin" })
                        } }
                        putJsonArray("input") { addJsonObject {
                            put("type", "message"); put("role", "user")
                            putJsonArray("content") { addJsonObject { put("type", "input_text"); put("text", r.text) } }
                        } }
                    }
                }.toString())
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                val m = parseObj(text) ?: return
                when (m.str("type")) {
                    "response.output_audio.delta" -> m.str("delta")?.let { trySend(TtsChunk(Base64.getDecoder().decode(it), RATE)) }
                    "response.done" -> {
                        val st = m.obj("response")?.str("status")
                        if (st == "completed") close() else close(ApiException(0, "OpenAI 음성 합성 실패 ($st)"))
                    }
                    "error" -> close(ApiException(0, "OpenAI: ${m.obj("error")?.str("message")}"))
                }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                close(if (response != null && response.code != 101) apiError(response) else t)
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); close(ApiException(0, "OpenAI 연결이 끊겼습니다 ($code)")) }
        })
        awaitClose { ws.cancel() }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED)
}
