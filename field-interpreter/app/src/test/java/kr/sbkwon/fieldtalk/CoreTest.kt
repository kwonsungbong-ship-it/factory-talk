package kr.sbkwon.fieldtalk

import kr.sbkwon.fieldtalk.core.*
import kr.sbkwon.fieldtalk.ui.historyCsv
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.sin

class CoreTest {
    private val g = Glossary.parse(File("src/main/assets/glossary.json").readText())

    @Test fun bundledGlossaryIsValid() {
        assertEquals(Glossary.PRESETS.toSet(), g.presets.keys)
        for ((name, p) in g.presets) {
            assertEquals("중복 id: $name", p.terms.size, p.terms.map { it.id }.toSet().size)
            for (t in p.terms) for (r in t.regexFix.keys) assertNull("${t.id}: $r", GlossaryEngine.regexError(r))
        }
        for (p in Glossary.PRESETS - Glossary.GENERAL) for (t in g.presets[p]!!.terms)
            assertEquals(t.id, Lang.entries.map { it.code }.toSet(), t.translations.keys)
        assertEquals(g, Glossary.parse(g.toJson()))
    }

    @Test fun matchesTerms() {
        val t = g.termsFor("footwear_material")
        val m = GlossaryEngine.match("미드솔 경도를 확인해 주세요", t, Lang.KO, Lang.VI)
        assertEquals("미드솔", m.first().found)
        assertEquals("đế giữa", m.first().target)
        // 단어 속에 우연히 든 글자는 잡지 않는다
        val a = listOf(Term("x", "SG", translations = mapOf("ko" to "비중")), Term("y", "lining", listOf("안감")))
        assertTrue(GlossaryEngine.match("MSG 불안감", a, Lang.KO, Lang.EN).isEmpty())
        assertEquals(2, GlossaryEngine.match("SG는 안감에", a, Lang.KO, Lang.EN).size)
    }

    @Test fun longestTermWinsAndRegexFixes() {
        val t = listOf(Term("a", "ATPU"), Term("b", "M-ATPU"), Term("c", "PEBA", regexFix = mapOf("페\\s?바" to "PEBA", "(" to "x")))
        assertEquals(listOf("b"), GlossaryEngine.match("M-ATPU 샘플", t, Lang.KO, Lang.EN).map { it.term.id })
        assertEquals("PEBA 폼 $1", GlossaryEngine.fix("페 바 폼 \$1", t))
    }

    @Test fun upsertAndRename() {
        val g2 = g.upsert("mold_cnc", Term("new_one", "new")).let { it.upsert("mold_cnc", Term("renamed", "new"), "new_one") }
        assertEquals(g.presets["mold_cnc"]!!.terms.size + 1, g2.presets["mold_cnc"]!!.terms.size)
        assertEquals("renamed", g2.presets["mold_cnc"]!!.terms.first().id)
        assertEquals(g, g2.remove("mold_cnc", "renamed"))
    }

    @Test fun chunkerKeepsAllTextAndDecimals() {
        val c = SpeechChunker(); val out = mutableListOf<String>()
        "Set it to 1.2 mm. Then check hardness 45. Done".forEach { out += c.push(it.toString()) }
        c.flush()?.let(out::add)
        assertEquals("Set it to 1.2 mm. Then check hardness 45. Done", out.joinToString(" ") { it.trim() })
        assertTrue(out.size >= 2); assertTrue(out.none { it.trim().endsWith("1.") })
    }

    private fun tone(ms: Int, amp: Int, rate: Int = 16000) = ByteArray(rate * ms / 1000 * 2).also { b ->
        for (i in 0 until b.size / 2) { val v = (amp * sin(2 * PI * 300 * i / rate)).toInt(); b[2 * i] = v.toByte(); b[2 * i + 1] = (v shr 8).toByte() }
    }

    @Test fun segmenterCutsOneUtterance() {
        val s = Segmenter(16000); val out = mutableListOf<ByteArray>()
        repeat(20) { s.push(tone(40, 30))?.let(out::add) }
        repeat(25) { s.push(tone(40, 8000))?.let(out::add) }
        repeat(25) { s.push(tone(40, 30))?.let(out::add) }
        assertEquals(1, out.size)
        assertTrue(out[0].size / 32 in 1000..2000)
        assertEquals(44 + 10, wav(ByteArray(10), 16000).size)
    }

    @Test fun speechClockFindsEndOfSpeech() {
        val c = SpeechClock(); var t = 1000L
        repeat(20) { c.onFrame(tone(40, 30), t); t += 40 }
        repeat(25) { c.onFrame(tone(40, 8000), t); t += 40 }
        val end = t - 40
        repeat(10) { c.onFrame(tone(40, 30), t); t += 40 }
        assertEquals(end, c.take(t)); assertNull(c.take(t))
    }

    @Test fun stats() {
        fun turn(id: Long, ms: Long?) = Turn(id, 0, Lang.KO, Lang.EN, "a", "=a\"b", latency = Latency(total = ms))
        assertNull(latencyStats(listOf(turn(1, null))))
        assertEquals(LatencyStats(4, 1000, 2000, 75), latencyStats(listOf(turn(1, 900), turn(2, 1000), turn(3, 1400), turn(4, 2000), turn(5, null))))
        assertTrue(historyCsv(listOf(turn(1, 5))).contains("\"'=a\"\"b\""))
    }
}
