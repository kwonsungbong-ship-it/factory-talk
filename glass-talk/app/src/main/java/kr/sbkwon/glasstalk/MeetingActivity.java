package kr.sbkwon.glasstalk;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;

/** 회의 녹음 → Gemini 전사(용어 사전·학습 용어 포함) → 화자별 대화록·번역·요약. */
public class MeetingActivity extends Activity {
    private Button recBtn;
    private TextView timer;
    private LinearLayout list;
    private final Runnable tick = new Runnable() { @Override public void run() { update(); Ui.MAIN.postDelayed(this, 1000); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.theme(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.col(this);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        root.addView(Ui.text(this, "🎙 회의 녹음·전사", 20, Ui.FG, true));
        root.addView(Ui.text(this, "녹음 후 '전사'를 누르면 Gemini가 화자별 대화록, 한국어 번역, 요약·결정 사항·할 일을 만들어요. 공장 용어 사전과 매일 학습 용어를 같이 사용합니다. 화면이 꺼져도 녹음은 계속돼요.", 13, Ui.MUTED, false));
        root.addView(Ui.gap(this, 12));
        recBtn = Ui.button(this, "", 0xFFD9534F, 0xFFFFFFFF);
        recBtn.setTextSize(19); recBtn.setMinHeight(Ui.dp(this, 72));
        recBtn.setOnClickListener(v -> GlassService.send(this, GlassService.A_REC));
        root.addView(recBtn, Ui.mw());
        timer = Ui.text(this, "", 14, Ui.MUTED, false);
        root.addView(timer);
        Button imp = Ui.button(this, "📂 폰의 녹음 파일 가져오기 (공식 앱 녹음 등)", Ui.PANEL, Ui.FG);
        imp.setOnClickListener(v -> startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("audio/*"), 7));
        root.addView(imp, Ui.margin(this, Ui.mw(), 0, 8, 0, 0));
        root.addView(Ui.gap(this, 16));
        root.addView(Ui.text(this, "녹음 목록", 16, Ui.FG, true));
        list = Ui.col(this);
        root.addView(list, Ui.mw());
        sv.addView(root);
        setContentView(sv);
    }

    @Override protected void onResume() { super.onResume(); Ui.MAIN.post(tick); }
    @Override protected void onPause() { super.onPause(); Ui.MAIN.removeCallbacks(tick); }

    private int lastCount = -1; private boolean lastOn;

    private void update() {
        boolean on = Rec.on();
        recBtn.setText(on ? "■ 녹음 멈추기" : "● 녹음 시작");
        recBtn.setBackground(Ui.round(on ? 0xFF8B2E2B : 0xFFD9534F, Ui.dp(this, 14), 0));
        if (on) { long s = (System.currentTimeMillis() - Rec.startedAt) / 1000; timer.setText(String.format(Locale.US, "녹음 중 %02d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)); }
        else timer.setText(Prefs.b(this, Prefs.GLASS_MIC, false) ? "마이크: 안경 (⚙에서 변경)" : "마이크: 폰 (⚙에서 변경)");
        File[] fs = Rec.dir(this).listFiles((d, n) -> !n.endsWith(".txt"));
        int cnt = fs == null ? 0 : fs.length;
        if (cnt != lastCount || on != lastOn) { lastCount = cnt; lastOn = on; render(fs); }
    }

    private void render(File[] fs) {
        list.removeAllViews();
        if (fs == null || fs.length == 0) { list.addView(Ui.text(this, "아직 녹음이 없어요", 14, Ui.MUTED, false)); return; }
        Arrays.sort(fs, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        for (final File f : fs) {
            if (Rec.on() && f.equals(Rec.file)) continue;
            LinearLayout c = Ui.card(this);
            File t = TranscriptActivity.txt(f);
            c.addView(Ui.text(this, f.getName(), 15, Ui.FG, true));
            c.addView(Ui.text(this, new SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(new Date(f.lastModified())) + " · " + (f.length() / 1024) + "KB" + (t.exists() ? " · ✅ 전사됨" : ""), 12, Ui.MUTED, false));
            c.setOnClickListener(v -> startActivity(new Intent(this, TranscriptActivity.class).putExtra("f", f.getAbsolutePath())));
            list.addView(c, Ui.margin(this, Ui.mw(), 0, 8, 0, 0));
        }
    }

    @Override protected void onActivityResult(int req, int res, Intent data) {
        if (req != 7 || res != RESULT_OK || data == null) return;
        final Uri u = data.getData();
        new Thread(() -> {
            try {
                String name = "import_" + System.currentTimeMillis();
                try (Cursor cur = getContentResolver().query(u, null, null, null, null)) {
                    if (cur != null && cur.moveToFirst()) { int i = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (i >= 0) name = cur.getString(i); }
                }
                File out = new File(Rec.dir(this), name.replaceAll("[^\\w.\\-가-힣]", "_"));
                try (InputStream in = getContentResolver().openInputStream(u); FileOutputStream o = new FileOutputStream(out)) {
                    byte[] buf = new byte[65536]; int n; while ((n = in.read(buf)) > 0) o.write(buf, 0, n);
                }
                Ui.MAIN.post(() -> { lastCount = -1; Toast.makeText(this, "가져옴: " + out.getName(), Toast.LENGTH_SHORT).show(); });
            } catch (Exception e) { Ui.MAIN.post(() -> Toast.makeText(this, "가져오기 실패: " + e.getMessage(), Toast.LENGTH_LONG).show()); }
        }).start();
    }
}
