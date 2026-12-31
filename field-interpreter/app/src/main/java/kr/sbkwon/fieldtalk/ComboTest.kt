package kr.sbkwon.fieldtalk

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kr.sbkwon.fieldtalk.audio.Endpoint
import kr.sbkwon.fieldtalk.audio.Mic
import kr.sbkwon.fieldtalk.core.ApiException
import kr.sbkwon.fieldtalk.core.Glossary
import kr.sbkwon.fieldtalk.core.GlossaryEngine
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.PromptBuilder
import kr.sbkwon.fieldtalk.core.Segmenter
import kr.sbkwon.fieldtalk.core.SpeechChunker
import kr.sbkwon.fieldtalk.core.request
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.stt.SttConfig
import kr.sbkwon.fieldtalk.stt.SttEvent
import kr.sbkwon.fieldtalk.tts.TtsRequest
import java.io.File

/** 조합 하나를 처음부터 끝까지 잰 결과. 세 구간을 더하면 [total]과 정확히 같다. */
data class ComboResult(
    val name: String,
    /** 말이 끝난 순간 → 확정 문장. */
    val stt: Long = 0,
    /** 확정 문장 → 번역 첫 문장. */
    val llm: Long = 0,
    /** 번역 첫 문장 → 첫 음성 데이터. */
    val tts: Long = 0,
    val heard: String = "",
    val translated: String = "",
    val error: String? = null,
) { val total get() = stt + llm + tts }

const val CLIP_RATE = 48_000

/** 테스트용 녹음. 원문 언어마다 하나씩 기기에만 둔다. */
class ClipStore(private val dir: File) {
    private fun file(l: Lang) = File(dir, "combo-test-${l.code}.pcm")
    fun load(l: Lang): ByteArray? = file(l).takeIf { it.exists() }?.readBytes()
    fun save(l: Lang, pcm: ByteArray) = file(l).writeBytes(pcm)
}

/** 48kHz를 정수 배로 줄인다. 이웃한 샘플을 평균 내어 고음이 접히는 것을 줄인다. */
fun downsample(pcm: ByteArray, to: Int): ByteArray {
    require(CLIP_RATE % to == 0) { "지원하지 않는 샘플레이트: $to" }
    val k = CLIP_RATE / to
    val out = ByteArray(pcm.size / 2 / k * 2)
    for (i in 0 until out.size / 2) {
        var sum = 0
        for (j in 0 until k) { val p = (i * k + j) * 2; sum += (pcm[p + 1].toInt() shl 8) or (pcm[p].toInt() and 0xFF) }
        val v = sum / k
        out[2 * i] = v.toByte(); out[2 * i + 1] = (v shr 8).toByte()
    }
    return out
}

