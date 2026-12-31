package kr.sbkwon.fieldtalk.tts

import android.content.Context
import android.media.AudioFormat
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kr.sbkwon.fieldtalk.core.ApiException
import kr.sbkwon.fieldtalk.core.Lang
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * 기기 내장 TTS. 스피커로 바로 말하게 하지 않고 합성 데이터를 받아 공통 재생기로 보낸다.
 * 그래야 출력 경로 선택과 즉시 중단이 다른 엔진과 똑같이 동작한다.
 */
class AndroidTts(private val context: Context) : TtsEngine {
    override val id = "android"
    override val label = "Android 기본 (오프라인)"
    override val secret = null
    override val models = listOf("기기 설정")
    override fun probe(key: String, region: String): Request? = null
    override suspend fun voices(key: String, lang: Lang, region: String) = emptyList<Voice>()

    private class Job { val out = Channel<TtsChunk>(Channel.UNLIMITED); @Volatile var rate = 22_050; @Volatile var format = AudioFormat.ENCODING_PCM_16BIT }

    private val jobs = ConcurrentHashMap<String, Job>()
    private val seq = AtomicInteger()
    private val ready = CompletableDeferred<Boolean>()
    private val tts: TextToSpeech by lazy {
        TextToSpeech(context.applicationContext) { ready.complete(it == TextToSpeech.SUCCESS) }.also { t ->
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String) {}
                override fun onBeginSynthesis(id: String, rate: Int, format: Int, channels: Int) { jobs[id]?.let { it.rate = rate; it.format = format } }
                override fun onAudioAvailable(id: String, audio: ByteArray) {
                    val j = jobs[id] ?: return
                    if (j.format == AudioFormat.ENCODING_PCM_16BIT) j.out.trySend(TtsChunk(audio, j.rate))
                }
                override fun onDone(id: String) { jobs[id]?.out?.close() }
                override fun onStop(id: String, interrupted: Boolean) { jobs[id]?.out?.close() }
                @Deprecated("Deprecated in Java") override fun onError(id: String) = onError(id, -1)
                override fun onError(id: String, code: Int) { jobs[id]?.out?.close(ApiException(0, "기본 TTS 오류 ($code)")) }
            })
        }
    }

    override fun stream(r: TtsRequest): Flow<TtsChunk> = flow {
        val t = tts
        if (!ready.await()) throw ApiException(0, "기기에 TTS 엔진이 없습니다")
        val id = "u${seq.incrementAndGet()}"
        val job = Job()
        val file = File(context.cacheDir, "tts_$id.wav")
        jobs[id] = job
        try {
            // 언어 설정과 요청 사이에 다른 문장이 끼어들지 않게 묶는다.
            synchronized(this@AndroidTts) {
                if (t.setLanguage(Locale.forLanguageTag(r.lang.locale)) < TextToSpeech.LANG_AVAILABLE)
                    throw ApiException(0, "기기에 ${r.lang.label} 음성 데이터가 없습니다. 휴대폰의 TTS 설정에서 내려받으세요")
                t.setSpeechRate(r.speed)
                if (t.synthesizeToFile(r.text, Bundle(), file, id) != TextToSpeech.SUCCESS) throw ApiException(0, "기본 TTS가 요청을 거부했습니다")
            }
            for (c in job.out) emit(c)
        } finally {
            jobs.remove(id)
            file.delete()
        }
    }
}
