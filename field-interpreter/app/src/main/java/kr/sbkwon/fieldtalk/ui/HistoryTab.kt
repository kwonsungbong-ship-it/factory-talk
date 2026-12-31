package kr.sbkwon.fieldtalk.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.sbkwon.fieldtalk.App
import kr.sbkwon.fieldtalk.core.Turn
import kr.sbkwon.fieldtalk.core.latencyStats
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryTab(app: App) {
    val turns by app.history.state.collectAsStateWithLifecycle()
    HistoryScreen(turns, app.history::clear)
}

@Composable
fun HistoryScreen(turns: List<Turn>, onClear: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var ask by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val shown = remember(turns, query) { turns.filter { query.isBlank() || it.source.contains(query, true) || it.translation.contains(query, true) }.asReversed() }
    if (ask) AlertDialog({ ask = false }, title = { Text("기록을 모두 지울까요?") }, text = { Text("되돌릴 수 없습니다.") },
        confirmButton = { TextButton({ ask = false; onClear() }) { Text("지우기", color = C.bad) } },
        dismissButton = { TextButton({ ask = false }) { Text("취소") } }, containerColor = C.card)

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("stats") {
            Card {
                Title("응답 속도")
                val st = remember(turns) { latencyStats(turns) }
                if (st == null) Note("통역을 하면 말이 끝난 뒤 음성이 나오기까지 걸린 시간을 여기에 모읍니다.")
                else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Stat("중앙값", "${st.median} ms", Modifier.weight(1f)); Stat("느린 10% 기준", "${st.p90} ms", Modifier.weight(1f)); Stat("1.5초 이내", "${st.withinGoal}%", Modifier.weight(1f))
                    }
                    Note("음성까지 나온 문장 ${st.count}개 기준. 블루투스 전송 시간은 빠져 있습니다.")
                }
            }
        }
        if (turns.isNotEmpty()) item("tools") {
            Column {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("기록 검색") }, singleLine = true)
                Row { TextButton({ share(ctx, shown.asReversed()) }) { Text("CSV로 공유") }; TextButton({ ask = true }) { Text("모두 지우기") } }
            }
        }
        items(shown, key = { it.id }) { t ->
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("${stamp(t.at)}  ${t.src.label}에서 ${t.tgt.label}  ${t.engines}", Modifier.padding(start = 4.dp, top = 6.dp), color = C.dim, fontSize = 12.sp)
                TurnBubble(t)
            }
        }
    }
}

@Composable
private fun Stat(label: String, value: String, modifier: Modifier) = Column(modifier) {
    Text(value, color = C.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    Text(label, color = C.dim, fontSize = 12.sp)
}

private fun stamp(at: Long) = SimpleDateFormat("MM-dd HH:mm", Locale.KOREA).format(Date(at))

fun historyCsv(turns: List<Turn>): String {
    // =, +, -, @로 시작하는 칸은 엑셀이 수식으로 실행하므로 앞에 작은따옴표를 붙인다.
    fun q(s: Any?): String {
        val v = s?.toString().orEmpty()
        return "\"" + (if (s is String && v.firstOrNull() in listOf('=', '+', '-', '@')) "'$v" else v).replace("\"", "\"\"") + "\""
    }
    val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA)
    val head = "시각,원문 언어,번역 언어,원문,번역,STT ms,LLM ms,TTS ms,합계 ms,엔진,오류"
    // BOM이 있어야 엑셀에서 한글이 깨지지 않는다.
    return "\uFEFF" + (listOf(head) + turns.map { t ->
        listOf(f.format(Date(t.at)), t.src.code, t.tgt.code, t.source, t.translation, t.latency.stt, t.latency.llm, t.latency.tts, t.latency.total, t.engines, t.error).joinToString(",", transform = ::q)
    }).joinToString("\r\n")
}

private fun share(ctx: Context, turns: List<Turn>) {
    val f = File(File(ctx.cacheDir, "export").apply { mkdirs() }, "interpret-history.csv")
    f.writeText(historyCsv(turns))
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
    ctx.startActivity(Intent.createChooser(
        Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "기록 공유"))
}
