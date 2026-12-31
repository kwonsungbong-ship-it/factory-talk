package kr.sbkwon.fieldtalk

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kr.sbkwon.fieldtalk.audio.Endpoint
import kr.sbkwon.fieldtalk.audio.Player
import kr.sbkwon.fieldtalk.audio.Route
import kr.sbkwon.fieldtalk.core.ApiException
import kr.sbkwon.fieldtalk.core.Glossary
import kr.sbkwon.fieldtalk.core.GlossaryEngine
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.Latency
import kr.sbkwon.fieldtalk.core.PromptBuilder
import kr.sbkwon.fieldtalk.core.SpeechChunker
import kr.sbkwon.fieldtalk.core.Turn
import kr.sbkwon.fieldtalk.core.Vad
import kr.sbkwon.fieldtalk.core.request
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.stt.SttConfig
import kr.sbkwon.fieldtalk.stt.SttEvent
import kr.sbkwon.fieldtalk.tts.TtsChunk
import kr.sbkwon.fieldtalk.tts.TtsEngine
import kr.sbkwon.fieldtalk.tts.TtsRequest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

enum class Phase { IDLE, CONNECTING, LISTENING, RECONNECTING }

data class LiveState(
    val phase: Phase = Phase.IDLE,
    val route: Route? = null,
    val interim: String = "",
    val turns: List<Turn> = emptyList(),
    val speaking: Boolean = false,
    /** 사용자에게 보여 줄 안내나 오류. */
    val notice: String? = null,
) {
    val running get() = phase != Phase.IDLE
}

/** 마이크와 스피커. 테스트에서는 가짜로 바꿔 끼운다. */
interface AudioIo {
    val glasses: StateFlow<String?>
    suspend fun apply(mic: Endpoint, out: Endpoint): Route
    fun mic(sampleRate: Int, from: Endpoint): Flow<ByteArray>
    val player: Player
    fun release()
}

/** 말이 끝난 시각을 추정한다. 지연 측정의 출발점. */
class SpeechClock(private val vad: Vad = Vad()) {
    private var lastVoice = 0L
    private var ended = 0L
    private var used = 0L

    @Synchronized fun onFrame(pcm: ByteArray, now: Long) {
        if (!vad.isVoice(pcm)) return
        // 200ms 넘게 쉬었다가 다시 말하면 앞 문장은 거기서 끝난 것이다.
        if (lastVoice > 0 && now - lastVoice > 200) ended = lastVoice
        lastVoice = now
    }

    /** 방금 확정된 문장이 끝난 시각. 소음 때문에 알 수 없으면 null. */
    @Synchronized fun take(now: Long): Long? {
        val t = if (now - lastVoice > 200) lastVoice else ended
        if (t <= used) return null
        used = t
        return t
    }
}