class ComboTest(
    private val registry: Registry,
    private val audio: AudioIo,
    private val secret: (Secret) -> String,
) {
    private fun now() = System.nanoTime() / 1_000_000

    /** 말을 시작해서 멈출 때까지 녹음한다. 말소리가 없으면 null. */
    suspend fun record(from: Endpoint, out: Endpoint): ByteArray? = try {
        val route = audio.apply(from, out)
        val seg = Segmenter(CLIP_RATE, silenceMs = 800, maxMs = 10_000)
        withTimeoutOrNull(15_000) { audio.mic(CLIP_RATE, route.mic).mapNotNull(seg::push).first() }
    } finally { audio.release() }

    /** 고른 목소리와 속도로 짧은 문장을 읽는다. */
    suspend fun preview(s: Settings) = try {
        val route = audio.apply(Endpoint.PHONE, s.out)
        val e = registry.tts(s)
        val key = e.secret?.let { k -> secret(k).ifBlank { throw ApiException(0, "${k.label}가 없습니다") } }.orEmpty()
        withTimeoutOrNull(30_000) {
            e.stream(request(s, SAMPLES.getValue(s.tgt), key)).collect { audio.player.write(it.pcm, it.sampleRate) }
            audio.player.drain()
        } ?: throw ApiException(0, "30초 안에 끝나지 않았습니다")
        route
    } finally { audio.player.stopNow(); audio.release() }

    private fun request(s: Settings, text: String, key: String): TtsRequest {
        val e = registry.tts(s)
        return TtsRequest(key, s.model(e.id, e.models.first()), text, s.tgt, s.voices["${e.id}/${s.tgt.code}"].orEmpty(), s.azureRegion, s.speed)
    }

    /** 기본이 아닌 모델과 속도는 이름에 넣는다. 같은 이름의 결과는 새 결과로 바뀐다. */
    fun name(s: Settings): String {
        fun part(label: String, id: String) = label + (s.models[id]?.takeIf { it.isNotBlank() }?.let { " $it" } ?: "")
        return registry.stt(s).let { part(it.label, it.id) } + " + " + registry.llm(s).let { part(it.label, it.id) } +
            " + " + registry.tts(s).let { part(it.label, it.id) } + if (s.speed == 1f) "" else " ${s.speed}배"
    }

    /** 녹음을 실제 말하는 속도로 흘려보내며 실제 통역과 같은 순서로 잰다. 폴백 없이 고른 엔진만 쓴다. */
    suspend fun run(s: Settings, glossary: Glossary, clip: ByteArray): ComboResult {
        var r = ComboResult(name(s))
        return try {
            withTimeout(60_000) { measure(s, glossary, clip) { r = it } }
            r
        } catch (e: TimeoutCancellationException) {
            r.copy(error = if (r.heard.isEmpty()) "음성인식 결과가 오지 않았습니다" else "60초 안에 끝나지 않았습니다")
        } catch (e: CancellationException) { throw e } catch (e: Exception) { r.copy(error = e.userMessage()) }
    }

    private suspend fun measure(s: Settings, glossary: Glossary, clip: ByteArray, report: (ComboResult) -> Unit) = coroutineScope {
        fun key(k: Secret) = secret(k).ifBlank { throw ApiException(0, "${k.label}가 없습니다") }
        val stt = registry.stt(s); val llm = registry.llm(s); val tts = registry.tts(s)
        val sttKey = key(stt.secret); val llmKey = key(llm.secret); val ttsKey = tts.secret?.let(::key).orEmpty()
        var r = ComboResult(name(s))
        // 실제 통역처럼 미리 연결해 둔 상태에서 잰다.
        runCatching { request(llm.probe(llmKey)) }.onFailure { if (it is CancellationException) throw it }
        runCatching { tts.voices(ttsKey, s.tgt, s.azureRegion); tts.probe(ttsKey, s.azureRegion)?.let { request(it) } }.onFailure { if (it is CancellationException) throw it }

        val terms = glossary.termsFor(s.preset)
        val pcm = downsample(clip, stt.sampleRate)
        val clock = SpeechClock()
        val ready = CompletableDeferred<Unit>()
        val final = CompletableDeferred<Pair<String, Long>>()
        val session = stt.open(SttConfig(sttKey, s.model(stt.id, stt.defaultModel), s.src, GlossaryEngine.boost(terms, s.src, 100), s.azureRegion)) { e ->
            when (e) {
                SttEvent.Ready -> ready.complete(Unit)
                is SttEvent.Final -> final.complete(e.text to now())
                is SttEvent.Closed -> ApiException(0, e.reason).let { ready.completeExceptionally(it); final.completeExceptionally(it) }
                is SttEvent.Interim -> {}
            }
        }
        val (raw, finalAt) = try {
            ready.await()
            val frame = stt.sampleRate * Mic.FRAME_MS / 1000 * 2
            val feed = launch {
                val t0 = now()
                var i = 0
                while (true) {
                    // 녹음이 끝난 뒤에는 무음을 보내 엔진이 말이 끝난 것을 알아채게 한다.
                    val f = ByteArray(frame)
                    val at = i * frame
                    if (at < pcm.size) pcm.copyInto(f, 0, at, minOf(at + frame, pcm.size))
                    clock.onFrame(f, now()); session.send(f)
                    i++
                    delay((t0 + i * Mic.FRAME_MS - now()).coerceAtLeast(0))
                }
            }
            withTimeout(clip.size / (CLIP_RATE * 2 / 1000) + 15_000L) { final.await() }.also { feed.cancel() }
        } finally { session.close() }

        val spoken = clock.take(finalAt) ?: throw ApiException(0, "녹음에서 말이 끝난 때를 찾지 못했습니다. 다시 녹음해 주세요")
        val text = GlossaryEngine.fix(raw, terms)
        r = r.copy(stt = finalAt - spoken, heard = text); report(r)

        val prompt = PromptBuilder.build(text, s.src, s.tgt, s.preset, GlossaryEngine.match(text, terms, s.src, s.tgt), emptyList())
        val chunker = SpeechChunker()
        val all = StringBuilder()
        var speech: Deferred<Long>? = null
        var askedAt = 0L
        fun say(part: String) {
            if (speech != null) return
            askedAt = now()
            speech = async { tts.stream(request(s, part, ttsKey)).first { it.pcm.isNotEmpty() }; now() }
        }
        llm.stream(llmKey, s.model(llm.id, llm.models.first()), prompt).collect { all.append(it); chunker.push(it).forEach(::say) }
        chunker.flush()?.let(::say)
        val voice = speech ?: throw ApiException(0, "번역 결과가 비어 있습니다")
        r = r.copy(llm = askedAt - finalAt, translated = PromptBuilder.clean(all.toString())); report(r)
        report(r.copy(tts = voice.await() - askedAt))
    }

    private companion object {
        val SAMPLES = mapOf(
            Lang.KO to "미드솔 샘플을 내일까지 보내 주세요.",
            Lang.EN to "Please send the midsole sample by tomorrow.",
            Lang.VI to "Vui lòng gửi mẫu đế giữa trước ngày mai.",
            Lang.ZH to "请在明天之前把中底样品寄过来。",
            Lang.JA to "ミッドソールのサンプルを明日までに送ってください。",
        )
    }
}
