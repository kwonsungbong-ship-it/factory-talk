package kr.sbkwon.fieldtalk.core

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 단순 음량 기반 음성 감지. 배경 소음 수준을 계속 추적하므로 공장 소음에서도 상대적으로 동작한다.
 * 용도: (1) 지연 측정의 기준인 '말이 끝난 순간', (2) 스트리밍을 지원하지 않는 Whisper용 구간 나누기.
 */
class Vad(private val ratio: Double = 2.5, private val minRms: Double = 250.0) {
    private var noise = 150.0

    fun isVoice(pcm: ByteArray, len: Int = pcm.size): Boolean {
        val r = rms(pcm, len)
        val voice = r > max(minRms, noise * ratio)
        // 조용할 때는 빠르게, 말할 때는 아주 천천히 따라간다 (계속되는 기계 소음에 적응).
        noise = if (r < noise) noise * 0.9 + r * 0.1 else min(noise * (if (voice) 1.003 else 1.03) + 0.5, r)
        noise = max(noise, 20.0)
        return voice
    }

    companion object {
        fun rms(pcm: ByteArray, len: Int = pcm.size): Double {
            val n = len / 2
            if (n == 0) return 0.0
            var sum = 0.0
            for (i in 0 until n) {
                val v = ((pcm[2 * i + 1].toInt() shl 8) or (pcm[2 * i].toInt() and 0xFF)).toDouble()
                sum += v * v
            }
            return sqrt(sum / n)
        }
    }
}

/** 16비트 모노 PCM을 말 단위로 자른다. */
class Segmenter(
    private val sampleRate: Int,
    private val silenceMs: Int = 500,
    private val minVoiceMs: Int = 250,
    private val maxMs: Int = 15_000,
    private val vad: Vad = Vad(),
) {
    private val pre = ArrayDeque<ByteArray>()
    private var preMs = 0
    private val seg = java.io.ByteArrayOutputStream()
    private var voiceMs = 0
    private var quietMs = 0
    private var active = false

    /** 한 구간이 끝나면 그 PCM을 돌려준다. */
    fun push(pcm: ByteArray): ByteArray? {
        val ms = pcm.size * 1000 / (sampleRate * 2)
        val voice = vad.isVoice(pcm)
        if (!active) {
            pre.addLast(pcm); preMs += ms
            while (preMs > 300 && pre.size > 1) preMs -= pre.removeFirst().size * 1000 / (sampleRate * 2)
            if (!voice) return null
            active = true; voiceMs = ms; quietMs = 0
            pre.forEach(seg::write); pre.clear(); preMs = 0
            return null
        }
        seg.write(pcm)
        if (voice) { voiceMs += ms; quietMs = 0 } else quietMs += ms
        val tooLong = seg.size() >= maxMs * sampleRate / 1000 * 2
        return if (quietMs >= silenceMs || tooLong) end() else null
    }

    fun end(): ByteArray? {
        val out = seg.toByteArray().takeIf { active && voiceMs >= minVoiceMs }
        seg.reset(); active = false; voiceMs = 0; quietMs = 0
        return out
    }
}

fun wav(pcm: ByteArray, sampleRate: Int): ByteArray {
    val b = java.nio.ByteBuffer.allocate(44 + pcm.size).order(java.nio.ByteOrder.LITTLE_ENDIAN)
    b.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVEfmt ".toByteArray())
    b.putInt(16).putShort(1).putShort(1).putInt(sampleRate).putInt(sampleRate * 2).putShort(2).putShort(16)
    b.put("data".toByteArray()).putInt(pcm.size).put(pcm)
    return b.array()
}
