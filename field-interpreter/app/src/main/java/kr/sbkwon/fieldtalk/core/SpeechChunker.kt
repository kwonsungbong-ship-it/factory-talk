package kr.sbkwon.fieldtalk.core

/**
 * 번역이 스트리밍되는 동안 문장이 끝나는 대로 잘라 TTS로 보낸다.
 * 첫 소리를 빨리 내기 위해 긴 문장은 쉼표에서도 자른다. '1.2 mm'의 점에서는 자르지 않는다.
 */
class SpeechChunker(private val commaAfter: Int = 40) {
    private val buf = StringBuilder()

    fun push(delta: String): List<String> {
        buf.append(delta)
        val out = mutableListOf<String>()
        while (true) {
            val cut = cutPoint() ?: break
            buf.substring(0, cut).trim().takeIf { it.isNotEmpty() }?.let(out::add)
            buf.delete(0, cut)
        }
        return out
    }

    fun flush(): String? = buf.toString().trim().also { buf.clear() }.takeIf { it.isNotEmpty() }

    private fun cutPoint(): Int? {
        for (i in buf.indices) {
            val next = buf.getOrNull(i + 1)
            when (buf[i]) {
                '。', '！', '？', '\n' -> return i + 1
                // 라틴식 문장부호는 뒤에 공백이 확인된 뒤에만 (다음 글자가 아직 안 왔으면 기다린다)
                '.', '!', '?' -> if (next != null && next.isWhitespace() && !endsWithListNumber(i)) return i + 1
                ',' -> if (i >= commaAfter && next != null && next.isWhitespace()) return i + 1
                '，', '、' -> if (i >= commaAfter / 2) return i + 1
            }
        }
        return null
    }

    /** "1. " 같은 번호 매김이나 "No. "에서는 자르지 않는다. */
    private fun endsWithListNumber(dot: Int): Boolean {
        val head = buf.substring(0, dot).trim()
        return head.length <= 3 && head.all { it.isDigit() } || head.endsWith("No", true) && head.length <= 3
    }
}
