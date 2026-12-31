package kr.sbkwon.fieldtalk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kr.sbkwon.fieldtalk.App
import kr.sbkwon.fieldtalk.BenchResult
import kr.sbkwon.fieldtalk.Stage
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.model
import kr.sbkwon.fieldtalk.tts.TtsEngine
import kr.sbkwon.fieldtalk.tts.Voice

@Composable
fun EnginesTab(app: App) {
    val s by app.settings.state.collectAsStateWithLifecycle()
    val keys by app.secrets.configured.collectAsStateWithLifecycle()
    val live by app.interpreter.state.collectAsStateWithLifecycle()
    val r = app.registry
    val set = app.settings::update
    var bench by remember { mutableStateOf<List<BenchResult>>(emptyList()) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card {
            Title("엔진 선택")
            val stt = r.stt(s)
            Engine("STT", stt, r.stt, { it.label }, stt.secret, keys) { e -> set { it.copy(stt = e.id) } }
            if (stt.id != "azure_stt") ModelField(stt.id, listOf(stt.defaultModel), s, set) // Azure는 언어로만 고른다
            val llm = r.llm(s)
            Engine("번역 LLM", llm, r.llm, { it.label }, llm.secret, keys) { e -> set { it.copy(llm = e.id) } }
            ModelField(llm.id, llm.models, s, set)
            val tts = r.tts(s)
            Engine("TTS", tts, r.tts, { it.label }, tts.secret, keys) { e -> set { it.copy(tts = e.id) } }
            if (tts.secret != null) { if (tts.id != "azure") ModelField(tts.id, tts.models, s, set); VoicePicker(app, tts, s) }
            VoiceControls(app, s, live.running)
            if (tts.secret != null) Note("클라우드 TTS가 실패하면 기기 음성으로 대신 읽습니다.")
        }
        Card {
            Title("API 키")
            Note("이 휴대폰에만 암호화해서 저장합니다. 쓰는 엔진의 키만 넣으면 됩니다.")
            Secret.entries.forEach { k -> KeyField(k, k in keys) { app.secrets.put(k, it) } }
            OutlinedTextField(s.azureRegion, { v -> set { it.copy(azureRegion = v.trim().lowercase().filter { c -> c.isLetterOrDigit() }) } },
                Modifier.fillMaxWidth(), label = { Text("Azure 지역") }, singleLine = true)
        }
        ComboCard(app, s, live.running)
        Card {
            Title("엔진별 속도 벤치마크")
            Note("키가 있는 엔진에 짧은 요청을 하나씩 보냅니다. 엔진마다 문장 하나 분량의 요금이 듭니다.")
            val busy = job?.isActive == true && bench.any { it.running }
            Button({
                if (busy) { job?.cancel(); bench = bench.map { it.copy(running = false) } }
                else job = scope.launch { app.benchmark.run(s, app.glossary.state.value).collect { bench = it } }
            }, Modifier.fillMaxWidth(), enabled = !live.running) { Text(if (busy) "측정 중단" else "측정 시작") }
            if (live.running) Note("통역을 종료한 뒤 측정할 수 있습니다.")
            if (bench.isNotEmpty()) BenchChart(bench)
        }
    }
}

@Composable
private fun <T> Engine(label: String, value: T, options: List<T>, name: (T) -> String, secret: Secret?, keys: Set<Secret>, onPick: (T) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(72.dp), color = C.dim, fontSize = 14.sp)
        Dropdown(value, options, name, Modifier.weight(1f), label, onPick)
    }
    if (secret != null && secret !in keys) Note("${secret.label}가 필요합니다. 아래에서 입력하세요.", C.bad)
}

