package kr.sbkwon.glasstalk;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 통역 화면: ⚡ 실시간(Gemini Live) / 🎤 버튼(음성인식 + AI 교정 + 사전 번역). */
public class MainActivity extends Activity implements Live.Listener {
    private TextView status, glasses, liveLine;
    private LinearLayout log, bottom;
    private ScrollView scroll;
    private Button modeLive, modeBtn, bigBtn;
    private final Map<Live.Entry, CardV> cards = new HashMap<>();
    private SpeechRecognizer sr;
    private String listening;
    private final List<Live.Entry> btnHistory = new ArrayList<>();

    static final class CardV { LinearLayout root, rows; TextView src, label; final Map<String, TextView> tr = new HashMap<>(); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.theme(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        LinearLayout root = Ui.col(this);
        root.setBackgroundColor(Ui.BG);

        // 상단
        LinearLayout head = Ui.row(this);
        head.setPadding(Ui.dp(this, 14), Ui.dp(this, 10), Ui.dp(this, 10), Ui.dp(this, 8));
        LinearLayout tcol = Ui.col(this);
        tcol.addView(Ui.text(this, "안경 비서", 18, Ui.FG, true));
        glasses = Ui.text(this, "", 12, Ui.MUTED, false);
        tcol.addView(glasses);
        head.addView(tcol, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button meet = Ui.button(this, "🎙 회의", Ui.PANEL, Ui.FG), noti = Ui.button(this, "🔔", Ui.PANEL, Ui.FG), cfg = Ui.button(this, "⚙", Ui.PANEL, Ui.FG);
        meet.setOnClickListener(v -> startActivity(new Intent(this, MeetingActivity.class)));
        noti.setOnClickListener(v -> startActivity(new Intent(this, NotiActivity.class)));
        cfg.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        head.addView(meet); head.addView(noti, Ui.margin(this, Ui.lp(-2, -2, 0), 6, 0, 0, 0)); head.addView(cfg, Ui.margin(this, Ui.lp(-2, -2, 0), 6, 0, 0, 0));
        root.addView(head, Ui.mw());

        LinearLayout modes = Ui.row(this);
        modes.setPadding(Ui.dp(this, 14), 0, Ui.dp(this, 14), Ui.dp(this, 6));
        modeLive = Ui.button(this, "⚡ 실시간 통역", Ui.PANEL, Ui.FG);
        modeBtn = Ui.button(this, "🎤 버튼 통역 (교정)", Ui.PANEL, Ui.FG);
        modeLive.setOnClickListener(v -> setMode(true));
        modeBtn.setOnClickListener(v -> setMode(false));
        modes.addView(modeLive, Ui.lp(0, -2, 1)); modes.addView(modeBtn, Ui.margin(this, Ui.lp(0, -2, 1), 8, 0, 0, 0));
        root.addView(modes, Ui.mw());
        status = Ui.text(this, "", 13, Ui.MUTED, false);
        status.setPadding(Ui.dp(this, 16), 0, Ui.dp(this, 16), Ui.dp(this, 4));
        root.addView(status, Ui.mw());

        scroll = new ScrollView(this);
        log = Ui.col(this);
        log.setPadding(Ui.dp(this, 12), Ui.dp(this, 6), Ui.dp(this, 12), Ui.dp(this, 12));
        scroll.addView(log);
        root.addView(scroll, Ui.lp(-1, 0, 1));

        liveLine = Ui.text(this, "", 15, Ui.MUTED, false);
        liveLine.setGravity(Gravity.CENTER);
        liveLine.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 4));
        root.addView(liveLine, Ui.mw());
        bottom = Ui.col(this);
        bottom.setPadding(Ui.dp(this, 12), Ui.dp(this, 4), Ui.dp(this, 12), Ui.dp(this, 14));
        root.addView(bottom, Ui.mw());
        setContentView(root);

