package kr.sbkwon.glasstalk;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class TranscriptActivity extends Activity {
    private File f;
    private TextView body, msg;
    private Button go;
    private MediaPlayer mp;
    private static final List<String> busy = new ArrayList<>();

    public static File txt(File audio) { return new File(audio.getParentFile(), audio.getName() + ".txt"); }

    static String mime(String n) {
        n = n.toLowerCase();
        if (n.endsWith(".mp3")) return "audio/mp3";
        if (n.endsWith(".wav")) return "audio/wav";
        if (n.endsWith(".ogg") || n.endsWith(".opus")) return "audio/ogg";
        if (n.endsWith(".flac")) return "audio/flac";
        if (n.endsWith(".m4a") || n.endsWith(".mp4")) return "audio/mp4";
        return "audio/aac";
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.theme(this);
        f = new File(getIntent().getStringExtra("f"));
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.col(this);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        root.addView(Ui.text(this, f.getName(), 17, Ui.FG, true));
        LinearLayout acts = Ui.row(this);
        Button play = Ui.button(this, "▶ 듣기", Ui.PANEL, Ui.FG);
        play.setOnClickListener(v -> togglePlay(play));
        go = Ui.button(this, "📝 전사하기", 0xFF2F6FD6, 0xFFFFFFFF);
        go.setOnClickListener(v -> transcribe());
        Button copy = Ui.button(this, "📋", Ui.PANEL, Ui.FG), share = Ui.button(this, "공유", Ui.PANEL, Ui.FG), del = Ui.button(this, "🗑", Ui.PANEL, Ui.FG);
        copy.setOnClickListener(v -> { ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("t", body.getText())); Toast.makeText(this, "복사됨", Toast.LENGTH_SHORT).show(); });
        share.setOnClickListener(v -> startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, f.getName()).putExtra(Intent.EXTRA_TEXT, body.getText().toString()), "공유")));
        del.setOnClickListener(v -> new AlertDialog.Builder(this).setMessage("이 녹음과 전사본을 삭제할까요?").setPositiveButton("삭제", (d, w) -> { txt(f).delete(); f.delete(); finish(); }).setNegativeButton("취소", null).show());
        acts.addView(play); acts.addView(go, Ui.margin(this, Ui.lp(-2, -2, 0), 6, 0, 0, 0)); acts.addView(copy, Ui.margin(this, Ui.lp(-2, -2, 0), 6, 0, 0, 0));
        acts.addView(share, Ui.margin(this, Ui.lp(-2, -2, 0), 6, 0, 0, 0)); acts.addView(del, Ui.margin(this, Ui.lp(-2, -2, 0), 6, 0, 0, 0));
        root.addView(acts, Ui.margin(this, Ui.mw(), 0, 8, 0, 8));
        msg = Ui.text(this, "", 13, Ui.MUTED, false);
        root.addView(msg);
        body = Ui.text(this, "", 15, Ui.FG, false);
        body.setTextIsSelectable(true);
        body.setLineSpacing(0, 1.25f);
        root.addView(body, Ui.margin(this, Ui.mw(), 0, 8, 0, 0));
        sv.addView(root);
        setContentView(sv);
        load();
    }

    private void load() {
        File t = txt(f);
        if (t.exists()) {
            try (FileInputStream in = new FileInputStream(t)) { body.setText(Net.read(in)); } catch (Exception ignored) { }
            go.setText("📝 다시 전사");
            msg.setText("");
        } else {
            body.setText("");
            msg.setText(busy.contains(f.getName()) ? "전사 진행 중… (나갔다 와도 계속돼요)" : "아직 전사하지 않았어요. 요약 언어: " + L.of(Prefs.s(this, "sum_lang", "ko")).name + " (⚙에서 변경)");
        }
    }

    private void transcribe() {
        if (!Gemini.hasKey(this)) { startActivity(new Intent(this, SettingsActivity.class)); return; }
        synchronized (busy) { if (busy.contains(f.getName())) return; busy.add(f.getName()); }
        go.setEnabled(false);
        final String name = f.getName();
        new Thread(() -> {
            String out; boolean ok = false;
            try {
                out = Gemini.transcribe(getApplicationContext(), f, mime(name), Prefs.s(this, "sum_lang", "ko"), m -> Ui.MAIN.post(() -> msg.setText(m)));
                try (FileOutputStream o = new FileOutputStream(txt(f))) { o.write(out.getBytes(StandardCharsets.UTF_8)); }
                ok = true;
            } catch (Exception e) { out = "전사 실패: " + e.getMessage(); }
            synchronized (busy) { busy.remove(name); }
            final String fo = out; final boolean fok = ok;
            Ui.MAIN.post(() -> { go.setEnabled(true); if (fok) load(); else msg.setText(fo); });
        }).start();
    }

    private void togglePlay(Button b) {
        if (mp != null) { mp.release(); mp = null; b.setText("▶ 듣기"); return; }
        try { mp = new MediaPlayer(); mp.setDataSource(f.getAbsolutePath()); mp.prepare(); mp.start(); b.setText("■ 멈춤"); mp.setOnCompletionListener(m -> { m.release(); mp = null; b.setText("▶ 듣기"); }); }
        catch (Exception e) { Toast.makeText(this, "재생 실패", Toast.LENGTH_SHORT).show(); }
    }

    @Override protected void onDestroy() { if (mp != null) mp.release(); super.onDestroy(); }
}
