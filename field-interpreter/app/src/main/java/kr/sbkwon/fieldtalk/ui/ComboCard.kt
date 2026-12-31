package kr.sbkwon.fieldtalk.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.sbkwon.fieldtalk.App
import kr.sbkwon.fieldtalk.CLIP_RATE
import kr.sbkwon.fieldtalk.ComboResult
import kr.sbkwon.fieldtalk.core.Latency
import kr.sbkwon.fieldtalk.core.userMessage
import kr.sbkwon.fieldtalk.data.Settings
import kr.sbkwon.fieldtalk.tts.SPEEDS

/** 말하기 속도와 미리듣기. */
@Composable
fun VoiceControls(app: App, s: Settings, live: Boolean) {
    var job by remember { mutableStateOf<Job?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("속도", Modifier.width(72.dp), color = C.dim, fontSize = 14.sp)
        Slider(
            s.speed, { v -> app.settings.update { it.copy(speed = Math.round(v * 10) / 10f) } },
            Modifier.weight(1f).semantics { contentDescription = "말하기 속도" }, valueRange = SPEEDS, steps = 7,
        )
        Text("${"%.1f".format(s.speed)}배", Modifier.padding(start = 8.dp), color = C.text, fontSize = 14.sp)
    }
    OutlinedButton({
        if (job != null) job?.cancel() else {
            error = null
            job = scope.launch {
                try { withContext(Dispatchers.Default) { app.combo.preview(s) } }
                catch (e: CancellationException) { throw e } catch (e: Exception) { error = e.userMessage() } finally { job = null }
            }
        }
    }, Modifier.fillMaxWidth(), enabled = !live) { Text(if (job != null) "멈추기" else "${s.tgt.label} 목소리 미리듣기") }
    if (live) Note("미리듣기는 통역을 종료한 뒤 쓸 수 있습니다.")
    error?.let { Note("미리듣기 실패: $it", C.bad) }
}

@Composable
fun ComboCard(app: App, s: Settings, live: Boolean) = Card {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val results by app.comboResults.collectAsStateWithLifecycle()
    var clip by remember(s.src) { mutableStateOf(app.clips.load(s.src)) }
    var job by remember { mutableStateOf<Job?>(null) }
    var doing by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }

    fun work(label: String, block: suspend () -> Unit) {
        note = null; doing = label
        job = scope.launch {
            try { withContext(Dispatchers.Default) { block() } }
            catch (e: CancellationException) { throw e } catch (e: Exception) { note = e.userMessage() } finally { job = null }
        }
    }
    fun record() = work("듣고 있습니다. 한 문장을 쉬지 않고 말하세요") {
        val pcm = app.combo.record(s.mic, s.out)
        if (pcm == null) note = "말소리가 들리지 않았습니다. 다시 눌러 주세요"
        else { app.clips.save(s.src, pcm); clip = pcm; app.comboResults.value = emptyList() }
    }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) record() else note = "마이크 권한이 필요합니다" }

    Title("조합 테스트")
    Note("녹음한 문장 하나로 지금 고른 조합을 처음부터 끝까지 잽니다. 엔진을 바꿔 다시 누르면 결과가 쌓여 비교할 수 있습니다.")
    Text(app.combo.name(s), color = C.text, fontSize = 14.sp)
    Note(clip?.let { "${s.src.label} 녹음 ${"%.1f".format(it.size / 2f / CLIP_RATE)}초" } ?: "${s.src.label} 녹음이 없습니다. 먼저 문장을 녹음하세요.")
    if (job != null) {
        Text(doing, color = C.accent, fontSize = 14.sp)
        OutlinedButton({ job?.cancel() }, Modifier.fillMaxWidth()) { Text("취소") }
    } else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton({
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) record()
            else ask.launch(Manifest.permission.RECORD_AUDIO)
        }, Modifier.weight(1f), enabled = !live) { Text(if (clip == null) "문장 녹음" else "다시 녹음") }
        Button({
            val c = clip
            if (c != null) work("측정하고 있습니다") {
                val r = app.combo.run(s, app.glossary.state.value, c)
                app.comboResults.update { old -> old.filter { it.name != r.name } + r }
            }
        }, Modifier.weight(1f), enabled = !live && clip != null) { Text("이 조합 측정") }
    }
    if (live) Note("통역을 종료한 뒤 측정할 수 있습니다.")
    note?.let { Note(it, C.bad) }
    if (results.isNotEmpty()) {
        ComboChart(results)
        TextButton({ app.comboResults.value = emptyList() }) { Text("결과 지우기") }
    }
}

/** 조합마다 세 구간을 이어 붙인 막대. 빠른 조합이 위에 온다. */
@Composable
fun ComboChart(results: List<ComboResult>) = Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Legend(C.stageStt, "음성인식"); Legend(C.stageLlm, "번역"); Legend(C.stageTts, "음성출력") }
    val top = results.filter { it.error == null }.maxOfOrNull { it.total }?.coerceAtLeast(1) ?: 1
    results.sortedBy { if (it.error == null) it.total else Long.MAX_VALUE }.forEach { r ->
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(r.name, color = C.text, fontSize = 13.sp)
            if (r.error != null) Note(r.error, C.bad)
            else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val room = maxWidth - 76.dp
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val parts = listOf(r.stt to C.stageStt, r.llm to C.stageLlm, r.tts to C.stageTts)
                        parts.forEachIndexed { i, (ms, color) ->
                            val end = if (i == parts.lastIndex) 4.dp else 0.dp
                            Box(Modifier.padding(end = if (i == parts.lastIndex) 0.dp else 2.dp).width(max(1.dp, room * (ms.toFloat() / top) - 2.dp))
                                .height(14.dp).clip(RoundedCornerShape(topEnd = end, bottomEnd = end)).background(color))
                        }
                        Text("${r.total} ms", Modifier.padding(start = 6.dp), color = C.text, fontSize = 13.sp)
                    }
                }
                Note("음성인식 ${r.stt}, 번역 ${r.llm}, 음성출력 ${r.tts}" + if (r.total > Latency.GOAL_MS) ". 목표 초과" else "")
            }
            if (r.heard.isNotEmpty()) Note(r.heard)
            if (r.translated.isNotEmpty()) Text(r.translated, color = C.accent, fontSize = 14.sp)
        }
    }
}
