package kr.sbkwon.fieldtalk.core

import kotlinx.serialization.Serializable

/**
 * 구간별 지연. 모두 ms.
 * stt: 말이 끝난 순간 → 확정 자막 / llm: 번역 요청 → 첫 토큰 / tts: 합성 요청 → 첫 소리 데이터
 * total: 말이 끝난 순간 → 스피커로 첫 소리를 내보낸 순간
 */
@Serializable
data class Latency(val stt: Long? = null, val llm: Long? = null, val tts: Long? = null, val total: Long? = null) {
    companion object { const val GOAL_MS = 1500L }
}

@Serializable
data class Turn(
    val id: Long,
    val at: Long,
    val src: Lang,
    val tgt: Lang,
    val raw: String,
    val source: String,
    val translation: String = "",
    val terms: List<String> = emptyList(),
    val latency: Latency = Latency(),
    val done: Boolean = false,
    val error: String? = null,
    val engines: String = "",
)

data class LatencyStats(val count: Int, val median: Long, val p90: Long, val withinGoal: Int)

fun latencyStats(turns: List<Turn>): LatencyStats? {
    val t = turns.mapNotNull { it.latency.total }.sorted()
    if (t.isEmpty()) return null
    fun pct(p: Double) = t[(Math.ceil(p * t.size).toInt() - 1).coerceIn(0, t.size - 1)]
    return LatencyStats(t.size, pct(0.5), pct(0.9), t.count { it <= Latency.GOAL_MS } * 100 / t.size)
}
