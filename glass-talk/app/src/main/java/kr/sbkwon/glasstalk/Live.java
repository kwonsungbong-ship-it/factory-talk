package kr.sbkwon.glasstalk;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * 실시간 통역 엔진 (Gemini Live Translate).
 * 켜진 언어마다 Live 세션 1개(목표 언어 고정, echo 끔)를 열고 같은 마이크 소리를 모두에게 보낸다.
 * 누가 어떤 언어로 말하든 나머지 언어로 동시에 번역된다.
 * 소리: 한국어 번역 → 안경(블루투스), 상대 언어 번역 → 폰 스피커(설정 시).
 */
public final class Live {
    static final String WS = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=";
    static final String[] MODELS = {"gemini-4-live-translate", "gemini-3.5-live-translate-preview"};

    public static final class Entry {
        public String src = "", lang = "", srcFrom;
        public final LinkedHashMap<String, StringBuilder> tr = new LinkedHashMap<>();
        public final long time = System.currentTimeMillis();
        public boolean aiFixed;
    }

    public interface Listener {
        void onEntry(Entry e);
        void onState(boolean running, String status);
    }

    private static Live I;
    public static synchronized Live get(Context c) { if (I == null) I = new Live(c.getApplicationContext()); return I; }

    private final Context app;
    private final OkHttpClient http = new OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build();
    private final List<Sess> sess = new ArrayList<>();
    private final Map<String, Player> players = new HashMap<>();
    public final List<Entry> history = new ArrayList<>();
    private Listener ui;
    private volatile boolean running;
    private boolean glassMic, speakerOut, autoVoice;
    private String partner = "vi";
    private Thread mic;
    private volatile long speakerBusyUntil;
    private Entry cur;
    private long lastIn;
    public String status = "";

    private Live(Context c) { app = c; }

    public boolean running() { return running; }
    public void setListener(Listener l) { ui = l; }

    private Runnable svc;
    public void setListenerService(Runnable r) { svc = r; }
    private void state(String s) { status = s; Ui.MAIN.post(() -> { if (ui != null) ui.onState(running, status); if (svc != null) svc.run(); }); }
    private void changed(Entry e) { if (ui != null) ui.onEntry(e); }

    static final class Combo { final String model; final boolean nested; Combo(String m, boolean n) { model = m; nested = n; } }

    final class Sess {
        final String target; final List<Combo> combos; final int attempt; final Combo combo;
        WebSocket ws; volatile boolean ready, dead; Entry card; long lastOut;
        Sess(String t, List<Combo> cs, int a) { target = t; combos = cs; attempt = a; combo = cs.get(a); }
    }

    private List<Combo> combos() {
        List<Combo> l = new ArrayList<>();
        for (String m : MODELS) { l.add(new Combo(m, true)); l.add(new Combo(m, false)); }
        String saved = Prefs.s(app, "lt_combo", "");
        for (int i = 0; i < l.size(); i++) {
            Combo c = l.get(i);
            if ((c.model + "|" + c.nested).equals(saved) && i > 0) { l.remove(i); l.add(0, c); break; }
        }
        return l;
    }

    public void toggle() { if (running) stop(); else start(); }

    public synchronized void start() {
        if (running) return;
        if (!Gemini.hasKey(app)) { state("Gemini API 키가 필요해요 (⚙ 설정)"); return; }
        running = true;
        glassMic = Prefs.b(app, Prefs.GLASS_MIC, false);
        speakerOut = Prefs.b(app, Prefs.SPEAKER_OUT, true);
        autoVoice = Prefs.b(app, Prefs.AUTO_VOICE, true);
        partner = Prefs.partner(app);
        cur = null;
        state("연결 중…");
        new Thread(() -> {
            if (glassMic && !Audio.micOn(app)) state("안경 마이크를 못 켰어요 — 폰 마이크로 계속");
            List<Combo> cs = combos();
            synchronized (sess) { for (String t : Prefs.langs(app)) sess.add(open(t, cs, 0)); }
            mic = new Thread(this::micLoop, "live-mic");
            mic.start();
        }).start();
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
        synchronized (sess) { for (Sess s : sess) { s.dead = true; try { s.ws.close(1000, null); } catch (Exception ignored) { } } sess.clear(); }
        try { if (mic != null) mic.join(1500); } catch (InterruptedException ignored) { }
        synchronized (players) { for (Player p : players.values()) p.release(); players.clear(); }
        if (glassMic) Audio.micOff(app);
        state("멈춤");
    }

