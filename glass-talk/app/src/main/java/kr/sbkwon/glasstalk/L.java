package kr.sbkwon.glasstalk;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** 지원 언어 정의 (Factory Talk와 같은 5개 언어). */
public final class L {
    public final String key, name, rec, gt, live, en;
    public final Locale tts;
    public final int color;

    L(String key, String name, String rec, Locale tts, String gt, String live, String en, int color) {
        this.key = key; this.name = name; this.rec = rec; this.tts = tts; this.gt = gt; this.live = live; this.en = en; this.color = color;
    }

    public static final Map<String, L> ALL = new LinkedHashMap<>();
    static {
        add(new L("ko", "한국어", "ko-KR", Locale.KOREA, "ko", "ko", "Korean", 0xFF4F8EF7));
        add(new L("vi", "Tiếng Việt", "vi-VN", new Locale("vi", "VN"), "vi", "vi", "Vietnamese", 0xFFE4B43B));
        add(new L("zh", "中文", "zh-CN", Locale.SIMPLIFIED_CHINESE, "zh-CN", "zh-Hans", "Simplified Chinese", 0xFFEF6A5A));
        add(new L("en", "English", "en-US", Locale.US, "en", "en", "English", 0xFF3CCF8A));
        add(new L("ja", "日本語", "ja-JP", Locale.JAPAN, "ja", "ja", "Japanese", 0xFFB388FF));
    }
    private static void add(L l) { ALL.put(l.key, l); }

    public static L of(String k) { L l = ALL.get(k); return l != null ? l : ALL.get("ko"); }

    /** Live API의 languageCode(vi-VN, cmn, zh-Hans 등)를 앱 키로. */
    public static String keyOf(String code) {
        if (code == null) return "";
        code = code.toLowerCase(Locale.ROOT);
        if (code.startsWith("zh") || code.startsWith("cmn")) return "zh";
        String k = code.length() >= 2 ? code.substring(0, 2) : code;
        return ALL.containsKey(k) ? k : "";
    }
}
