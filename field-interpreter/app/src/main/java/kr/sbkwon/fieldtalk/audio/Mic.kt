package kr.sbkwon.fieldtalk.audio

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.math.max

object Mic {
    const val FRAME_MS = 40

    /** 16비트 모노 PCM을 40ms 단위로 내보낸다. 수집을 취소하면 녹음도 끝난다. */
    @SuppressLint("MissingPermission")
    fun stream(sampleRate: Int, device: AudioDeviceInfo?, bluetooth: Boolean): Flow<ByteArray> = flow {
        val frame = sampleRate * FRAME_MS / 1000 * 2
        val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val source = if (bluetooth) MediaRecorder.AudioSource.VOICE_COMMUNICATION else MediaRecorder.AudioSource.VOICE_RECOGNITION
        val rec = AudioRecord(source, sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, frame * 8))
        try {
            check(rec.state == AudioRecord.STATE_INITIALIZED) { "마이크를 열 수 없습니다" }
            if (device != null) rec.preferredDevice = device
            rec.startRecording()
            check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "다른 앱이 마이크를 쓰고 있습니다" }
            while (true) {
                val buf = ByteArray(frame)
                var n = 0
                while (n < frame) {
                    val r = rec.read(buf, n, frame - n)
                    check(r > 0) { "마이크 읽기 오류 ($r)" }
                    n += r
                }
                emit(buf)
            }
        } finally {
            runCatching { rec.stop() }
            rec.release()
        }
    }.flowOn(Dispatchers.IO)
}
