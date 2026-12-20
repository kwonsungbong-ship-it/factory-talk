package kr.sbkwon.livesub;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okio.ByteString;

/**
 * Gemini 4 Live Translate 자막 엔진.
 * 세션 A: 모든 외국어 → 한국어 (한국어 입력엔 침묵)
 * 세션 B: 한국어 → 선택 언어 (입력이 한국어일 때만 화면에 표시)
 * 음성 출력은 받기만 하고 재생하지 않는다 — 자막(텍스트)만 쓴다.
 */
public final class Engine {
    static final String WS = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent?key=";
    static final String[] MODELS = {"gemini-4-live-translate", "gemini-3.5-live-translate-preview"};
    static final int RATE = 16000, CHUNK = 1600; // 100ms

    public interface Listener {
        void onCaptions();
        void onStatus(String s);
    }

    /** 화면에 보이는 문장 하나. */
    public static final class Line {
        public final StringBuilder tr = new StringBuilder(), src = new StringBuilder();
        public boolean koInput;
        public long last = System.currentTimeMillis();
    }

    static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context app;
    private final Listener ui;
    private final OkHttpClient http = new OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).readTimeout(0, TimeUnit.MILLISECONDS).build();
    private final List<Sess> sess = new ArrayList<>();
    public final List<Line> lines = new ArrayList<>();   // 확정된 문장 (메인 스레드)
    private final Line[] partial = new Line[2];          // 0 = A, 1 = B
    private volatile boolean running;
    private Thread audio;
    private MediaProjection projection;
    private String source = "mic";
    public String status = "";

    public Engine(Context c, Listener l) { app = c.getApplicationContext(); ui = l; }

    public boolean running() { return running; }

    private void status(final String s) { MAIN.post(() -> { status = s; ui.onStatus(s); }); }

    final class Sess {
        final int idx; final String target; final int attempt;
        final String model; final boolean nested;
        WebSocket ws; volatile boolean ready, dead;
        Sess(int idx, String target, int attempt) {
            this.idx = idx; this.target = target; this.attempt = attempt;
            int a = attempt % (MODELS.length * 2);
            String saved = P.s(app, "combo", "");
            String[] order = new String[MODELS.length * 2];
            int n = 0;
            if (!saved.isEmpty()) order[n++] = saved;
            for (String m : MODELS) for (String b : new String[]{"true", "false"}) {
                String c = m + "|" + b;
                if (!c.equals(saved) && n < order.length) order[n++] = c;
            }
            String[] pick = order[Math.min(a, n - 1)].split("\\|");
            model = pick[0]; nested = Boolean.parseBoolean(pick[1]);
        }
    }

    public synchronized void start(MediaProjection mp) {
        if (running) return;
        if (P.key(app).isEmpty()) { status("Gemini API 키가 필요해요 (앱 화면에서 입력)"); return; }
        running = true;
        projection = mp;
        source = P.s(app, P.SOURCE, "mic");
        if (projection == null && !"mic".equals(source)) source = "mic";
        status("연결 중…");
        synchronized (sess) {
            sess.add(open(0, "ko", 0));
            String to = P.s(app, P.KO_TO, "vi");
            if (!to.isEmpty()) sess.add(open(1, P.live(to), 0));
        }
        audio = new Thread(this::audioLoop, "sub-audio");
        audio.start();
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
        synchronized (sess) {
            for (Sess s : sess) { s.dead = true; try { s.ws.close(1000, null); } catch (Exception ignored) { } }
            sess.clear();
        }
        try { if (audio != null) audio.join(1500); } catch (InterruptedException ignored) { }
        status("정지됨");
    }

    // ---------- 세션 ----------
    private Sess open(final int idx, final String target, final int attempt) {
        final Sess s = new Sess(idx, target, attempt);
        Request req = new Request.Builder().url(WS + P.key(app)).build();
        s.ws = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket ws, Response r) {
                try {
                    JSONObject tc = new JSONObject().put("targetLanguageCode", target).put("echoTargetLanguage", false);
                    JSONObject gc = new JSONObject().put("responseModalities", new JSONArray().put("AUDIO")).put("translationConfig", tc);
                    JSONObject setup = new JSONObject().put("model", "models/" + s.model);
                    if (s.nested) { gc.put("inputAudioTranscription", new JSONObject()); gc.put("outputAudioTranscription", new JSONObject()); }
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
        int next;
        if (!s.ready) {
            if (reason != null && reason.matches("(?is).*(api key|permission|denied).*")) {
                status("API 키가 거부됐어요: " + reason); MAIN.post(this::stop); return;
            }
            next = s.attempt + 1;
            if (next >= MODELS.length * 2 * 3) { status("연결 실패 (" + code + " " + reason + ")"); MAIN.post(this::stop); return; }
            if (next >= MODELS.length * 2) status("재연결 중… (" + code + ")");
            try { Thread.sleep(next >= MODELS.length * 2 ? 2000 : 200); } catch (InterruptedException ignored) { }
        } else {
            next = 0; // 60분 세션 종료·GoAway·네트워크 끊김 → 바로 다시 연결
            try { Thread.sleep(400); } catch (InterruptedException ignored) { }
        }
        if (!running) return;
        Sess n = open(s.idx, s.target, next);
        synchronized (sess) { int i = sess.indexOf(s); if (i >= 0) sess.set(i, n); else sess.add(n); }
    }

    private void handle(final Sess s, String text) {
        try {
            JSONObject m = new JSONObject(text);
            if (m.has("setupComplete")) {
                s.ready = true;
                P.put(app, "combo", s.model + "|" + s.nested);
                status("");
                return;
            }
            if (m.has("goAway")) { try { s.ws.close(1000, "go_away"); } catch (Exception ignored) { } closed(s, 1000, "go_away"); return; }
            JSONObject sc = m.optJSONObject("serverContent");
            if (sc == null) return;
            JSONObject in = sc.optJSONObject("inputTranscription"), out = sc.optJSONObject("outputTranscription");
            final String inText = in != null ? in.optString("text") : "", inLang = in != null ? in.optString("languageCode") : "";
            final String outText = out != null ? out.optString("text") : "";
            final boolean done = sc.optBoolean("turnComplete") || sc.optBoolean("generationComplete");
            MAIN.post(() -> onText(s.idx, inText, inLang, outText, done));
        } catch (Exception ignored) { }
    }

    // ---------- 자막 정리 (메인 스레드) ----------
    static boolean hangul(CharSequence t) {
        for (int i = 0; i < t.length(); i++) { char c = t.charAt(i); if (c >= 0xAC00 && c <= 0xD7A3) return true; }
        return false;
    }

    private void onText(int idx, String in, String lang, String out, boolean done) {
        Line p = partial[idx];
        if (p == null) p = partial[idx] = new Line();
        if (!in.isEmpty()) {
            if (p.tr.length() == 0 && System.currentTimeMillis() - p.last > 2500) p.src.setLength(0);
            p.src.append(in);
            if (lang.toLowerCase().startsWith("ko") || hangul(in)) p.koInput = true;
            else if (p.tr.length() == 0 && !lang.isEmpty()) p.koInput = false;
            p.last = System.currentTimeMillis();
        }
        if (!out.isEmpty()) { p.tr.append(out); p.last = System.currentTimeMillis(); }
        if (done || (p.tr.length() > 70 && p.tr.toString().trim().matches("(?s).*[.!?。！？]$"))) commit(idx);
        ui.onCaptions();
    }

    /** 2.5초 동안 새 글자가 없으면 문장 확정 (서비스가 주기적으로 호출). */
    public void tick() {
        boolean ch = false;
        for (int i = 0; i < 2; i++) {
            Line p = partial[i];
            if (p != null && p.tr.length() > 0 && System.currentTimeMillis() - p.last > 2500) { commit(i); ch = true; }
        }
        if (ch) ui.onCaptions();
    }

    private boolean visible(int idx, Line p) { return idx == 0 || p.koInput; }

    private void commit(int idx) {
        Line p = partial[idx];
        if (p == null) return;
        if (p.tr.toString().trim().length() > 0 && visible(idx, p)) {
            lines.add(p);
            while (lines.size() > 20) lines.remove(0);
        }
        partial[idx] = null;
    }

    public void clear() { lines.clear(); partial[0] = partial[1] = null; ui.onCaptions(); }

    /** 화면에 그릴 최근 문장들 (확정 + 진행 중). */
    public List<Line> visibleLines(int max) {
        List<Line> l = new ArrayList<>(lines);
        for (int i = 0; i < 2; i++) { Line p = partial[i]; if (p != null && p.tr.length() > 0 && visible(i, p)) l.add(p); }
        return l.size() > max ? l.subList(l.size() - max, l.size()) : l;
    }

    // ---------- 소리 입력 ----------
    private AudioRecord micRec() {
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, Math.max(min, CHUNK * 2) * 4);
    }

    private AudioRecord sysRec() {
        if (Build.VERSION.SDK_INT < 29 || projection == null) return null;
        AudioPlaybackCaptureConfiguration cfg = new AudioPlaybackCaptureConfiguration.Builder(projection)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME)
                .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                .build();
        int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        return new AudioRecord.Builder()
                .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build())
                .setBufferSizeInBytes(Math.max(min, CHUNK * 2) * 4)
                .setAudioPlaybackCaptureConfig(cfg)
                .build();
    }

    private static void readFull(AudioRecord r, short[] buf) {
        int off = 0;
        while (off < buf.length) { int n = r.read(buf, off, buf.length - off); if (n <= 0) break; off += n; }
    }

    private void audioLoop() {
        AudioRecord mic = null, sys = null;
        Thread sysThread = null;
        final ArrayBlockingQueue<short[]> sysQ = new ArrayBlockingQueue<>(50);
        try {
            boolean useMic = !"system".equals(source), useSys = !"mic".equals(source);
            if (useMic) { mic = micRec(); mic.startRecording(); }
            if (useSys) {
                sys = sysRec();
                if (sys == null) { status("폰 소리 듣기는 안드로이드 10 이상에서만 돼요 — 마이크로 계속"); if (mic == null) { mic = micRec(); mic.startRecording(); } }
                else {
                    sys.startRecording();
                    final AudioRecord sr = sys;
                    sysThread = new Thread(() -> {
                        while (running) {
                            short[] b = new short[CHUNK];
                            readFull(sr, b);
                            if (!sysQ.offer(b)) { sysQ.poll(); sysQ.offer(b); }
                        }
                    }, "sub-sys");
                    sysThread.start();
                }
            }
            short[] buf = new short[CHUNK];
            byte[] bytes = new byte[CHUNK * 2];
            while (running) {
                if (mic != null) readFull(mic, buf);
                else {
                    short[] b = sysQ.poll(CHUNK * 1000L / RATE, TimeUnit.MILLISECONDS);
                    if (b == null) java.util.Arrays.fill(buf, (short) 0); else System.arraycopy(b, 0, buf, 0, CHUNK);
                }
                if (mic != null && sys != null) {
                    while (sysQ.size() > 5) sysQ.poll();   // 밀리지 않게
                    short[] b = sysQ.poll();
                    if (b != null) for (int i = 0; i < CHUNK; i++) {
                        int v = buf[i] + b[i];
                        buf[i] = (short) Math.max(-32768, Math.min(32767, v));
                    }
                }
                if (!running) break;
                for (int i = 0; i < CHUNK; i++) { bytes[i * 2] = (byte) buf[i]; bytes[i * 2 + 1] = (byte) (buf[i] >> 8); }
                String msg = "{\"realtimeInput\":{\"audio\":{\"data\":\"" + Base64.encodeToString(bytes, Base64.NO_WRAP) + "\",\"mimeType\":\"audio/pcm;rate=16000\"}}}";
                synchronized (sess) { for (Sess s : sess) if (s.ready && !s.dead) s.ws.send(msg); }
            }
        } catch (SecurityException e) {
            status("마이크 권한이 필요해요");
            MAIN.post(this::stop);
        } catch (Exception e) {
            status("소리 입력 오류: " + e.getMessage());
            MAIN.post(this::stop);
        } finally {
            if (mic != null) { try { mic.stop(); } catch (Exception ignored) { } mic.release(); }
            if (sys != null) { try { sys.stop(); } catch (Exception ignored) { } }
            if (sysThread != null) try { sysThread.join(500); } catch (InterruptedException ignored) { }
            if (sys != null) sys.release();
        }
    }
}
