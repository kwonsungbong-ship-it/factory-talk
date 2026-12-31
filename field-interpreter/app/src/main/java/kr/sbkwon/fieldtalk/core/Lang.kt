package kr.sbkwon.fieldtalk.core

/** 지원 언어. [english]는 LLM 프롬프트용, [locale]은 Azure와 Android TTS용. */
enum class Lang(val code: String, val label: String, val english: String, val locale: String) {
    KO("ko", "한국어", "Korean", "ko-KR"),
    EN("en", "English", "English", "en-US"),
    VI("vi", "Tiếng Việt", "Vietnamese", "vi-VN"),
    ZH("zh", "中文", "Simplified Chinese", "zh-CN"),
    JA("ja", "日本語", "Japanese", "ja-JP");

    companion object {
        fun of(code: String?): Lang = entries.firstOrNull { it.code == code } ?: KO
    }
}
