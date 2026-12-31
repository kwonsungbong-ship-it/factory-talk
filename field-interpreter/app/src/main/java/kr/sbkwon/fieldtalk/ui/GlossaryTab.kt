package kr.sbkwon.fieldtalk.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kr.sbkwon.fieldtalk.App
import kr.sbkwon.fieldtalk.core.Glossary
import kr.sbkwon.fieldtalk.core.GlossaryEngine
import kr.sbkwon.fieldtalk.core.Lang
import kr.sbkwon.fieldtalk.core.Term

@Composable
fun GlossaryTab(app: App) {
    val g by app.glossary.state.collectAsStateWithLifecycle()
    val s by app.settings.state.collectAsStateWithLifecycle()
    var preset by rememberSaveable { mutableStateOf(s.preset) }
    var query by rememberSaveable { mutableStateOf("") }
    var sample by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<Term?>(null) }
    var creating by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf(app.glossary.loadError) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val terms = g.presets[preset]?.terms.orEmpty()

    fun io(ok: String, block: () -> Unit) = scope.launch {
        message = try { withContext(Dispatchers.IO) { block() }; ok } catch (e: Exception) { "실패: ${e.message?.lineSequence()?.first()?.take(160)}" }
    }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) io("용어집을 가져왔습니다") { app.glossary.import(ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) }
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) io("용어집을 저장했습니다") { ctx.contentResolver.openOutputStream(uri, "wt")!!.bufferedWriter().use { it.write(g.toJson()) } }
    }

    if (creating || editing != null) {
        TermEditor(editing, terms.map { it.id }.toSet(), onClose = { editing = null; creating = false },
            onDelete = { app.glossary.save(g.remove(preset, it)); editing = null },
            onSave = { app.glossary.save(g.upsert(preset, it, editing?.id)); editing = null; creating = false })
        return
    }
    if (confirmReset) AlertDialog(
        { confirmReset = false }, title = { Text("기본 용어집으로 되돌릴까요?") }, text = { Text("직접 추가하거나 고친 용어가 모두 사라집니다.") },
        confirmButton = { TextButton({ confirmReset = false; io("기본 용어집으로 되돌렸습니다") { app.glossary.reset() } }) { Text("되돌리기", color = C.bad) } },
        dismissButton = { TextButton({ confirmReset = false }) { Text("취소") } }, containerColor = C.card,
    )

    val shown = remember(terms, query) {
        val q = query.trim()
        if (q.isEmpty()) terms else terms.filter { t -> (t.aliases + t.translations.values + t.canonical + t.id).any { it.contains(q, true) } }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item("test") { TestBox(sample, { sample = it }, g, s.src, s.tgt, preset) }
        item("tools") {
            Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dropdown(preset, (Glossary.PRESETS + g.presets.keys).distinct(), { "${presetLabel(it)} ${g.presets[it]?.terms?.size ?: 0}개" }, Modifier.weight(1f), "분야") { preset = it }
                    Button({ creating = true }) { Icon(Icons.Filled.Add, null); Text("용어 추가") }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("용어 검색") }, singleLine = true)
                Row {
                    TextButton({ import.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }) { Text("가져오기") }
                    TextButton({ export.launch("glossary.json") }) { Text("내보내기") }
                    TextButton({ confirmReset = true }) { Text("초기화") }
                }
                message?.let { Note(it, C.text) }
            }
        }
        items(shown, key = { it.id }) { t ->
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.card).clickable { editing = t }.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(t.canonical, color = C.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Note(Lang.entries.mapNotNull { l -> t.translations[l.code]?.takeIf { it.isNotBlank() } }.joinToString("  ·  "))
            }
        }
        if (shown.isEmpty()) item("empty") { Note("찾는 용어가 없습니다") }
    }
}

