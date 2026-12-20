package kr.sbkwon.glasstalk;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

public final class Prefs {
    public static SharedPreferences p(Context c) { return c.getSharedPreferences("gt", Context.MODE_PRIVATE); }

    public static String key(Context c) {
        String k = p(c).getString("key", "").trim();
        return k.isEmpty() ? BuildConfig.GEMINI_KEY : k;
    }
    public static boolean builtinKey() { String k = BuildConfig.GEMINI_KEY; return k.startsWith("AIza") || k.startsWith("AQ."); }

    public static boolean b(Context c, String k, boolean d) { return p(c).getBoolean(k, d); }
    public static void putB(Context c, String k, boolean v) { p(c).edit().putBoolean(k, v).apply(); }
    public static String s(Context c, String k, String d) { return p(c).getString(k, d); }
    public static void putS(Context c, String k, String v) { p(c).edit().putString(k, v).apply(); }

    /** 켜진 언어. 한국어는 항상 첫 번째. */
    public static List<String> langs(Context c) {
        List<String> out = new ArrayList<>();
        out.add("ko");
        for (String k : p(c).getString("langs", "ko,vi,zh").split(",")) {
            k = k.trim();
            if (L.ALL.containsKey(k) && !out.contains(k)) out.add(k);
        }
        if (out.size() < 2) out.add("vi");
        return out;
    }
    public static void langs(Context c, List<String> l) { p(c).edit().putString("langs", android.text.TextUtils.join(",", l)).apply(); }

    /** 상대방 주 언어 = 한국어 다음 첫 언어. */
    public static String partner(Context c) { return langs(c).get(1); }

    // 설정 키
    public static final String LIVE_MODE = "live_mode";        // true: 실시간, false: 버튼
    public static final String GLASS_MIC = "glass_mic";        // 안경 마이크 사용
    public static final String SPEAKER_OUT = "speaker_out";    // 상대 번역은 폰 스피커
    public static final String AUTO_VOICE = "auto_voice";      // 번역 음성 자동 재생
    public static final String FIX = "fix";                    // AI 교정
    public static final String TAP = "tap";                    // 안경 터치로 통역 켜기/끄기
}
