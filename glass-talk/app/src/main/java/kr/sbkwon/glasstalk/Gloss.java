package kr.sbkwon.glasstalk;

import android.content.Context;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.nio.charset.StandardCharsets;

/** 용어 사전: 앱에 들어 있는 기본 사전(glossary.txt) + 매일 자동 학습 용어(GitHub Pages). */
public final class Gloss {
    public static final String LEARNED_URL = "https://kwonsungbong-ship-it.github.io/factory-talk/glossary-learned.txt";
    private static String base;

    public static synchronized String base(Context c) {
        if (base == null) {
            try { base = Net.read(c.getAssets().open("glossary.txt")); } catch (Exception e) { base = ""; }
        }
        return base;
    }

    private static File learnedFile(Context c) { return new File(c.getFilesDir(), "glossary-learned.txt"); }

    public static String learned(Context c) {
        try (FileInputStream in = new FileInputStream(learnedFile(c))) { return Net.read(in); } catch (Exception e) { return ""; }
    }

    public static int learnedCount(Context c) {
        int n = 0;
        for (String l : learned(c).split("\n")) if (l.contains("=") && !l.trim().startsWith("#")) n++;
        return n;
    }

    public static long learnedAt(Context c) { return Prefs.p(c).getLong("learned_at", 0); }

    public static String all(Context c) {
        String l = learned(c).trim();
        return l.isEmpty() ? base(c) : base(c) + "\n# 자동 학습 용어 (매일 업데이트)\n" + l;
    }

    /** 6시간마다(또는 force) 학습 용어를 내려받는다. 백그라운드 스레드에서 호출. */
    public static boolean update(Context c, boolean force) {
        if (!force && System.currentTimeMillis() - learnedAt(c) < 6 * 3600_000L) return false;
        try {
            Net.Resp r = Net.req("GET", LEARNED_URL + "?t=" + System.currentTimeMillis(), null, null, 15000);
            Prefs.p(c).edit().putLong("learned_at", System.currentTimeMillis()).apply();
            if (r.code == 200 && r.body.contains("=")) {
                try (FileOutputStream o = new FileOutputStream(learnedFile(c))) { o.write(r.body.getBytes(StandardCharsets.UTF_8)); }
                return true;
            }
        } catch (Exception ignored) { }
        return false;
    }

    public static void updateAsync(final Context c, final boolean force, final Runnable done) {
        final Context app = c.getApplicationContext();
        new Thread(() -> { update(app, force); if (done != null) Ui.MAIN.post(done); }).start();
    }
}