    // ---------- 세션 ----------
    private Sess open(final String target, final List<Combo> cs, final int attempt) {
        final Sess s = new Sess(target, cs, attempt);
        Request req = new Request.Builder().url(WS + Prefs.key(app)).build();
        s.ws = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response r) {
                try {
                    JSONObject tc = new JSONObject().put("targetLanguageCode", L.of(target).live).put("echoTargetLanguage", false);
                    JSONObject gc = new JSONObject().put("responseModalities", new JSONArray().put("AUDIO")).put("translationConfig", tc);
                    JSONObject setup = new JSONObject().put("model", "models/" + s.combo.model);
                    if (s.combo.nested) { gc.put("inputAudioTranscription", new JSONObject()); gc.put("outputAudioTranscription", new JSONObject()); }
                    else { setup.put("inputAudioTranscription", new JSONObject()); setup.put("outputAudioTranscription", new JSONObject()); }
                    setup.put("generationConfig", gc);
                    ws.send(new JSONObject().put("setup", setup).toString());
                } catch (Exception ignored) { }
            }
            @Override public void onMessage(WebSocket ws, String text) { handle(s, text); }
            @Override public void onMessage(WebSocket ws, ByteString bytes) { handle(s, bytes.utf8()); }
            @Override public void onClosing(WebSocket ws, int code, String reason) { ws.close(1000, null); closed(s, code, reason); }
            @Override public void onFailure(WebSocket ws, Throwable t, Response r) { closed(s, r != null ? r.code() : -1, String.valueOf(t.getMessage())); }
        });
        return s;
    }

    private void closed(Sess s, int code, String reason) {
        if (s.dead || !running) return;
        s.dead = true;
        Sess next = null;
        if (!s.ready) {
            if (reason != null && reason.matches("(?is).*(api key|permission|denied).*")) { state("API 키가 거부됐어요: " + reason); Ui.MAIN.post(this::stop); return; }
            if (s.attempt + 1 >= s.combos.size()) { state("실시간 통역 연결 실패 (" + code + " " + reason + ")"); Ui.MAIN.post(this::stop); return; }
            next = open(s.target, s.combos, s.attempt + 1);
        } else {
            try { Thread.sleep(400); } catch (InterruptedException ignored) { }
            if (!running) return;
            next = open(s.target, combos(), 0);
        }
        synchronized (sess) { int i = sess.indexOf(s); if (i >= 0) sess.set(i, next); else sess.add(next); }
    }

    private void handle(final Sess s, String text) {
        try {
            final JSONObject m = new JSONObject(text);
            if (m.has("setupComplete")) {
                s.ready = true;
                Prefs.putS(app, "lt_combo", s.combo.model + "|" + s.combo.nested);
                state("실시간 통역 중 · " + s.combo.model.replace("gemini-", "").replace("-preview", ""));
                return;
            }
            final JSONObject sc = m.optJSONObject("serverContent");
            if (sc == null) return;
            final JSONObject in = sc.optJSONObject("inputTranscription"), out = sc.optJSONObject("outputTranscription");
            final List<byte[]> audio = new ArrayList<>();
            JSONObject mt = sc.optJSONObject("modelTurn");
            JSONArray parts = mt != null ? mt.optJSONArray("parts") : null;
            for (int i = 0; parts != null && i < parts.length(); i++) {
                JSONObject inl = parts.getJSONObject(i).optJSONObject("inlineData");
                if (inl != null && inl.has("data")) audio.add(Base64.decode(inl.getString("data"), Base64.DEFAULT));
            }
            final boolean done = sc.optBoolean("turnComplete") || sc.optBoolean("generationComplete");
            Ui.MAIN.post(() -> {
                if (in != null && in.optString("text").length() > 0) inputText(s, in.optString("text"), in.optString("languageCode"));
                if (out != null && out.optString("text").length() > 0) outputText(s, out.optString("text"));
                for (byte[] a : audio) play(s, a);
                if (done) s.card = null;
            });
        } catch (Exception ignored) { }
    }

    // ---------- 화면용 기록 (메인 스레드) ----------
    private Entry newEntry() {
        Entry e = new Entry();
        history.add(e);
        if (history.size() > 300) history.remove(0);
        return e;
    }

    private void inputText(Sess s, String text, String code) {
        long now = System.currentTimeMillis();
        if (cur == null || now - lastIn > 1500) cur = newEntry();
        lastIn = now;
        if (cur.srcFrom == null) cur.srcFrom = s.target;
        if (!cur.srcFrom.equals(s.target)) return;
        cur.src += text;
        String k = L.keyOf(code);
        if (!k.isEmpty()) cur.lang = k;
        changed(cur);
    }

    private Entry outCard(Sess s) {
        long now = System.currentTimeMillis();
        if (s.card == null || now - s.lastOut > 2500) s.card = cur != null ? cur : (cur = newEntry());
        s.lastOut = now;
        return s.card;
    }

    private void outputText(Sess s, String text) {
        Entry e = outCard(s);
        if (e.lang.equals(s.target)) return;
        StringBuilder sb = e.tr.get(s.target);
        if (sb == null) { sb = new StringBuilder(); e.tr.put(s.target, sb); }
        sb.append(text);
        changed(e);
    }

    // ---------- 소리 ----------
    private void play(Sess s, byte[] pcm) {
        if (!autoVoice) return;
        Entry e = outCard(s);
        if (e.lang.equals(s.target)) return;
        boolean toSpeaker;
        if (s.target.equals("ko")) toSpeaker = false;                 // 나에게: 안경
        else if (s.target.equals(partner)) toSpeaker = speakerOut && !glassMic; // 상대에게: 폰 스피커
        else return;                                                   // 그 밖의 언어는 글자만
        Player p;
        synchronized (players) {
            String k = s.target + (toSpeaker ? "@spk" : "");
            p = players.get(k);
            if (p == null) { p = new Player(toSpeaker); players.put(k, p); }
        }
        long dur = pcm.length / 2 * 1000L / 24000;
        long end = p.queue(pcm, dur);
        if (toSpeaker) speakerBusyUntil = Math.max(speakerBusyUntil, end + 400);
    }

    final class Player {
        final AudioTrack track;
        final ExecutorService ex = Executors.newSingleThreadExecutor();
        long endAt;
        Player(boolean toSpeaker) {
            int usage = (glassMic && !toSpeaker) ? AudioAttributes.USAGE_VOICE_COMMUNICATION : AudioAttributes.USAGE_MEDIA;
            int min = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
            track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(usage).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                    .setBufferSizeInBytes(Math.max(min * 4, 48000)).setTransferMode(AudioTrack.MODE_STREAM).build();
            if (toSpeaker) { AudioDeviceInfo spk = Audio.speaker(app); if (spk != null) track.setPreferredDevice(spk); }
            track.play();
        }
        long queue(final byte[] pcm, long durMs) {
            long now = System.currentTimeMillis();
            endAt = Math.max(endAt, now) + durMs;
            ex.execute(() -> { try { track.write(pcm, 0, pcm.length); } catch (Exception ignored) { } });
            return endAt;
        }
        void release() { ex.shutdownNow(); try { track.stop(); track.release(); } catch (Exception ignored) { } }
    }

    // ---------- 마이크 ----------
    private void micLoop() {
        AudioRecord rec = null;
        try {
            int src = glassMic ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : MediaRecorder.AudioSource.VOICE_RECOGNITION;
            int min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            rec = new AudioRecord(src, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 6400) * 2);
            if (glassMic) { AudioDeviceInfo bt = Audio.btInput(app); if (bt != null) rec.setPreferredDevice(bt); }
            rec.startRecording();
            byte[] buf = new byte[3200], zero = new byte[3200];
            while (running) {
                int off = 0;
                while (off < buf.length && running) { int n = rec.read(buf, off, buf.length - off); if (n <= 0) break; off += n; }
                if (!running) break;
                byte[] use = System.currentTimeMillis() < speakerBusyUntil ? zero : buf; // 폰 스피커로 나간 번역을 다시 듣지 않게
                String msg = "{\"realtimeInput\":{\"audio\":{\"data\":\"" + Base64.encodeToString(use, 0, 3200, Base64.NO_WRAP) + "\",\"mimeType\":\"audio/pcm;rate=16000\"}}}";
                synchronized (sess) { for (Sess s : sess) if (s.ready && !s.dead) s.ws.send(msg); }
            }
        } catch (SecurityException e) {
            state("마이크 권한이 필요해요");
            Ui.MAIN.post(this::stop);
        } catch (Exception e) {
            state("마이크 오류: " + e.getMessage());
            Ui.MAIN.post(this::stop);
        } finally {
            if (rec != null) { try { rec.stop(); } catch (Exception ignored) { } rec.release(); }
        }
    }

    /** 문장 하나를 용어 사전으로 다시 번역 (✨ 사전 적용). */
    public void refine(final Entry e, final Runnable done) {
        if (e.src.isEmpty() || e.lang.isEmpty()) return;
        new Thread(() -> {
            List<String> targets = new ArrayList<>();
            for (String t : Prefs.langs(app)) if (!t.equals(e.lang)) targets.add(t);
            String fixed = Gemini.fix(app, e.src, e.lang);
            Map<String, String> r = Gemini.translate(app, fixed, e.lang, targets);
            Ui.MAIN.post(() -> {
                e.src = fixed; e.aiFixed = true;
                for (Map.Entry<String, String> x : r.entrySet()) e.tr.put(x.getKey(), new StringBuilder(x.getValue()));
                changed(e);
                if (done != null) done.run();
            });
        }).start();
    }
}
