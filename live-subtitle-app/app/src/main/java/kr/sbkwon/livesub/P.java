package kr.sbkwon.livesub;

import android.content.Context;
import android.content.SharedPreferences;

/** 설정 저장. */
public final class P {
    public static SharedPreferences p(Context c) { return c.getSharedPreferences("sub", Context.MODE_PRIVATE); }

    public static String key(Context c) {
        String k = p(c).getString("key", "").trim();
        return k.isEmpty() ? BuildConfig.GEMINI_KEY : k;
    }
    public static boolean builtinKey() { String k = BuildConfig.GEMINI_KEY; return k.startsWith("AIza") || k.startsWith("AQ."); }

    public static int i(Context c, String k, int d) { return p(c).getInt(k, d); }
    public static boolean b(Context c, String k, boolean d) { return p(c).getBoolean(k, d); }
    public static String s(Context c, String k, String d) { return p(c).getString(k, d); }
    public static void put(Context c, String k, Object v) {
        SharedPreferences.Editor e = p(c).edit();
        if (v instanceof Integer) e.putInt(k, (Integer) v);
        else if (v instanceof Boolean) e.putBoolean(k, (Boolean) v);
        else e.putString(k, String.valueOf(v));
        e.apply();
    }

    // 키와 기본값
    public static final String SOURCE = "source";          // mic / system / both
    public static final String KO_TO = "ko_to";            // vi / en / ja / zh / ""(끄기)
    public static final String TEXT_COLOR = "text_color";
    public static final String BG_COLOR = "bg_color";
    public static final String BG_ALPHA = "bg_alpha";      // 0~100, 0이면 글자만
    public static final String FONT_SP = "font_sp";
    public static final String WIDTH_PCT = "width_pct";
    public static final String LINES = "lines";            // 표시할 문장 수
    public static final String OUTLINE = "outline";
    public static final String ORIGINAL = "original";      // 원문 함께 표시
    public static final String LOCK = "lock";              // 위치 고정(터치 통과)
    public static final String POS_X = "pos_x", POS_Y = "pos_y";

    public static final int DEF_TEXT = 0xFFFFFFFF, DEF_BG = 0xFF000000;

    /** Live API 목표 언어 코드 (Glass Talk와 같은 값). */
    public static String live(String k) { return "zh".equals(k) ? "zh-Hans" : k; }

    public static final String[][] LANGS = {{"vi", "베트남어"}, {"en", "영어"}, {"ja", "일본어"}, {"zh", "중국어"}, {"", "끄기"}};
}
