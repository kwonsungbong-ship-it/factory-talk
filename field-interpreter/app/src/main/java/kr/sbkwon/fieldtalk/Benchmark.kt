package kr.sbkwon.fieldtalk

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withTimeout
import kr.sbkwon.fieldtalk.core.GlossaryEngine
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.PromptBuilder
import kr.sbkwon.fieldtalk.core.request
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.core.Glossary
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.stt.OpenAiWhisperStt
import kr.sbkwon.fieldtalk.stt.SttConfig
import kr.sbkwon.fieldtalk.stt.SttEvent
import kr.sbkwon.fieldtalk.tts.TtsRequest
import okhttp3.Request

enum class Stage(val title: String, val metric: String) {
    STT("STT", "연결 준비"), LLM("번역 LLM", "첫 토큰"), TTS("TTS", "첫 음성")
}

data class BenchResult(
    val stage: Stage, val id: String, val label: String, val model: String,
    /** 서버 왕복 시간. */
    val rtt: Long? = null,
    /** STT는 연결 후 준비까지, LLM은 첫 토큰, TTS는 첫 음성 데이터까지. */
    val first: Long? = null,
    val error: String? = null,
    val noKey: Boolean = false,
    val running: Boolean = false,
)

/** 등록된 엔진마다 짧은 요청을 보내 속도를 잰다. 키가 있는 엔진만 호출하며 문장 하나 분량의 요금이 든다. */
class Benchmark(private val registry: Registry, private val secret: (Secret) -> String) {

    fun run(s: Settings, glossary: Glossary): Flow<List<BenchResult>> = flow {
        val rows = (registry.stt.map { BenchResult(Stage.STT, it.id, it.label, s.model(it.id, it.defaultModel), noKey = secret(it.secret).isBlank()) } +
            registry.llm.map { BenchResult(Stage.LLM, it.id, it.label, s.model(it.id, it.models.first()), noKey = secret(it.secret).isBlank()) } +
            registry.tts.map { e -> BenchResult(Stage.TTS, e.id, e.label, s.model(e.id, e.models.first()), noKey = e.secret?.let { secret(it).isBlank() } ?: false) }).toMutableList()
        emit(rows.toList())
        // 서로 대역폭을 나눠 쓰면 값이 흔들리므로 하나씩 잰다.
        for (i in rows.indices) {
            if (rows[i].noKey) continue
            rows[i] = rows[i].copy(running = true); emit(rows.toList())
            rows[i] = measure(rows[i], s, glossary); emit(rows.toList())
        }
    }

    private suspend fun measure(row: BenchResult, s: Settings, glossary: Glossary): BenchResult {
        var rtt: Long? = null
        return try {
            withTimeout(20_000) {
                val first = when (row.stage) {
                    Stage.STT -> {
                        val e = registry.stt.first { it.id == row.id }
                        val key = secret(e.secret)
                        rtt = rtt(e.probe(key, s.azureRegion))
                        if (e is OpenAiWhisperStt) null else {
                            val ready = CompletableDeferred<String?>()
                            val t0 = now()
                            val session = e.open(SttConfig(key, row.model, s.src, region = s.azureRegion)) {
                                if (it is SttEvent.Ready) ready.complete(null) else if (it is SttEvent.Closed) ready.complete(it.reason)
                            }
                            try { ready.await()?.let { error(it) }; now() - t0 } finally { session.close() }
                        }
                    }
                    Stage.LLM -> {
                        val e = registry.llm.first { it.id == row.id }
                        val key = secret(e.secret)
                        rtt = rtt(e.probe(key))
                        val (src, tgt, text) = SAMPLE
                        val m = GlossaryEngine.match(text, glossary.termsFor("footwear_material"), src, tgt)
                        val prompt = PromptBuilder.build(text, src, tgt, "footwear_material", m, emptyList())
                        val t0 = now()
                        e.stream(key, row.model, prompt).first { it.isNotBlank() }
                        now() - t0
                    }
                    Stage.TTS -> {
                        val e = registry.tts.first { it.id == row.id }
                        val key = e.secret?.let(secret).orEmpty()
                        rtt = e.probe(key, s.azureRegion)?.let { rtt(it) }
                        val voice = s.voices["${e.id}/en"] ?: e.voices(key, Lang.EN, s.azureRegion).firstOrNull()?.id.orEmpty()
                        val t0 = now()
                        e.stream(TtsRequest(key, row.model, "Please check the sample.", Lang.EN, voice, s.azureRegion)).first { it.pcm.isNotEmpty() }
                        now() - t0
                    }
                }
                row.copy(rtt = rtt, first = first, running = false)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            row.copy(rtt = rtt, running = false, error = "20초 안에 응답이 없습니다")
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            row.copy(rtt = rtt, running = false, error = if (e is NoSuchElementException) "빈 응답" else e.userMessage())
        }
    }

    /** 첫 요청은 연결 협상이 섞이므로 버리고 두 번째 값을 쓴다. */
    private suspend fun rtt(req: Request): Long {
        request(req)
        val t0 = now()
        request(req)
        return now() - t0
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        val SAMPLE = Triple(Lang.KO, Lang.EN, "미드솔 경도를 다시 확인해 주세요.")
    }
}