@Composable
private fun ModelField(engine: String, known: List<String>, s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val current = s.model(engine, known.first())
    var custom by remember(engine) { mutableStateOf(false) }
    val other = "직접 입력"
    fun save(v: String) = set { it.copy(models = if (v.isBlank() || v == known.first()) it.models - engine else it.models + (engine to v.trim())) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("모델", Modifier.width(72.dp), color = C.dim, fontSize = 14.sp)
        if (custom) OutlinedTextField(s.models[engine].orEmpty(), ::save, Modifier.weight(1f), singleLine = true, placeholder = { Text(known.first()) })
        else Dropdown(current, (known + current).distinct() + other, { it }, Modifier.weight(1f), "모델") { if (it == other) custom = true else save(it) }
        if (custom) TextButton({ custom = false }) { Text("완료") }
    }
}

@Composable
private fun VoicePicker(app: App, tts: TtsEngine, s: Settings) {
    val lang = s.tgt
    val keys by app.secrets.configured.collectAsStateWithLifecycle()
    var voices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val key = tts.secret?.let(app.secrets::get).orEmpty()
    LaunchedEffect(tts.id, lang, keys, key) {
        voices = emptyList(); error = null
        if (key.isNotEmpty()) try { voices = tts.voices(key, lang, s.azureRegion) } catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.userMessage() }
    }
    val auto = Voice("", "자동")
    val id = "${tts.id}/${lang.code}"
    val cur = s.voices[id].orEmpty()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("목소리", Modifier.width(72.dp), color = C.dim, fontSize = 14.sp)
        Dropdown((voices.firstOrNull { it.id == cur } ?: if (cur.isEmpty()) auto else Voice(cur, cur)), listOf(auto) + voices, { "${it.name} (${lang.label})" }, Modifier.weight(1f), "목소리") { v ->
            app.settings.update { it.copy(voices = if (v.id.isEmpty()) it.voices - id else it.voices + (id to v.id)) }
        }
    }
    error?.let { Note("목소리 목록을 받지 못했습니다: $it", C.bad) }
}

@Composable
private fun KeyField(k: Secret, saved: Boolean, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            text, { text = it }, Modifier.weight(1f), label = { Text(if (saved) "${k.label} (저장됨)" else k.label) }, singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
        )
        if (text.isNotBlank()) TextButton({ onSave(text); text = "" }) { Text("저장") }
        else if (saved) TextButton({ onSave("") }) { Text("삭제", color = C.bad) }
    }
}

/** 단계마다 따로 그린다. 막대 길이는 같은 단계 안에서만 비교한다. */
@Composable
fun BenchChart(rows: List<BenchResult>) = Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
    Stage.entries.forEach { stage ->
        val list = rows.filter { it.stage == stage }
        if (list.isEmpty()) return@forEach
        val top = list.maxOf { maxOf(it.rtt ?: 0, it.first ?: 0) }.coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stage.title, color = C.text, fontSize = 15.sp)
                Legend(C.barFirst, stage.metric); Legend(C.barRtt, "서버 왕복")
            }
            list.sortedBy { it.first ?: it.rtt ?: Long.MAX_VALUE }.forEach { b ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("${b.label}  ${b.model}", color = if (b.noKey) C.dim else C.text, fontSize = 13.sp, maxLines = 1)
                    when {
                        b.noKey -> Note("키 없음")
                        b.running -> Note("측정 중")
                        else -> {
                            b.first?.let { Bar(it, top, C.barFirst) }
                            b.rtt?.let { Bar(it, top, C.barRtt) }
                            b.error?.let { Note(it, C.bad) }
                            if (b.first == null && b.rtt == null && b.error == null) Note("대기 중")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(color))
    Text(text, Modifier.padding(start = 5.dp), color = C.dim, fontSize = 12.sp)
}

@Composable
private fun Bar(ms: Long, top: Long, color: Color) = BoxWithConstraints(Modifier.fillMaxWidth()) {
    val room = maxWidth - 72.dp
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(max(2.dp, room * (ms.toFloat() / top))).height(12.dp).clip(RoundedCornerShape(topEnd = 4.dp, bottomEnd = 4.dp)).background(color))
        Text("$ms ms", Modifier.padding(start = 6.dp), color = C.text, fontSize = 12.sp)
    }
}
