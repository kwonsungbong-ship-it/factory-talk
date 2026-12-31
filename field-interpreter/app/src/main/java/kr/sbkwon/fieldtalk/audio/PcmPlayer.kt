package kr.sbkwon.fieldtalk.audio

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.math.max

/** 스피커로 나가는 소리. 테스트에서는 가짜로 바꿔 끼운다. */
interface Player {
    /** PCM을 이어서 재생한다. 버퍼가 차면 기다린다. */
    suspend fun write(pcm: ByteArray, sampleRate: Int)
    /** 지금까지 쓴 소리가 모두 나갈 때까지 기다린다. */
    suspend fun drain()
    /** 즉시 멈추고 남은 소리를 버린다 (Barge-in). */
    fun stopNow()
    fun release()
}

class PcmPlayer(private val device: () -> AudioDeviceInfo?, private val inCall: () -> Boolean) : Player {
    private var track: AudioTrack? = null
    private var rate = 0
    private var deviceId = -1
    private var written = 0L
    private val lock = Any()

    override suspend fun write(pcm: ByteArray, sampleRate: Int) {
        val t = synchronized(lock) { ensureTrack(sampleRate) }
        var off = 0
        while (off < pcm.size) {
            currentCoroutineContext().ensureActive()
            // NON_BLOCKING이라야 중단 버튼이 버퍼가 빌 때까지 기다리지 않는다.
            val n = synchronized(lock) {
                if (track !== t) return
                t.write(pcm, off, pcm.size - off, AudioTrack.WRITE_NON_BLOCKING).also { if (it > 0) written += it / 2 }
            }
            if (n < 0) { synchronized(lock) { if (track === t) dropTrack() }; return }
            off += n
            if (off < pcm.size) delay(10)
        }
    }

    override suspend fun drain() {
        val t = track ?: return
        var last = -1L
        var stuck = 0
        while (true) {
            val pos = synchronized(lock) {
                if (track !== t) return
                t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            }
            if (pos >= written) return
            // 버퍼 끝에 조금 남아 재생 위치가 더 나아가지 않는 기기가 있다.
            if (pos == last) { if (++stuck > 25) return } else stuck = 0
            last = pos
            delay(20)
        }
    }

    override fun stopNow() = synchronized(lock) { dropTrack() }

    override fun release() = stopNow()

    private fun dropTrack() {
        track?.runCatching { pause(); flush(); release() }
        track = null
    }

    private fun ensureTrack(sampleRate: Int): AudioTrack {
        val dev = device()
        track?.let { if (rate == sampleRate && deviceId == (dev?.id ?: -1)) return it }
        dropTrack()
        val min = AudioTrack.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        // 통화 모드에서 안경으로 내보낼 때만 통화 음성으로 분류한다. 그 외에는 미디어라야 폰 스피커를 고를 수 있다.
        val voice = inCall() && dev?.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (voice) AudioAttributes.USAGE_VOICE_COMMUNICATION else AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
            )
            .setAudioFormat(
                AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
            )
            .setBufferSizeInBytes(max(min, sampleRate / 5 * 2))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
            .build()
        if (dev != null) t.preferredDevice = dev
        // 짧은 문장도 버퍼가 다 차기 전에 소리가 나도록 시작 기준을 낮춘다.
        if (android.os.Build.VERSION.SDK_INT >= 31) t.setStartThresholdInFrames(sampleRate / 50)
        t.play()
        track = t; rate = sampleRate; deviceId = dev?.id ?: -1; written = 0
        return t
    }
}
