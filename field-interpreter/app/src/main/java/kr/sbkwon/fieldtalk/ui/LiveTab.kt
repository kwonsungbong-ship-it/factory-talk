package kr.sbkwon.fieldtalk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.sbkwon.fieldtalk.App
import kr.sbkwon.fieldtalk.LiveState
import kr.sbkwon.fieldtalk.Phase
import kr.sbkwon.fieldtalk.audio.Endpoint
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.Latency
import kr.sbkwon.fieldtalk.core.Turn
import kr.sbkwon.fieldtalk.data.Secret
import kr.sbkwon.fieldtalk.data.Settings

@Composable
fun LiveTab(app: App, onStart: () -> Unit, openEngines: () -> Unit) {
    val state by app.interpreter.state.collectAsStateWithLifecycle()
    val s by app.settings.state.collectAsStateWithLifecycle()
    val glasses by app.audio.glasses.collectAsStateWithLifecycle()
    val keys by app.secrets.configured.collectAsStateWithLifecycle()
    val missing = listOfNotNull(app.registry.stt(s).secret, app.registry.llm(s).secret).distinct().filter { it !in keys }
    LiveScreen(state, s, glasses, missing, app.settings::update, onStart, app.interpreter::stop, app.interpreter::stopSpeaking,
        app.interpreter::dismissNotice, openEngines)
}

@Composable
fun LiveScreen(
    state: LiveState, s: Settings, glasses: String?, missing: List<Secret>,
    update: ((Settings) -> Settings) -> Unit,
    onStart: () -> Unit, onStop: () -> Unit, onMute: () -> Unit, onDismiss: () -> Unit, openEngines: () -> Unit,
) = Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // 같은 언어를 고르면 서로 바꾼다.
            LangRow("원문", s.src, "말하는 언어") { l -> update { if (l == it.tgt) it.copy(src = l, tgt = it.src) else it.copy(src = l) } }
            LangRow("번역", s.tgt, "번역할 언어") { l -> update { if (l == it.src) it.copy(tgt = l, src = it.tgt) else it.copy(tgt = l) } }
        }
        IconButton({ update { it.copy(src = it.tgt, tgt = it.src) } }) { Icon(Icons.Filled.SwapVert, "언어 서로 바꾸기", tint = C.accent, modifier = Modifier.size(30.dp)) }
    }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Dropdown(s.preset, kr.sbkwon.fieldtalk.core.Glossary.PRESETS, ::presetLabel, Modifier.weight(1f), "분야") { p -> update { it.copy(preset = p) } }
        Text(status(state), color = if (state.phase == Phase.RECONNECTING) C.bad else C.dim, fontSize = 13.sp)
    }
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        RouteToggle("마이크", s.mic, Modifier.weight(1f)) { e -> update { it.copy(mic = e) } }
        RouteToggle("스피커", s.out, Modifier.weight(1f)) { e -> update { it.copy(out = e) } }
    }
    Text(
        when {
            glasses == null -> "연결된 블루투스 안경이 없습니다"
            s.mic == Endpoint.GLASSES -> "$glasses 연결됨. 안경 마이크를 쓰면 안경 소리가 통화 음질이 됩니다"
            else -> "$glasses 연결됨"
        }, Modifier.padding(top = 4.dp), color = C.dim, fontSize = 12.sp,
    )

    state.notice?.let { n ->
        Row(Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.raised).clickable(onClickLabel = "닫기", onClick = onDismiss).padding(10.dp)) {
            Text(n, Modifier.weight(1f), color = C.text, fontSize = 13.sp)
            Text("닫기", Modifier.padding(start = 8.dp), color = C.accent, fontSize = 13.sp)
        }
    }

    val list = rememberLazyListState()
    val last = state.turns.lastOrNull()
    val count = state.turns.size + if (state.interim.isNotEmpty()) 1 else 0
    LaunchedEffect(count, state.interim.length, last?.translation?.length, last?.latency) {
        if (count > 0) list.scrollToItem(count - 1, Int.MAX_VALUE / 2)
    }
    if (count == 0) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (missing.isNotEmpty()) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("먼저 ${missing.joinToString(", ") { it.label }}를 입력하세요", color = C.text)
            Button(openEngines) { Text("엔진 탭으로 이동") }
        } else Text(if (state.running) "말씀하세요" else "시작을 누르고 말씀하세요", color = C.dim)
    } else LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, contentPadding = PaddingValues(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.turns, key = { it.id }) { TurnBubble(it) }
        if (state.interim.isNotEmpty()) item("interim") {
            Text(state.interim, Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.card).padding(12.dp), color = C.dim, fontSize = 17.sp, lineHeight = 23.sp)
        }
    }

    Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            if (state.running) onStop else onStart, Modifier.weight(1f).height(64.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(if (state.running) C.stop else C.accent, if (state.running) C.text else C.onAccent),
        ) {
            Icon(if (state.running) Icons.Filled.Stop else Icons.Filled.Mic, null)
            Text(if (state.running) "종료" else "통역 시작", Modifier.padding(start = 8.dp), fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }
        Button(
            onMute, Modifier.weight(0.8f).height(64.dp), enabled = state.running, shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(if (state.speaking) C.text else C.raised, if (state.speaking) C.bg else C.text, C.card, C.dim),
        ) {
            Icon(Icons.AutoMirrored.Filled.VolumeOff, null)
            Text("음성 중단", Modifier.padding(start = 8.dp), fontSize = 16.sp)
        }
    }
}