@Composable
fun TestBox(text: String, onText: (String) -> Unit, g: Glossary, src: Lang, tgt: Lang, preset: String) = Card {
    Title("용어 테스트")
    Note("${presetLabel(preset)} 용어로 확인합니다. ${src.label}에서 ${tgt.label}로 통역할 때의 결과입니다.")
    OutlinedTextField(text, onText, Modifier.fillMaxWidth(), placeholder = { Text("문장을 입력하세요") }, minLines = 2)
    if (text.isNotBlank()) {
        val terms = remember(g, preset) { g.termsFor(preset) }
        val fixed = remember(text, terms) { GlossaryEngine.fix(text, terms) }
        val found = remember(fixed, terms, src, tgt) { GlossaryEngine.match(fixed, terms, src, tgt) }
        Note("교정 결과")
        Text(fixed, color = C.text, fontSize = 16.sp)
        if (fixed == text) Note("바뀐 부분이 없습니다")
        Note("매칭된 용어 ${found.size}개")
        found.forEach { m ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(m.found, Modifier.weight(1f), color = C.text, fontSize = 15.sp)
                Text(m.target, Modifier.weight(1f), color = C.accent, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun TermEditor(term: Term?, ids: Set<String>, onClose: () -> Unit, onDelete: (String) -> Unit, onSave: (Term) -> Unit) {
    BackHandler(onBack = onClose)
    fun lines(l: List<String>) = l.joinToString("\n")
    fun split(s: String) = s.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    var id by rememberSaveable { mutableStateOf(term?.id.orEmpty()) }
    var canonical by rememberSaveable { mutableStateOf(term?.canonical.orEmpty()) }
    var aliases by rememberSaveable { mutableStateOf(lines(term?.aliases.orEmpty())) }
    var boost by rememberSaveable { mutableStateOf(lines(term?.sttBoost.orEmpty())) }
    val tr = Lang.entries.map { l -> l to rememberSaveable { mutableStateOf(term?.translations?.get(l.code).orEmpty()) } }
    var rules by remember { mutableStateOf(term?.regexFix.orEmpty().toList()) }
    var askDelete by remember { mutableStateOf(false) }

    val newId = id.trim().ifEmpty { canonical.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_') }
    val used = rules.filter { it.first.isNotBlank() }
    val error = when {
        canonical.isBlank() -> "대표 표기를 입력하세요"
        newId != term?.id && newId in ids -> "같은 id가 이미 있습니다: $newId"
        used.any { GlossaryEngine.regexError(it.first) != null } -> "정규식이 잘못된 교정 규칙이 있습니다"
        used.map { it.first }.distinct().size != used.size -> "같은 정규식이 두 번 있습니다"
        else -> null
    }
    if (askDelete && term != null) AlertDialog({ askDelete = false }, title = { Text("${term.canonical} 용어를 삭제할까요?") },
        confirmButton = { TextButton({ askDelete = false; onDelete(term.id) }) { Text("삭제", color = C.bad) } },
        dismissButton = { TextButton({ askDelete = false }) { Text("취소") } }, containerColor = C.card)

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (term == null) "용어 추가" else "용어 수정", Modifier.weight(1f), color = C.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            if (term != null) TextButton({ askDelete = true }) { Text("삭제", color = C.bad) }
            IconButton(onClose) { Icon(Icons.Filled.Close, "닫기", tint = C.dim) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(canonical, { canonical = it }, Modifier.fillMaxWidth(), label = { Text("대표 표기 (canonical)") }, singleLine = true)
            OutlinedTextField(id, { id = it }, Modifier.fillMaxWidth(), label = { Text("id") }, placeholder = { Text(newId.ifEmpty { "비워 두면 자동" }) }, singleLine = true)
            tr.forEach { (l, v) -> OutlinedTextField(v.value, { v.value = it }, Modifier.fillMaxWidth(), label = { Text("${l.label} (${l.code})") }, singleLine = true) }
            OutlinedTextField(aliases, { aliases = it }, Modifier.fillMaxWidth(), label = { Text("다른 표현 (aliases), 한 줄에 하나") }, minLines = 2)
            OutlinedTextField(boost, { boost = it }, Modifier.fillMaxWidth(), label = { Text("인식 강화 단어 (stt_boost), 한 줄에 하나") }, minLines = 2)
            Title("오인식 교정 (regex_fix)")
            rules.forEachIndexed { i, (p, r) ->
                val bad = p.isNotEmpty() && GlossaryEngine.regexError(p) != null
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(p, { v -> rules = rules.toMutableList().also { it[i] = v to r } }, Modifier.weight(1f), label = { Text("정규식") }, isError = bad, singleLine = true)
                    OutlinedTextField(r, { v -> rules = rules.toMutableList().also { it[i] = p to v } }, Modifier.weight(1f), label = { Text("바꿀 말") }, singleLine = true)
                    IconButton({ rules = rules.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Filled.Close, "규칙 삭제", tint = C.dim) }
                }
            }
            TextButton({ rules = rules + ("" to "") }) { Text("교정 규칙 추가") }
        }
        Column(Modifier.padding(16.dp)) {
            error?.let { Note(it, C.dim) }
            Button({
                onSave(Term(newId, canonical.trim(), split(aliases), tr.filter { it.second.value.isNotBlank() }.associate { it.first.code to it.second.value.trim() },
                    split(boost), used.toMap(), term?.keepEnglishIn.orEmpty()))
            }, Modifier.fillMaxWidth(), enabled = error == null) { Text("저장") }
        }
    }
}
