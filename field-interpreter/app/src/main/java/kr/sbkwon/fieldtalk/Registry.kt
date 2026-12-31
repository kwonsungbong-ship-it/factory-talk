package kr.sbkwon.fieldtalk

import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.llm.AnthropicLlm
import kr.sbkwon.fieldtalk.llm.GeminiLlm
import kr.sbkwon.fieldtalk.llm.LlmEngine
import kr.sbkwon.fieldtalk.llm.OpenAiLlm
import kr.sbkwon.fieldtalk.stt.AzureStt
import kr.sbkwon.fieldtalk.stt.DeepgramStt
import kr.sbkwon.fieldtalk.stt.OpenAiRealtimeStt
import kr.sbkwon.fieldtalk.stt.OpenAiWhisperStt
import kr.sbkwon.fieldtalk.stt.SonioxStt
import kr.sbkwon.fieldtalk.stt.SttEngine
import kr.sbkwon.fieldtalk.tts.AzureTts
import kr.sbkwon.fieldtalk.tts.CartesiaTts
import kr.sbkwon.fieldtalk.tts.OpenAiTts
import kr.sbkwon.fieldtalk.tts.TtsEngine

/** 쓸 수 있는 엔진 목록. 새 엔진은 여기에 한 줄만 추가하면 화면과 벤치마크에도 나타난다. */
class Registry(
    /** 오프라인 폴백. */
    val offlineTts: TtsEngine,
    val stt: List<SttEngine> = listOf(DeepgramStt(), OpenAiRealtimeStt(), OpenAiWhisperStt(), SonioxStt(), AzureStt()),
    val llm: List<LlmEngine> = listOf(GeminiLlm(), OpenAiLlm(), AnthropicLlm()),
    cloudTts: List<TtsEngine> = listOf(CartesiaTts(), AzureTts(), OpenAiTts()),
) {
    val tts: List<TtsEngine> = cloudTts + offlineTts

    fun stt(s: Settings) = stt.firstOrNull { it.id == s.stt } ?: stt.first()
    fun llm(s: Settings) = llm.firstOrNull { it.id == s.llm } ?: llm.first()
    fun tts(s: Settings) = tts.firstOrNull { it.id == s.tts } ?: tts.first()
}

fun Settings.model(engineId: String, default: String) = models[engineId]?.takeIf { it.isNotBlank() } ?: default