@Composable
private fun LangRow(label: String, value: Lang, describe: String, onPick: (Lang) -> Unit) =
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.padding(end = 6.dp), color = C.dim, fontSize = 13.sp)
        // 버튼 폭이 좁아 베트남어는 줄여 쓴다.
        Segments(Lang.entries, value, { if (it == Lang.VI) "Việt" else it.label }, describe, Modifier.weight(1f), onPick)
    }

private fun status(s: LiveState) = when {
    s.phase == Phase.IDLE -> "대기 중"
    s.phase == Phase.CONNECTING -> "연결 중"
    s.phase == Phase.RECONNECTING -> "다시 연결 중"
    s.speaking -> "통역 음성 재생 중"
    else -> "듣는 중"
}

@Composable
private fun RouteToggle(label: String, value: Endpoint, modifier: Modifier, onPick: (Endpoint) -> Unit) =
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.padding(end = 6.dp), color = C.dim, fontSize = 13.sp)
        Segments(Endpoint.entries, value, { if (it == Endpoint.GLASSES) "안경" else "폰" }, label, Modifier.weight(1f), onPick)
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TurnBubble(t: Turn) = Column(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(C.card).padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
) {
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t.source, color = C.text, fontSize = 16.sp, lineHeight = 22.sp)
            if (t.translation.isNotEmpty()) Text(t.translation, color = C.accent, fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    if (t.error != null) Text("번역 실패: ${t.error}", color = C.bad, fontSize = 13.sp)
    else if (t.translation.isEmpty()) Text("번역 중", color = C.dim, fontSize = 13.sp)
    if (t.raw != t.source) Text("교정 전: ${t.raw}", color = C.dim, fontSize = 12.sp)
    if (t.terms.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { t.terms.forEach { Pill(it, C.text) } }
    LatencyBadges(t.latency)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LatencyBadges(l: Latency) {
    if (l == Latency()) return
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        l.stt?.let { Pill("STT $it") }
        l.llm?.let { Pill("LLM $it") }
        l.tts?.let { Pill("TTS $it") }
        l.total?.let {
            val over = it > Latency.GOAL_MS
            Pill(if (over) "합계 $it ms 초과" else "합계 $it ms", if (over) C.bad else C.text)
        }
    }
}