        List<String> need = new ArrayList<>();
        need.add(Manifest.permission.RECORD_AUDIO);
        if (Build.VERSION.SDK_INT >= 33) need.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT >= 31) need.add(Manifest.permission.BLUETOOTH_CONNECT);
        List<String> ask = new ArrayList<>();
        for (String p : need) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) ask.add(p);
        if (!ask.isEmpty()) requestPermissions(ask.toArray(new String[0]), 1);

        Speaker.init(this);
        Gloss.updateAsync(this, false, null);
        Audio.am(this).registerAudioDeviceCallback(new AudioDeviceCallback() {
            @Override public void onAudioDevicesAdded(AudioDeviceInfo[] d) { showGlasses(); }
            @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] d) { showGlasses(); }
        }, Ui.MAIN);
        if (Prefs.b(this, Prefs.TAP, true)) GlassService.send(this, GlassService.A_START);

        log.addView(Ui.text(this, "⚡ 실시간: 시작을 누르면(또는 안경을 톡 치면) 누가 어떤 언어로 말하든 자동으로 통역합니다. 한국어 번역은 안경으로, 상대 언어 번역은 폰 스피커로 나옵니다.\n\n🎤 버튼: 말할 사람의 언어 버튼을 누르고 말하면, 인식된 문장을 용어 사전으로 교정한 뒤 번역합니다.", 15, Ui.MUTED, false));
    }

    @Override protected void onResume() {
        super.onResume();
        Live.get(this).setListener(this);
        GlassService.tapListener = () -> { if (listening == null) startListen("ko"); else stopListen(); };
        showGlasses();
        setMode(Prefs.b(this, Prefs.LIVE_MODE, true));
        for (Live.Entry e : Live.get(this).history) onEntry(e);
    }

    @Override protected void onPause() {
        super.onPause();
        Live.get(this).setListener(null);
        GlassService.tapListener = null;
        stopListen();
    }

    private void showGlasses() {
        String n = Audio.glassesName(this);
        glasses.setText(n != null ? "🎧 " + n + " 연결됨" : "🎧 안경 미연결 (폰 스피커·마이크 사용)");
        glasses.setTextColor(n != null ? Ui.OK : Ui.MUTED);
    }

    private void setMode(boolean live) {
        Prefs.putB(this, Prefs.LIVE_MODE, live);
        modeLive.setTextColor(live ? Ui.OK : Ui.FG);
        modeBtn.setTextColor(!live ? Ui.OK : Ui.FG);
        modeLive.setBackground(Ui.round(Ui.PANEL, Ui.dp(this, 10), live ? Ui.OK : Ui.LINE));
        modeBtn.setBackground(Ui.round(Ui.PANEL, Ui.dp(this, 10), !live ? Ui.OK : Ui.LINE));
        bottom.removeAllViews();
        if (live) {
            stopListen();
            bigBtn = Ui.button(this, "", 0xFF2F6FD6, 0xFFFFFFFF);
            bigBtn.setTextSize(20);
            bigBtn.setMinHeight(Ui.dp(this, 84));
            bigBtn.setOnClickListener(v -> {
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1); return; }
                GlassService.send(this, Live.get(this).running() ? GlassService.A_LIVE_OFF : GlassService.A_LIVE_ON);
            });
            bottom.addView(bigBtn, Ui.mw());
            onState(Live.get(this).running(), Live.get(this).status);
        } else {
            if (Live.get(this).running()) GlassService.send(this, GlassService.A_LIVE_OFF);
            LinearLayout pads = Ui.row(this);
            for (final String k : Prefs.langs(this)) {
                Button p = Ui.button(this, L.of(k).name, L.of(k).color, 0xFF0A0F16);
                p.setTextSize(17);
                p.setMinHeight(Ui.dp(this, 76));
                p.setTag(k);
                p.setOnClickListener(v -> { if (listening != null) stopListen(); else startListen(k); });
                pads.addView(p, Ui.margin(this, Ui.lp(0, -2, 1), 3, 0, 3, 0));
            }
            bottom.addView(pads, Ui.mw());
            status.setText(Prefs.b(this, Prefs.FIX, true) && Gemini.hasKey(this) ? "AI 교정 켜짐 · 학습 용어 " + Gloss.learnedCount(this) + "개 포함" : "AI 교정 꺼짐 (⚙ 설정)");
            liveLine.setText("");
        }
    }

    // ---------- 실시간 ----------
    @Override public void onState(boolean running, String st) {
        status.setText(st);
        if (bigBtn != null) {
            bigBtn.setText(running ? "■ 통역 멈추기\n듣는 중 — 아무 언어로나 말하세요" : "▶ 실시간 통역 시작\n" + android.text.TextUtils.join(" · ", names()));
            bigBtn.setBackground(Ui.round(running ? 0xFFD9534F : 0xFF2F6FD6, Ui.dp(this, 16), 0));
        }
        if (!running) liveLine.setText("");
    }

    private List<String> names() { List<String> n = new ArrayList<>(); for (String k : Prefs.langs(this)) n.add(L.of(k).name); return n; }

    @Override public void onEntry(Live.Entry e) {
        CardV v = cards.get(e);
        if (v == null) {
            if (log.getChildCount() == 1 && !(log.getChildAt(0) instanceof LinearLayout)) log.removeAllViews();
            v = makeCard(e);
            cards.put(e, v);
            log.addView(v.root, Ui.margin(this, Ui.mw(), 0, 0, 0, 10));
        }
        L l = e.lang.isEmpty() ? null : L.of(e.lang);
        v.label.setText((l != null ? l.name : "…") + (e.aiFixed ? " · AI 교정됨" : ""));
        v.root.setBackground(Ui.round(Ui.PANEL, Ui.dp(this, 14), l != null ? l.color : Ui.LINE));
        v.src.setText(e.src);
        for (Map.Entry<String, StringBuilder> x : e.tr.entrySet()) {
            TextView t = v.tr.get(x.getKey());
            if (t == null) {
                final String k = x.getKey();
                LinearLayout r = Ui.col(this);
                r.setPadding(0, Ui.dp(this, 8), 0, 0);
                r.addView(Ui.tag(this, k), new LinearLayout.LayoutParams(-2, -2));
                t = Ui.text(this, "", 22, Ui.FG, true);
                final TextView tt = t;
                r.setOnClickListener(vv -> Speaker.speak(this, tt.getText().toString(), L.of(k).tts, !k.equals("ko") && Prefs.b(this, Prefs.SPEAKER_OUT, true)));
                r.addView(t, Ui.mw());
                v.rows.addView(r, Ui.mw());
                v.tr.put(k, t);
            }
            t.setText(x.getValue().toString());
        }
        if (Live.get(this).running() && e.src.length() > 0) liveLine.setText(e.src.length() > 60 ? "…" + e.src.substring(e.src.length() - 60) : e.src);
        scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
    }

    private CardV makeCard(final Live.Entry e) {
        CardV v = new CardV();
        v.root = Ui.card(this);
        v.label = Ui.text(this, "", 11, Ui.MUTED, false);
        v.src = Ui.text(this, "", 19, Ui.FG, true);
        v.rows = Ui.col(this);
        v.root.addView(v.label); v.root.addView(v.src); v.root.addView(v.rows);
        LinearLayout acts = Ui.row(this);
        acts.setPadding(0, Ui.dp(this, 8), 0, 0);
        final Button fix = Ui.button(this, "✨ 사전 적용", Ui.BG, Ui.FG), copy = Ui.button(this, "📋 복사", Ui.BG, Ui.FG);
        fix.setOnClickListener(x -> {
            if (!Gemini.hasKey(this)) { startActivity(new Intent(this, SettingsActivity.class)); return; }
            fix.setEnabled(false); fix.setText("교정·번역 중…");
            Live.get(this).refine(e, () -> fix.setVisibility(View.GONE));
        });
        copy.setOnClickListener(x -> {
            StringBuilder sb = new StringBuilder((e.lang.isEmpty() ? "원문" : L.of(e.lang).name) + ": " + e.src);
            for (Map.Entry<String, StringBuilder> t : e.tr.entrySet()) sb.append('\n').append(L.of(t.getKey()).name).append(": ").append(t.getValue());
            ((ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("glass", sb));
            Toast.makeText(this, "복사됨", Toast.LENGTH_SHORT).show();
        });
        acts.addView(fix); acts.addView(copy, Ui.margin(this, Ui.lp(-2, -2, 0), 8, 0, 0, 0));
        v.root.addView(acts);
        return v;
    }

    // ---------- 버튼 통역 (음성인식 → AI 교정 → 사전 번역) ----------
    private void startListen(final String lang) {
        if (listening != null || Prefs.b(this, Prefs.LIVE_MODE, true)) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1); return; }
        listening = lang;
        Speaker.stop();
        markPad(lang);
        liveLine.setText("…");
        status.setText(L.of(lang).name + " 듣는 중 — 끝나면 버튼을 한 번 더");
        final boolean glass = Prefs.b(this, Prefs.GLASS_MIC, false) && Audio.glassesName(this) != null;
        new Thread(() -> {
            if (glass) Audio.micOn(this);
            Ui.MAIN.post(() -> recognize(lang, glass));
        }).start();
    }

    private void recognize(final String lang, final boolean glass) {
        if (!lang.equals(listening)) return;
        if (sr != null) sr.destroy();
        sr = SpeechRecognizer.createSpeechRecognizer(this);
        final StringBuilder partial = new StringBuilder();
        sr.setRecognitionListener(new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle p) { }
            @Override public void onBeginningOfSpeech() { }
            @Override public void onRmsChanged(float r) { }
            @Override public void onBufferReceived(byte[] b) { }
            @Override public void onEndOfSpeech() { }
            @Override public void onEvent(int t, Bundle p) { }
            @Override public void onError(int err) { finish(partial.toString()); }
            @Override public void onPartialResults(Bundle p) {
                ArrayList<String> m = p.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                if (m != null && !m.isEmpty()) { partial.setLength(0); partial.append(m.get(0)); liveLine.setText(m.get(0)); }
            }
            @Override public void onResults(Bundle r) {
                ArrayList<String> m = r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
                finish(m != null && !m.isEmpty() ? m.get(0) : partial.toString());
            }
            void finish(String text) {
                if (glass) new Thread(() -> Audio.micOff(MainActivity.this)).start();
                listening = null; markPad(null); liveLine.setText("");
                if (text.trim().isEmpty()) { status.setText("인식된 말이 없어요. 다시 눌러주세요"); return; }
                handle(lang, text.trim());
            }
        });
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, L.of(lang).rec);
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800);
        sr.startListening(i);
    }

    private void stopListen() {
        if (sr != null && listening != null) sr.stopListening();
    }

    private void markPad(String lang) {
        if (bottom.getChildCount() == 0 || !(bottom.getChildAt(0) instanceof LinearLayout)) return;
        LinearLayout pads = (LinearLayout) bottom.getChildAt(0);
        for (int i = 0; i < pads.getChildCount(); i++) {
            View p = pads.getChildAt(i);
            boolean on = lang != null && lang.equals(p.getTag());
            p.setAlpha(lang == null || on ? 1f : 0.4f);
            if (p instanceof Button) ((Button) p).setText(L.of((String) p.getTag()).name + (on ? "\n■ 듣는 중" : ""));
        }
    }

    private void handle(final String lang, final String text) {
        final Live.Entry e = new Live.Entry();
        e.src = text; e.lang = lang;
        btnHistory.add(e);
        onEntry(e);
        status.setText(Prefs.b(this, Prefs.FIX, true) && Gemini.hasKey(this) ? "AI 교정·번역 중…" : "번역 중…");
        final List<String> targets = new ArrayList<>();
        for (String t : Prefs.langs(this)) if (!t.equals(lang)) targets.add(t);
        new Thread(() -> {
            String fixed = Prefs.b(this, Prefs.FIX, true) ? Gemini.fix(this, text, lang) : text;
            final Map<String, String> r = Gemini.translate(this, fixed, lang, targets);
            Ui.MAIN.post(() -> {
                if (!fixed.equals(text)) { e.src = fixed + "\n(인식: " + text + ")"; e.aiFixed = true; }
                for (Map.Entry<String, String> x : r.entrySet()) e.tr.put(x.getKey(), new StringBuilder(x.getValue()));
                onEntry(e);
                status.setText("완료 · 카드를 누르면 다시 들려줘요");
                if (Prefs.b(this, Prefs.AUTO_VOICE, true)) {
                    if (!lang.equals("ko") && r.containsKey("ko")) Speaker.speak(this, r.get("ko"), L.of("ko").tts, false);
                    else { String p = Prefs.partner(this); if (r.containsKey(p)) Speaker.speak(this, r.get(p), L.of(p).tts, Prefs.b(this, Prefs.SPEAKER_OUT, true)); }
                }
            });
        }).start();
    }

    @Override protected void onDestroy() { if (sr != null) sr.destroy(); super.onDestroy(); }
}
