package kr.sbkwon.fieldtalk.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.Normalizer
import java.util.regex.PatternSyntaxException

@Serializable
data class Term(
    val id: String,
    val canonical: String,
    val aliases: List<String> = emptyList(),
    val translations: Map<String, String> = emptyMap(),
    @SerialName("stt_boost") val sttBoost: List<String> = emptyList(),
    @SerialName("regex_fix") val regexFix: Map<String, String> = emptyMap(),
    /** 이 언어들로 번역할 때는 번역어 대신 canonical(영어)을 쓴다. */
    @SerialName("keep_english_in") val keepEnglishIn: List<String> = emptyList(),
) {
    fun target(lang: Lang): String =
        if (lang.code in keepEnglishIn) canonical
        else translations[lang.code]?.takeIf { it.isNotBlank() } ?: canonical
}

@Serializable
data class Preset(val description: String = "", val terms: List<Term> = emptyList())

@Serializable
data class Glossary(
    @SerialName("schema_version") val schemaVersion: String = "1.0",
    val presets: Map<String, Preset> = emptyMap(),
) {
    fun toJson(): String = json.encodeToString(this)

    /** 선택한 프리셋의 용어 + general 용어(공통). 선택한 프리셋이 앞에 와서 우선한다. */
    fun termsFor(preset: String): List<Term> {
        val own = presets[preset]?.terms.orEmpty()
        return if (preset == GENERAL) own else own + presets[GENERAL]?.terms.orEmpty()
    }

    fun upsert(preset: String, term: Term, oldId: String? = null): Glossary {
        val p = presets[preset] ?: Preset()
        val i = p.terms.indexOfFirst { it.id == (oldId ?: term.id) }
        val terms = if (i >= 0) p.terms.toMutableList().also { it[i] = term } else listOf(term) + p.terms
        return copy(presets = presets + (preset to p.copy(terms = terms)))
    }

    fun remove(preset: String, id: String): Glossary {
        val p = presets[preset] ?: return this
        return copy(presets = presets + (preset to p.copy(terms = p.terms.filter { it.id != id })))
    }

    companion object {
        const val GENERAL = "general"
        val PRESETS = listOf("footwear_material", "mold_cnc", GENERAL)
        private val json = Json { ignoreUnknownKeys = true; prettyPrint = true; encodeDefaults = false }

        fun parse(text: String): Glossary = json.decodeFromString<Glossary>(text.removePrefix("\uFEFF"))
    }
}

/** 원문에서 찾은 용어. [found]는 실제로 문장에 나온 표현, [target]은 써야 할 번역어. */
data class Match(val term: Term, val found: String, val target: String)

object GlossaryEngine {
    const val MAX_PROMPT_TERMS = 24

    fun regexError(pattern: String): String? =
        try { Regex(pattern); null } catch (e: PatternSyntaxException) { e.description ?: "잘못된 정규식" }

    /** STT 오인식 교정. 잘못된 정규식은 건너뛴다. */
    fun fix(text: String, terms: List<Term>): String {
        var out = Normalizer.normalize(text, Normalizer.Form.NFC)
        for (t in terms) for ((pattern, replacement) in t.regexFix) {
            val re = try { Regex(pattern, RegexOption.IGNORE_CASE) } catch (_: PatternSyntaxException) { continue }
            out = re.replace(out) { replacement }
        }
        return out
    }

    /**
     * 긴 표현부터 찾고, 이미 찾은 구간과 겹치면 버린다 (M-ATPU가 ATPU로 잡히지 않게).
     * 원문 언어의 번역어와 canonical, aliases를 모두 찾는다.
     * 한 글자 표현은 '실제로' 속의 '실'처럼 오탐이 많아 찾지 않는다.
     */
    fun match(text: String, terms: List<Term>, src: Lang, tgt: Lang): List<Match> {
        val s = Normalizer.normalize(text, Normalizer.Form.NFC)
        data class Cand(val key: String, val term: Term, val order: Int)
        val cands = terms.flatMapIndexed { i, t ->
            (t.aliases + t.canonical + listOfNotNull(t.translations[src.code]))
                .map { Normalizer.normalize(it.trim(), Normalizer.Form.NFC) }
                .filter { it.length >= 2 }.distinctBy { it.lowercase() }.map { Cand(it, t, i) }
        }.sortedWith(compareByDescending<Cand> { it.key.length }.thenBy { it.order })

        val taken = BooleanArray(s.length)
        val hits = mutableListOf<Pair<Int, Match>>()
        val seen = HashSet<String>()
        for (c in cands) {
            var at = s.indexOf(c.key, ignoreCase = true)
            while (at >= 0) {
                val end = at + c.key.length
                if (boundaryOk(s, at, end) && (at until end).none { taken[it] }) {
                    for (k in at until end) taken[k] = true
                    if (seen.add(c.term.id)) hits += at to Match(c.term, s.substring(at, end), c.term.target(tgt))
                }
                at = s.indexOf(c.key, at + 1, ignoreCase = true)
            }
        }
        return hits.sortedBy { it.first }.map { it.second }
    }

    /** STT 엔진에 넘길 인식 강화 단어 (해당 언어에서 나올 법한 것만). */
    fun boost(terms: List<Term>, src: Lang, limit: Int): List<String> {
        val explicit = terms.flatMap { it.sttBoost }
        val spoken = terms.mapNotNull { it.translations[src.code] }
        return (explicit + spoken).map { it.trim() }
            .filter { it.length >= 2 && (src == Lang.KO || it.none(::isHangul)) }
            .distinctBy { it.lowercase() }.take(limit)
    }

    private fun boundaryOk(s: String, start: Int, end: Int): Boolean {
        val before = s.getOrNull(start - 1)
        val after = s.getOrNull(end)
        // 라틴 문자는 단어 단위로만: 'PEBA는'은 맞고 'MSG' 속의 'SG'는 아니다.
        if (isLatin(s[start]) && before != null && isLatin(before)) return false
        if (isLatin(s[end - 1]) && after != null && isLatin(after)) return false
        // 두 글자 이하 한글은 단어 첫머리에서만: '불안감' 속의 '안감'은 아니다.
        if (end - start <= 2 && isHangul(s[start]) && before != null && isHangul(before)) return false
        return true
    }

    private fun isLatin(c: Char) =
        c.isDigit() || (c.isLetter() && Character.UnicodeScript.of(c.code) == Character.UnicodeScript.LATIN)

    private fun isHangul(c: Char) = c in '\uAC00'..'\uD7A3'
}