/** STT → 번역 → TTS를 잇는 중심부. 세 엔진은 서로를 모르고, 설정에서 고른 것을 문장마다 가져다 쓴다. */
class Interpreter(
    private val scope: CoroutineScope,
    private val io: AudioIo,
    private val registry: Registry,
    private val settings: StateFlow<Settings>,
    private val glossary: StateFlow<Glossary>,
    private val secret: (Secret) -> String,
    private val onTurn: (Turn) -> Unit,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private val _state = MutableStateFlow(LiveState())
    val state: StateFlow<LiveState> = _state

    private class Segment(val epoch: Int, val audio: Channel<TtsChunk>, val requestedAt: Long) {
        lateinit var job: Job
        /** 첫 소리 데이터가 도착한 시각. 앞 문장 재생을 기다린 시간은 TTS 지연에 넣지 않는다. */
        @Volatile var firstAt = 0L
    }
    private class Speech(val turnId: Long, val spokenAt: Long?, val segments: Channel<Segment>)

    /** STT 연결을 새로 맺어야 하는 설정들. 번역과 TTS 엔진은 다음 문장부터 바로 바뀐다. */
    private data class SessionKey(
        val src: Lang, val tgt: Lang, val preset: String, val mic: Endpoint, val out: Endpoint,
        val stt: String, val model: String, val glasses: String?, val glossary: Glossary, val region: String,
    )

    private var run: Job? = null
    private val ids = AtomicLong(System.currentTimeMillis())
    /** 중단 버튼을 누를 때마다 1 증가. 옛 번호의 음성은 모두 버린다. */
    private val epoch = AtomicInteger()
    @Volatile private var ttsScope: CoroutineScope? = null
    @Volatile private var mutedUntil = 0L

    /** 이미 돌고 있으면 그 작업을 돌려준다. 통역이 끝나면 작업도 끝난다. */
    @Synchronized fun start(): Job {
        run?.let { if (it.isActive) return it }
        val previous = run
        return scope.launch {
            previous?.join() // 직전 정지의 뒷정리가 끝난 뒤에 시작한다
            try {
                _state.update { LiveState(phase = Phase.CONNECTING, turns = it.turns) }
                coroutineScope {
                    val speech = Channel<Speech>(Channel.UNLIMITED)
                    val tts = CoroutineScope(coroutineContext + SupervisorJob(coroutineContext[Job]))
                    ttsScope = tts
                    launch { speaker(speech) }
                    launch { warmUp() }
                    combine(settings, glossary, io.glasses) { s, g, bt ->
                        val e = registry.stt(s)
                        SessionKey(s.src, s.tgt, s.preset, s.mic, s.out, e.id, s.model(e.id, e.defaultModel), bt, g, if (e.secret == Secret.AZURE) s.azureRegion else "")
                    }.distinctUntilChanged().collectLatest { listen(it, this, tts, speech) }
                }
            } catch (e: Fatal) {
                _state.update { it.copy(notice = e.message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(notice = e.userMessage()) }
            } finally {
                epoch.incrementAndGet()
                io.player.stopNow()
                io.release()
                ttsScope = null
                _state.update { it.copy(phase = Phase.IDLE, interim = "", speaking = false, route = null) }
            }
        }.also { run = it }
    }

    private companion object { const val RECONNECT = "다시 연결하는 중" }

    private class Fatal(message: String) : Exception(message)

    @Synchronized fun stop() { run?.cancel() }

    /** TTS 즉시 중단. 번역 자막은 계속 나온다. */
    fun stopSpeaking() {
        epoch.incrementAndGet()
        io.player.stopNow()
        _state.update { it.copy(speaking = false) }
    }

    fun clearTurns() = _state.update { it.copy(turns = emptyList()) }
    fun dismissNotice() = _state.update { it.copy(notice = null) }
    private fun notice(s: String) = _state.update { it.copy(notice = s) }

    // ---------- 듣기 ----------

    private suspend fun listen(k: SessionKey, runScope: CoroutineScope, tts: CoroutineScope, speech: Channel<Speech>) {
        val engine = registry.stt.first { it.id == k.stt }
        val key = secret(engine.secret)
        if (key.isBlank()) throw Fatal("${engine.secret.label}가 없습니다. 엔진 탭에서 입력하세요")
        _state.update { it.copy(phase = Phase.CONNECTING, interim = "") }
        val route = io.apply(k.mic, k.out)
        _state.update { it.copy(route = route) }
        if (route != Route(k.mic, k.out)) notice("안경을 쓸 수 없어 폰으로 대신합니다 (마이크: ${name(route.mic)}, 스피커: ${name(route.out)})")

        val cfg = SttConfig(key, k.model, k.src, GlossaryEngine.boost(k.glossary.termsFor(k.preset), k.src, 100), k.region)
        var wait = 500L
        while (true) {
            val openedAt = now()
            val clock = SpeechClock()
            val closed = CompletableDeferred<SttEvent.Closed>()
            val session = engine.open(cfg) { e ->
                when (e) {
                    SttEvent.Ready -> _state.update { it.copy(phase = Phase.LISTENING, notice = it.notice?.takeUnless { n -> n.startsWith(RECONNECT) }) }
                    is SttEvent.Interim -> _state.update { it.copy(interim = e.text) }
                    is SttEvent.Final -> onFinal(e.text, clock.take(now()), k, runScope, tts, speech)
                    is SttEvent.Closed -> closed.complete(e)
                }
            }
            val end = try {
                coroutineScope {
                    val mic = launch {
                        try {
                            io.mic(engine.sampleRate, route.mic).collect { pcm ->
                                // 폰 스피커로 통역을 내보내는 동안에는 자기 목소리를 다시 통역하지 않게 무음을 보낸다.
                                if (route.out == Endpoint.PHONE && (_state.value.speaking || now() < mutedUntil)) session.send(ByteArray(pcm.size))
                                else { clock.onFrame(pcm, now()); session.send(pcm) }
                            }
                        } catch (e: CancellationException) { throw e } catch (e: Exception) {
                            closed.complete(SttEvent.Closed(e.userMessage(), true))
                        }
                    }
                    closed.await().also { mic.cancel() }
                }
            } finally { session.close() }
            if (end.fatal) throw Fatal(end.reason)
            _state.update { it.copy(phase = Phase.RECONNECTING, interim = "", notice = "$RECONNECT: ${end.reason}") }
            // 붙자마자 끊기는 서버에 쉬지 않고 다시 붙지 않도록, 오래 유지된 연결이었을 때만 대기 시간을 되돌린다.
            if (now() - openedAt > 10_000) wait = 500L
            delay(wait)
            wait = (wait * 2).coerceAtMost(8_000)
        }
    }

    private fun name(e: Endpoint) = if (e == Endpoint.GLASSES) "안경" else "폰"

    // ---------- 번역 ----------

    private fun onFinal(raw: String, spokenAt: Long?, k: SessionKey, runScope: CoroutineScope, tts: CoroutineScope, speech: Channel<Speech>) {
        val finalAt = now()
        val terms = k.glossary.termsFor(k.preset)
        val text = GlossaryEngine.fix(raw, terms)
        val matches = GlossaryEngine.match(text, terms, k.src, k.tgt)
        val s = settings.value
        val llm = registry.llm(s)
        val recent = _state.value.turns.filter { it.done && it.error == null }.takeLast(2).map { it.source to it.translation }
        val turn = Turn(
            id = ids.incrementAndGet(), at = System.currentTimeMillis(), src = k.src, tgt = k.tgt, raw = raw, source = text,
            terms = matches.map { if (it.found == it.target) it.found else "${it.found} → ${it.target}" }, latency = Latency(stt = spokenAt?.let { finalAt - it }),
            engines = "${k.stt} / ${llm.id} / ${s.tts}",
        )
        _state.update { it.copy(interim = "", turns = (it.turns + turn).takeLast(200)) }
        // 번역이 끝나는 순서와 상관없이 말한 순서대로 소리가 나가도록 먼저 줄을 세운다.
        val out = Speech(turn.id, spokenAt, Channel(Channel.UNLIMITED))
        speech.trySend(out)
        val myEpoch = epoch.get()

        runScope.launch {
            val chunker = SpeechChunker()
            fun say(part: String) { if (epoch.get() == myEpoch) out.segments.trySend(synthesize(part, k.tgt, myEpoch, tts)) }
            try {
                val key = secret(llm.secret)
                if (key.isBlank()) throw ApiException(0, "${llm.secret.label}가 없습니다")
                val prompt = PromptBuilder.build(text, k.src, k.tgt, k.preset, matches, recent)
                val sb = StringBuilder()
                var attempt = 0
                while (true) {
                    val t0 = now()
                    try {
                        llm.stream(key, s.model(llm.id, llm.models.first()), prompt).collect { d ->
                            if (sb.isEmpty()) edit(turn.id) { it.copy(latency = it.latency.copy(llm = now() - t0)) }
                            sb.append(d)
                            edit(turn.id) { it.copy(translation = PromptBuilder.clean(sb.toString())) }
                            chunker.push(d).forEach(::say)
                        }
                        break
                    } catch (e: java.io.IOException) {
                        // 첫 글자가 나오기 전의 일시적 오류만 한 번 다시 시도한다.
                        val transient = e !is ApiException || e.code == 429 || e.code >= 500
                        if (sb.isNotEmpty() || !transient || attempt++ > 0) throw e
                        delay(300)
                    }
                }
                chunker.flush()?.let(::say)
                if (sb.isBlank()) throw ApiException(0, "번역 결과가 비어 있습니다")
                edit(turn.id) { it.copy(done = true) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                edit(turn.id) { it.copy(done = true, error = e.userMessage()) }
            } finally {
                out.segments.close()
                _state.value.turns.firstOrNull { it.id == turn.id }?.let(onTurn)
            }
        }
    }

    private fun edit(id: Long, f: (Turn) -> Turn) =
        _state.update { st -> st.copy(turns = st.turns.map { if (it.id == id) f(it) else it }) }

    // ---------- 말하기 ----------

    /** 재생 차례를 기다리지 않고 바로 합성을 시작한다. 클라우드 TTS가 실패하면 기기 TTS로 대신한다. */
    private fun synthesize(text: String, lang: Lang, epoch: Int, scope: CoroutineScope): Segment {
        val out = Channel<TtsChunk>(Channel.UNLIMITED)
        val s = settings.value
        val seg = Segment(epoch, out, now())
        seg.job = scope.launch {
            var got = false
            suspend fun play(e: TtsEngine) = e.stream(
                TtsRequest(e.secret?.let(secret).orEmpty(), s.model(e.id, e.models.first()), text, lang, s.voices["${e.id}/${lang.code}"].orEmpty(), s.azureRegion, s.speed)
            ).collect { if (!got) { got = true; seg.firstAt = now() }; out.send(it) }

            try {
                val e = registry.tts(s)
                try {
                    if (e.secret != null && secret(e.secret!!).isBlank()) throw ApiException(0, "${e.secret!!.label}가 없습니다")
                    play(e)
                } catch (x: CancellationException) { throw x } catch (x: Exception) {
                    if (got || e === registry.offlineTts) throw x
                    notice("${e.label} 대신 기기 음성을 씁니다: ${x.userMessage()}")
                    play(registry.offlineTts)
                }
            } catch (x: CancellationException) { throw x } catch (x: Exception) {
                notice("음성을 만들지 못했습니다: ${x.userMessage()}")
            } finally { out.close() }
        }
        return seg
    }

    private suspend fun speaker(queue: Channel<Speech>) {
        for (sp in queue) {
            var first = true
            for (seg in sp.segments) {
                for (c in seg.audio) {
                    if (seg.epoch != epoch.get()) break
                    if (first) {
                        first = false
                        val t = now()
                        _state.update { it.copy(speaking = true) }
                        edit(sp.turnId) { it.copy(latency = it.latency.copy(tts = seg.firstAt - seg.requestedAt, total = sp.spokenAt?.let { a -> t - a })) }
                    }
                    io.player.write(c.pcm, c.sampleRate)
                }
                if (seg.epoch != epoch.get()) seg.job.cancel()
            }
            if (!first) {
                io.player.drain()
                mutedUntil = now() + 300 // 스피커 잔향
                _state.update { it.copy(speaking = false) }
                _state.value.turns.firstOrNull { it.id == sp.turnId }?.let(onTurn)
            }
        }
    }

    /** 첫 문장이 느리지 않도록 번역과 TTS 서버에 미리 연결해 둔다. 실패해도 상관없다. */
    private suspend fun warmUp() = coroutineScope {
        val s = settings.value
        val llm = registry.llm(s)
        val tts = registry.tts(s)
        launch { runCatching { secret(llm.secret).takeIf { it.isNotBlank() }?.let { request(llm.probe(it)) } } }
        launch {
            runCatching {
                val key = tts.secret?.let(secret).orEmpty()
                if (tts.secret == null || key.isNotBlank()) {
                    tts.voices(key, s.tgt, s.azureRegion)
                    tts.probe(key, s.azureRegion)?.let { request(it) }
                }
            }
        }
        Unit
    }
}
