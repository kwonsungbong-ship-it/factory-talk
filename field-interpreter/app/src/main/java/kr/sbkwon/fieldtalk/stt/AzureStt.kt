package kr.sbkwon.fieldtalk.stt

import com.microsoft.cognitiveservices.speech.CancellationErrorCode
import com.microsoft.cognitiveservices.speech.CancellationReason
import com.microsoft.cognitiveservices.speech.Connection
import com.microsoft.cognitiveservices.speech.PhraseListGrammar
import com.microsoft.cognitiveservices.speech.PropertyId
import com.microsoft.cognitiveservices.speech.ResultReason
import com.microsoft.cognitiveservices.speech.SpeechConfig
import com.microsoft.cognitiveservices.speech.SpeechRecognizer
import com.microsoft.cognitiveservices.speech.audio.AudioConfig
import com.microsoft.cognitiveservices.speech.audio.AudioInputStream
import com.microsoft.cognitiveservices.speech.audio.AudioStreamFormat
import kr.sbkwon.fieldtalk.data.Secret
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import kotlin.concurrent.thread

/** Azure 음성인식. 통신 규격이 공개되어 있지 않아 이 엔진만 공식 SDK를 쓴다. 키와 지역은 Azure TTS와 같이 쓴다. */
class AzureStt : SttEngine {
    override val id = "azure_stt"
    override val label = "Azure Speech"
    override val secret = Secret.AZURE
    override val defaultModel = "기본"
    override val sampleRate = 16_000

    override fun probe(key: String, region: String) = Request.Builder()
        .url("https://$region.api.cognitive.microsoft.com/sts/v1.0/issueToken")
        .header("Ocp-Apim-Subscription-Key", key).post(ByteArray(0).toRequestBody()).build()

    override fun open(cfg: SttConfig, on: (SttEvent) -> Unit): SttSession =
        try { Session(cfg, on) } catch (e: LinkageError) { throw IllegalStateException("이 기기에서는 Azure 음성인식을 쓸 수 없습니다", e) }

    private class Session(cfg: SttConfig, private val on: (SttEvent) -> Unit) : SttSession {
        private val lock = Any()
        private var closed = false
        private val config = SpeechConfig.fromSubscription(cfg.key, cfg.region).apply {
            speechRecognitionLanguage = cfg.lang.locale
            setProperty(PropertyId.Speech_SegmentationSilenceTimeoutMs, "400")
        }
        private val stream = AudioInputStream.createPushStream(AudioStreamFormat.getWaveFormatPCM(16_000, 16, 1))
        private val audio = AudioConfig.fromStreamInput(stream)
        private val rec = SpeechRecognizer(config, audio)
        private val phrases = PhraseListGrammar.fromRecognizer(rec)
        private val link = Connection.fromRecognizer(rec)

        init {
            cfg.boost.take(100).forEach(phrases::addPhrase)
            link.connected.addEventListener { _, _ -> emit(SttEvent.Ready) }
            rec.recognizing.addEventListener { _, e -> e.result.text.trim().let { if (it.isNotEmpty()) emit(SttEvent.Interim(it)) } }
            rec.recognized.addEventListener { _, e ->
                val t = e.result.text.orEmpty().trim()
                if (e.result.reason == ResultReason.RecognizedSpeech && t.isNotEmpty()) emit(SttEvent.Final(t))
            }
            rec.canceled.addEventListener { _, e -> if (e.reason == CancellationReason.Error) end(azureError(e.errorCode, e.errorDetails)) }
            link.openConnection(true)
            rec.startContinuousRecognitionAsync()
        }

        private fun emit(e: SttEvent) { if (!closed) on(e) }
        private fun end(e: SttEvent.Closed) { if (shutdown()) on(e) }
        override fun send(pcm: ByteArray) = synchronized(lock) { if (!closed) stream.write(pcm) }
        override fun close() { shutdown() }

        private fun shutdown(): Boolean {
            synchronized(lock) { if (closed) return false; closed = true }
            // SDK의 이벤트 콜백 안에서 바로 닫으면 서로를 기다리며 멈추므로 다른 스레드에서 정리한다.
            thread(name = "azure-stt-close") {
                runCatching { stream.close() }
                runCatching { rec.stopContinuousRecognitionAsync().get() }
                listOf<AutoCloseable>(phrases, link, rec, audio, config).forEach { runCatching { it.close() } }
            }
            return true
        }
    }
}

fun azureError(code: CancellationErrorCode?, details: String?): SttEvent.Closed {
    val fatal = code == CancellationErrorCode.AuthenticationFailure || code == CancellationErrorCode.Forbidden || code == CancellationErrorCode.BadRequest
    val head = when (code) {
        CancellationErrorCode.AuthenticationFailure, CancellationErrorCode.Forbidden -> "Azure 키나 지역이 맞지 않습니다"
        CancellationErrorCode.TooManyRequests -> "Azure 요청 한도를 넘었습니다"
        CancellationErrorCode.ConnectionFailure -> "Azure에 연결하지 못했습니다"
        else -> "Azure 음성인식 오류"
    }
    return SttEvent.Closed(head + if (details.isNullOrBlank()) "" else ": ${details.take(120)}", fatal)
}
