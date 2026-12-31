package kr.sbkwon.fieldtalk.audio

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

enum class Endpoint { GLASSES, PHONE }

/** 실제로 적용된 경로. 안경이 없으면 요청과 달리 PHONE이 된다. */
data class Route(val mic: Endpoint, val out: Endpoint)

/**
 * 안경(블루투스)과 폰 사이의 마이크/스피커 경로.
 *
 * 블루투스 특성상 안경 마이크를 켜면 안경 연결이 통화 모드(SCO)로 바뀌어 안경 스피커 음질도 통화 수준이 된다.
 * 폰 마이크 + 안경 스피커 조합은 음악 모드(A2DP)를 유지하므로 음질이 가장 좋다.
 */
class AudioRouter(context: Context) {
    private val app = context.applicationContext
    private val am = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var scoOn = false

    private val _glasses = MutableStateFlow(findGlassesName())
    /** 연결된 블루투스 오디오 기기 이름. 없으면 null. */
    val glasses: StateFlow<String?> = _glasses

    init {
        am.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) { _glasses.value = findGlassesName() }
            override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) { _glasses.value = findGlassesName() }
        }, null)
    }

    private fun findGlassesName(): String? =
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.type in BT_OUT }?.productName?.toString()

    suspend fun apply(mic: Endpoint, out: Endpoint): Route {
        val hasBt = findGlassesName() != null
        val micOk = mic == Endpoint.GLASSES && hasBt && startSco()
        if (!micOk) stopSco()
        return Route(
            if (micOk) Endpoint.GLASSES else Endpoint.PHONE,
            if (out == Endpoint.GLASSES && hasBt) Endpoint.GLASSES else Endpoint.PHONE,
        )
    }

    fun release() = stopSco()

    fun inputDevice(e: Endpoint): AudioDeviceInfo? {
        val types = if (e == Endpoint.GLASSES) BT_IN else setOf(AudioDeviceInfo.TYPE_BUILTIN_MIC)
        return am.getDevices(AudioManager.GET_DEVICES_INPUTS).firstOrNull { it.type in types }
    }

    /** 통화 모드(안경 마이크 사용 중)에서는 A2DP가 멈추므로 SCO 쪽을 먼저 고른다. */
    fun outputDevice(e: Endpoint): AudioDeviceInfo? {
        val devs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        if (e == Endpoint.PHONE) return devs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
        val order = if (scoOn) listOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, BLE_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)
        else listOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, BLE_HEADSET, BLE_SPEAKER)
        return order.firstNotNullOfOrNull { t -> devs.firstOrNull { it.type == t } }
    }

    val inCall: Boolean get() = scoOn

    @Suppress("DEPRECATION")
    private suspend fun startSco(): Boolean {
        if (scoOn) return true
        am.mode = AudioManager.MODE_IN_COMMUNICATION
        val ok = if (Build.VERSION.SDK_INT >= 31) {
            val dev = am.availableCommunicationDevices.firstOrNull { it.type in BT_IN }
            val set = dev != null && am.setCommunicationDevice(dev)
            // 링크가 실제로 열릴 때까지 기다린다. 너무 일찍 녹음을 시작하면 앞부분이 무음이 된다.
            set && withTimeoutOrNull(4000) {
                while (am.communicationDevice?.id != dev!!.id) delay(50)
                delay(300)
                true
            } == true
        } else {
            withTimeoutOrNull(5000) { startLegacySco() } == true
        }
        scoOn = ok
        if (!ok) stopSco(force = true)
        return ok
    }

    @Suppress("DEPRECATION")
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private suspend fun startLegacySco(): Boolean = suspendCancellableCoroutine { cont ->
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
                    runCatching { app.unregisterReceiver(this) }
                    if (cont.isActive) cont.resume(true)
                }
            }
        }
        ContextCompat.registerReceiver(app, r, IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED), ContextCompat.RECEIVER_EXPORTED)
        cont.invokeOnCancellation { runCatching { app.unregisterReceiver(r) } }
        am.startBluetoothSco()
        am.isBluetoothScoOn = true
    }

    @Suppress("DEPRECATION")
    private fun stopSco(force: Boolean = false) {
        if (!scoOn && !force) return
        scoOn = false
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice()
        else { am.isBluetoothScoOn = false; am.stopBluetoothSco() }
        am.mode = AudioManager.MODE_NORMAL
    }

    private companion object {
        const val BLE_HEADSET = 26 // AudioDeviceInfo.TYPE_BLE_HEADSET (API 31)
        const val BLE_SPEAKER = 27 // AudioDeviceInfo.TYPE_BLE_SPEAKER (API 31)
        val BT_OUT = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, BLE_HEADSET, BLE_SPEAKER)
        val BT_IN = setOf(AudioDeviceInfo.TYPE_BLUETOOTH_SCO, BLE_HEADSET)
    }
}
