package kr.sbkwon.fieldtalk.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kr.sbkwon.fieldtalk.audio.Endpoint
import kr.sbkwon.fieldtalk.core.Glossary
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.Turn
import java.io.File

/** 사용자가 입력하는 비밀 값. 코드나 빌드에는 넣지 않는다. */
enum class Secret(val label: String) {
    DEEPGRAM("Deepgram API 키"),
    OPENAI("OpenAI API 키"),
    SONIOX("Soniox API 키"),
    ANTHROPIC("Anthropic API 키"),
    GEMINI("Gemini API 키"),
    CARTESIA("Cartesia API 키"),
    AZURE("Azure Speech 키"),
}

/** API 키는 Android Keystore 키로 암호화해 이 기기에만 저장한다. */
@Suppress("DEPRECATION")
class SecretStore(context: Context, prefs: SharedPreferences? = null) {
    private val p = prefs ?: open(context.applicationContext)
    private val _set = MutableStateFlow(load())
    val configured: StateFlow<Set<Secret>> = _set

    private fun load() = Secret.entries.filter { get(it).isNotEmpty() }.toSet()

    fun get(s: Secret): String = p.getString(s.name, "").orEmpty()

    fun put(s: Secret, value: String) {
        p.edit(commit = true) { if (value.isBlank()) remove(s.name) else putString(s.name, value.trim()) }
        _set.value = load()
    }

    private fun open(app: Context): SharedPreferences {
        fun create() = EncryptedSharedPreferences.create(
            app, FILE, MasterKey.Builder(app).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
        // Keystore 키가 사라진 기기에서는 옛 파일을 풀 수 없다. 지우고 새로 만들면 키만 다시 입력하면 된다.
        return runCatching { create() }.getOrElse { app.deleteSharedPreferences(FILE); create() }
    }

    private companion object { const val FILE = "secrets" }
}

data class Settings(
    val src: Lang = Lang.KO,
    val tgt: Lang = Lang.VI,
    val preset: String = "footwear_material",
    val mic: Endpoint = Endpoint.PHONE,
    val out: Endpoint = Endpoint.GLASSES,
    val stt: String = "deepgram",
    val llm: String = "gemini",
    val tts: String = "cartesia",
    /** 엔진 id → 모델 이름. 비어 있으면 엔진 기본값. */
    val models: Map<String, String> = emptyMap(),
    /** "엔진id/언어" → 목소리. 비어 있으면 엔진 기본값. */
    val voices: Map<String, String> = emptyMap(),
    val azureRegion: String = "koreacentral",
    /** 통역 음성의 말하기 속도. 1이 보통. */
    val speed: Float = 1f,
)

class SettingsStore(context: Context) {
    private val p = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _s = MutableStateFlow(load())
    val state: StateFlow<Settings> = _s

    fun update(f: (Settings) -> Settings) {
        _s.update(f)
        val s = _s.value
        p.edit {
            putString("src", s.src.code); putString("tgt", s.tgt.code); putString("preset", s.preset)
            putString("mic", s.mic.name); putString("out", s.out.name)
            putString("stt", s.stt); putString("llm", s.llm); putString("tts", s.tts)
            putString("models", Json.encodeToString(s.models)); putString("voices", Json.encodeToString(s.voices))
            putString("azureRegion", s.azureRegion); putFloat("speed", s.speed)
        }
    }

    private fun load(): Settings {
        val d = Settings()
        fun map(k: String) = runCatching { Json.decodeFromString<Map<String, String>>(p.getString(k, "{}")!!) }.getOrDefault(emptyMap())
        fun ep(k: String, def: Endpoint) = Endpoint.entries.firstOrNull { it.name == p.getString(k, null) } ?: def
        return Settings(
            Lang.of(p.getString("src", d.src.code)), Lang.of(p.getString("tgt", d.tgt.code)), p.getString("preset", d.preset)!!,
            ep("mic", d.mic), ep("out", d.out),
            p.getString("stt", d.stt)!!, p.getString("llm", d.llm)!!, p.getString("tts", d.tts)!!,
            map("models"), map("voices"), p.getString("azureRegion", d.azureRegion)!!, p.getFloat("speed", d.speed),
        )
    }
}

private fun File.writeAtomic(text: String) {
    val tmp = File(parentFile, "$name.tmp")
    tmp.writeText(text)
    if (!tmp.renameTo(this)) { copyTo(File(parentFile, "$name.bak"), true); tmp.copyTo(this, true); tmp.delete() }
}

/** files/glossary.json. 처음 실행할 때 앱에 든 기본 용어집을 복사한다. */
class GlossaryStore(private val context: Context) {
    private val file = File(context.filesDir, "glossary.json")
    private val _g = MutableStateFlow(load())
    val state: StateFlow<Glossary> = _g
    var loadError: String? = null
        private set

    private fun bundled() = Glossary.parse(context.assets.open("glossary.json").bufferedReader().use { it.readText() })

    private fun load(): Glossary {
        if (!file.exists()) return bundled().also { file.writeAtomic(it.toJson()) }
        return try { Glossary.parse(file.readText()) } catch (e: Exception) {
            // 깨진 파일은 덮어쓰지 않고 남겨 둔다.
            file.copyTo(File(context.filesDir, "glossary-broken.json"), true)
            loadError = "glossary.json을 읽지 못해 기본 용어집을 씁니다"
            bundled()
        }
    }

    fun save(g: Glossary) { file.writeAtomic(g.toJson()); _g.value = g }
    fun import(text: String): Glossary = Glossary.parse(text).also { require(it.presets.isNotEmpty()) { "presets가 없습니다" }; save(it) }
    fun reset() = save(bundled())
}

/** 통역 기록. 최근 [MAX]개를 기기에만 저장한다. */
class HistoryStore(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "history.json")
    private val json = Json { ignoreUnknownKeys = true }
    private val _t = MutableStateFlow(runCatching { json.decodeFromString<List<Turn>>(file.readText()) }.getOrDefault(emptyList()))
    val state: StateFlow<List<Turn>> = _t
    private val io = Dispatchers.IO.limitedParallelism(1)

    fun add(t: Turn) { _t.update { (it.filter { x -> x.id != t.id } + t).sortedBy { x -> x.id }.takeLast(MAX) }; persist() }
    fun clear() { _t.value = emptyList(); persist() }
    private fun persist() { scope.launch(io) { file.writeAtomic(json.encodeToString(_t.value)) } }

    private companion object { const val MAX = 500 }
}
