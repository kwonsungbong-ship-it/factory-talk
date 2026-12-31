package kr.sbkwon.fieldtalk.llm

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.transform
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kr.sbkwon.fieldtalk.core.ApiException
import kr.sbkwon.fieldtalk.core.LlmPrompt
import kr.sbkwon.fieldtalk.core.arr
import kr.sbkwon.fieldtalk.core.bool
import kr.sbkwon.fieldtalk.core.obj
import kr.sbkwon.fieldtalk.core.sse
import kr.sbkwon.fieldtalk.core.str
import kr.sbkwon.fieldtalk.core.toBody
import kr.sbkwon.fieldtalk.data.Secret
import okhttp3.Request

/** 새 번역 엔진을 추가하려면 이 인터페이스를 구현하고 Registry에 등록한다. */
interface LlmEngine {
    val id: String
    val label: String
    val secret: Secret
    /** 첫 번째가 기본값. 화면에서 직접 입력할 수도 있다. */
    val models: List<String>
    /** 번역문 조각을 생기는 대로 내보낸다. */
    fun stream(key: String, model: String, prompt: LlmPrompt): Flow<String>
    fun probe(key: String): Request
}

private const val MAX_TOKENS = 1024

class OpenAiLlm(private val base: String = "https://api.openai.com") : LlmEngine {
    override val id = "openai"
    override val label = "OpenAI"
    override val secret = Secret.OPENAI
    // gpt-4o-mini는 2027-01-14 종료. 공식 대체 모델이 gpt-6-luna.
    override val models = listOf("gpt-6-luna", "gpt-5.4-mini", "gpt-4o-mini")
    override fun probe(key: String) = Request.Builder().url("$base/v1/models").header("Authorization", "Bearer $key").build()

    override fun stream(key: String, model: String, prompt: LlmPrompt): Flow<String> {
        val body = buildJsonObject {
            put("model", model); put("stream", true); put("max_completion_tokens", MAX_TOKENS)
            // 추론을 끄지 않으면 첫 토큰이 크게 늦어진다. gpt-4 계열은 이 항목 자체를 거부한다.
            if (!model.startsWith("gpt-4")) put("reasoning_effort", "none")
            putJsonArray("messages") {
                addJsonObject { put("role", "system"); put("content", prompt.system) }
                addJsonObject { put("role", "user"); put("content", prompt.user) }
            }
        }
        val req = Request.Builder().url("$base/v1/chat/completions").header("Authorization", "Bearer $key").post(body.toBody()).build()
        return sse(req).transform { m ->
            m.obj("error")?.let { throw ApiException(0, "OpenAI: ${it.str("message")}") }
            (m.arr("choices").firstOrNull() as? JsonObject)?.obj("delta")?.str("content")?.let { if (it.isNotEmpty()) emit(it) }
        }
    }
}

class AnthropicLlm(private val base: String = "https://api.anthropic.com") : LlmEngine {
    override val id = "anthropic"
    override val label = "Anthropic Claude"
    override val secret = Secret.ANTHROPIC
    override val models = listOf("claude-haiku-5-5", "claude-sonnet-5-5", "claude-sonnet-5-6")
    private fun builder(key: String) = Request.Builder().header("x-api-key", key).header("anthropic-version", "2026-10-21")
    override fun probe(key: String) = builder(key).url("$base/v1/models?limit=1").build()

    override fun stream(key: String, model: String, prompt: LlmPrompt): Flow<String> {
        val sonnet55 = model.startsWith("claude-sonnet-5-5")
        val sonnet56 = model.startsWith("claude-sonnet-5-6")
        val body = buildJsonObject {
            put("model", model); put("stream", true); put("max_tokens", MAX_TOKENS)
            // 사고 과정을 끄는 방법이 모델마다 다르다. Sonnet 5.6은 끌 수 없어 effort만 낮춘다.
            when {
                sonnet55 -> putJsonObject("thinking") { put("type", "between_tools") }
                !sonnet56 -> putJsonObject("thinking") { put("type", "disabled") }
            }
            if (!model.contains("haiku-4-5")) putJsonObject("output_config") { put("effort", "low") }
            if (sonnet55 || sonnet56) put("fallbacks", "default")
            put("system", prompt.system)
            putJsonArray("messages") { addJsonObject { put("role", "user"); put("content", prompt.user) } }
        }
        val req = builder(key).url("$base/v1/messages")
            .apply { if (sonnet55 || sonnet56) header("anthropic-beta", "server-side-fallback-2026-07-01") }
            .post(body.toBody()).build()
        return sse(req).transform { m ->
            when (m.str("type")) {
                "content_block_delta" -> m.obj("delta")?.takeIf { it.str("type") == "text_delta" }?.str("text")?.let { emit(it) }
                "message_delta" -> if (m.obj("delta")?.str("stop_reason") == "refusal") throw ApiException(0, "모델이 이 문장의 번역을 거부했습니다")
                "error" -> throw ApiException(0, "Claude: ${m.obj("error")?.str("message")}")
            }
        }
    }
}

class GeminiLlm(private val base: String = "https://generativelanguage.googleapis.com") : LlmEngine {
    override val id = "gemini"
    override val label = "Google Gemini"
    override val secret = Secret.GEMINI
    override val models = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-3.8-flash")
    // 키를 주소에 넣으면 로그에 남을 수 있으므로 헤더로 보낸다.
    override fun probe(key: String) = Request.Builder().url("$base/v1beta/models?pageSize=1").header("x-goog-api-key", key).build()

    override fun stream(key: String, model: String, prompt: LlmPrompt): Flow<String> {
        val body = buildJsonObject {
            putJsonObject("systemInstruction") { putJsonArray("parts") { addJsonObject { put("text", prompt.system) } } }
            putJsonArray("contents") {
                addJsonObject { put("role", "user"); putJsonArray("parts") { addJsonObject { put("text", prompt.user) } } }
            }
            putJsonObject("generationConfig") {
                put("maxOutputTokens", MAX_TOKENS)
                putJsonObject("thinkingConfig") {
                    when {
                        model.startsWith("gemini-2.5") -> put("thinkingBudget", 0)
                        model.contains("lite") -> put("thinkingLevel", "minimal")
                        else -> put("thinkingLevel", "low") // 최신 Flash는 minimal을 거부한다
                    }
                }
            }
        }
        val req = Request.Builder().url("$base/v1beta/models/$model:streamGenerateContent?alt=sse").header("x-goog-api-key", key).post(body.toBody()).build()
        return sse(req).transform { m ->
            m.obj("error")?.let { throw ApiException(0, "Gemini: ${it.str("message")}") }
            m.obj("promptFeedback")?.str("blockReason")?.let { throw ApiException(0, "Gemini가 이 문장을 차단했습니다 ($it)") }
            (m.arr("candidates").firstOrNull() as? JsonObject)?.obj("content")?.arr("parts")?.forEach { p ->
                val o = p as? JsonObject ?: return@forEach
                if (!o.bool("thought")) o.str("text")?.let { if (it.isNotEmpty()) emit(it) }
            }
        }
    }
}
