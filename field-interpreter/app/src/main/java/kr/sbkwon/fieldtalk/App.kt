package kr.sbkwon.fieldtalk

import android.app.Application
import android.content.Context
import android.media.AudioDeviceInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kr.sbkwon.fieldtalk.audio.AudioRouter
import kr.sbkwon.fieldtalk.audio.Endpoint
import kr.sbkwon.fieldtalk.audio.Mic
import kr.sbkwon.fieldtalk.audio.PcmPlayer
import kr.sbkwon.fieldtalk.audio.Route
import kr.sbkwon.fieldtalk.data.GlossaryStore
import kr.sbkwon.fieldtalk.data.HistoryStore
import kr.sbkwon.fieldtalk.data.SecretStore
import kr.sbkwon.fieldtalk.data.SettingsStore
import kr.sbkwon.fieldtalk.tts.AndroidTts

class DeviceAudio(context: Context) : AudioIo {
    private val router = AudioRouter(context)
    @Volatile private var out: AudioDeviceInfo? = null
    override val glasses = router.glasses
    override val player = PcmPlayer({ out }, { router.inCall })
    override suspend fun apply(mic: Endpoint, out: Endpoint): Route =
        router.apply(mic, out).also { this.out = router.outputDevice(it.out) }
    override fun mic(sampleRate: Int, from: Endpoint) =
        Mic.stream(sampleRate, router.inputDevice(from), from == Endpoint.GLASSES)
    override fun release() = router.release()
}

/** 앱 전체에서 하나씩만 쓰는 객체들. */
open class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    open val secrets by lazy { SecretStore(this) }
    val settings by lazy { SettingsStore(this) }
    val glossary by lazy { GlossaryStore(this) }
    val history by lazy { HistoryStore(this, scope) }
    val registry by lazy { Registry(AndroidTts(this)) }
    val audio: AudioIo by lazy { DeviceAudio(this) }
    val interpreter by lazy {
        Interpreter(scope, audio, registry, settings.state, glossary.state, secrets::get, history::add)
    }
    val benchmark by lazy { Benchmark(registry, secrets::get) }
    val combo by lazy { ComboTest(registry, audio, secrets::get) }
    val clips by lazy { ClipStore(filesDir) }
    /** 조합 테스트 결과. 엔진을 바꿔 가며 비교할 수 있게 탭을 옮겨도 남겨 둔다. */
    val comboResults = MutableStateFlow<List<ComboResult>>(emptyList())
}
