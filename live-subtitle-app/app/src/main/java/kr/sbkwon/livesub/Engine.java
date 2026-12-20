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

import java.util.ArrayDeque;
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
 *
 * 연결 인증: 사용자가 키를 직접 넣으면 그 키로(기본 엔드포인트, ?key=),
 * 아니면 Supabase 함수에서 받은 제약(constrained) ephemeral token 으로
 * Constrained 엔드포인트에 붙는다 (APK 에 진짜 키 없음).
 */
public final class Engine {
    // 직접 키용 기본 엔드포인트.
    static final String WS_KEY = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent";
    // 제약 토큰용 엔드포인트.
    static final String WS_TOKEN = "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContentConstrained";
    static final String[] MODELS = {"gemini-4-live-translate", "gemini-3.5-live-translate-preview"};
    static final int RATE = 16000, CHUNK = 1600; // 100ms

    // 말소리 구간만 전송 (조용할 땐 중단해 사용량 절감).
    static final double RMS_ON = 400, RMS_OFF = 250; // 16bit RMS 히스테리시스
    static final int PREROLL = 4;                      // 말 시작 전 400ms 미리 보냄
    static final long HANG_MS = 1000;                  // 말 끝난 뒤 1초 더 보냄(끝맺음 인식용)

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
        final int idx; final String target; final int attempt; final String model;
        WebSocket ws; volatile boolean ready, dead;
        volatile boolean primary;       // make-before-break: 갈아타기용 예비 세션은 false
        volatile boolean superseded;    // goAway 로 교체(새 세션 띄우기)가 시작됨
        Sess(int idx, String target, int attempt) {
            this.idx = idx; this.target = target; this.attempt = attempt;
            model = MODELS[attempt % MODELS.length];   // 4 → 3.5 순서로 번갈아 시도
        }
    }

    public synchronized void start(MediaProjection mp) {
        if (running) return;
        running = true;
        projection = mp;
        source = P.s(app, P.SOURCE, "mic");
        if (projection == null && !"mic".equals(source)) source = "mic";
        status("연결 중…");
        synchronized (sess) {
            sess.add(open(0, "ko", 0, true));
            String to = P.s(app, P.KO_TO, "vi");
            if (!to.isEmpty()) sess.add(open(1, P.live(to), 0, true));
        }
        audio = new Thread(this::audioLoop, "sub-audio");
        audio.start();
    }

    public synchronized void stop() {
        if (!running) return;
        running = false;
        synchronized (sess) {
            for (Sess s : sess) { s.dead = true; try { if (s.ws != null) s.ws.close(1000, null); } catch (Exception ignored) { } }
            sess.clear();
        }
        try { if (audio != null) audio.join(1500); } catch (InterruptedException ignored) { }
        status("정지됨");
    }

    // 세션 setup (제약 토큰의 bidiGenerateContentSetup 과 정확히 같아야 함).
    private JSONObject setupJson(Sess s) throws Exception {
        JSONObject tc = new JSONObject().put("targetLanguageCode", s.target).put("echoTargetLanguage", false);
        JSONObject gc = new JSONObject().put("responseModalities", new JSONArray().put("AUDIO")).put("translationConfig", tc);
        JSONObject setup = new JSONObject().put("model", "models/" + s.model)
                .put("inputAudioTranscription", new JSONObject())
                .put("outputAudioTranscription", new JSONObject())
                .put("generationConfig", gc);
        return new JSONObject().put("setup", setup);
    }

    // ---------- 세션 ----------
    /** 세션 객체를 만들고 토큰 발급 + 연결을 백그라운드에서 진행한다. */
    private Sess open(final int idx, final String target, final int attempt, final boolean primary) {
        final Sess s = new Sess(idx, target, attempt);
        s.primary = primary;
        http.dispatcher().executorService().execute(() -> connect(s));
        return s;
    }

    private void connect(final Sess s) {
        if (s.dead || !running) return;
        String userKey = P.key(app);
        final Request req;
        if (!userKey.isEmpty()) {
            // 사용자가 자기 키를 직접 넣은 경우: 그 키로 기본 엔드포인트에 직접 연결.
            req = new Request.Builder().url(WS_KEY + "?key=" + userKey).build();
        } else {
            // 기본: Supabase 함수에서 제약 토큰을 받아 Constrained 엔드포인트에 헤더로 인증.
            String token = "";
            for (int i = 0; i < 3 && token.isEmpty() && !s.dead && running; i++) {
                token = Token.fetch(s.target, s.model);
                if (token.isEmpty()) { try { Thread.sleep(500); } catch (InterruptedException ignored) { } }
            }
            if (token.isEmpty()) {
                if (s.dead || !running) return;
                int code = Token.lastCode;
                status(code == 429 ? "오늘 사용 한도에 도달했어요 — 내일 다시 쓰거나 설정에서 Gemini 키를 직접 넣어 주세요"
                        : code == 401 ? "토큰 발급 거부(401) — 앱을 최신 버전으로 업데이트해 주세요"
                        : "토큰 발급 실패 — 인터넷/서버 확인 (설정에서 Gemini 키를 직접 넣어도 돼요)");
                MAIN.post(this::stop);
                return;
            }
            req = new Request.Builder().url(WS_TOKEN).addHeader("Authorization", "Token " + token).build();
        }
        if (s.dead || !running) return;
        WebSocket ws = http.newWebSocket(req, new WebSocketListener() {
            @Override public void onOpen(WebSocket w, Response r) {
                try { w.send(setupJson(s).toString()); } catch (Exception ignored) { }
            }
            @Override public void onMessage(WebSocket w, String text) { handle(s, text); }
            @Override public void onMessage(WebSocket w, ByteString bytes) { handle(s, bytes.utf8()); }
            @Override public void onClosing(WebSocket w, int code, String reason) { w.close(1000, null); closed(s, code, reason); }
            @Override public void onFailure(WebSocket w, Throwable t, Response r) { closed(s, r != null ? r.code() : -1, String.valueOf(t.getMessage())); }
        });
        s.ws = ws;
        if (s.dead || !running) { try { ws.close(1000, null); } catch (Exception ignored) { } }
    }

    private void closed(Sess s, int code, String reason) {
        if (s.dead || !running) return;
        s.dead = true;
        if (s.superseded) return;   // 이미 예비 세션이 떠서 갈아타는 중 → 조용히 종료
        int next;
        if (!s.ready) {
            if (reason != null && reason.matches("(?is).*(api key|permission|denied).*")) {
                status("API 키가 거부됐어요: " + reason); MAIN.post(this::stop); return;
            }
            next = s.attempt + 1;
            if (next >= MODELS.length * 3) { status("연결 실패 (" + code + " " + reason + ")"); MAIN.post(this::stop); return; }
            if (next >= MODELS.length) status("재연결 중… (" + code + ")");
            try { Thread.sleep(next >= MODELS.length ? 2000 : 200); } catch (InterruptedException ignored) { }
        } else {
            next = 0; // 갑작스런 끊김(네트워크 등) → 바로 다시 연결
            try { Thread.sleep(400); } catch (InterruptedException ignored) { }
        }
        if (!running) return;
        Sess n = open(s.idx, s.target, next, s.primary);
        synchronized (sess) { int i = sess.indexOf(s); if (i >= 0) sess.set(i, n); else sess.add(n); }
    }

    /** goAway 수신 → 새 세션을 먼저 열어 둔다. 준비되면(promote) 갈아타며 옛 세션을 닫는다. */
    private void beginSwap(Sess o) {
        if (o.superseded || o.dead || !running || !o.primary) return;
        o.superseded = true;
        Sess n = open(o.idx, o.target, 0, false);
        synchronized (sess) { if (!sess.contains(n)) sess.add(n); }
    }

    /** 예비 세션 n 이 준비되면 같은 idx 의 옛 세션을 닫고 n 을 주 세션으로 승격. */
    private void promote(Sess n) {
        synchronized (sess) {
            for (Sess o : sess) {
                if (o != n && o.idx == n.idx) {
                    o.dead = true;
                    try { if (o.ws != null) o.ws.close(1000, "swap"); } catch (Exception ignored) { }
                }
            }
            // 같은 idx 는 n 하나만 남긴다(중복 전송 방지).
            for (int i = sess.size() - 1; i >= 0; i--) {
                Sess x = sess.get(i);
                if (x.idx == n.idx && x != n) sess.remove(i);
            }
            if (!sess.contains(n)) sess.add(n);
        }
        n.primary = true;
    }

    private void handle(final Sess s, String text) {
        try {
            JSONObject m = new JSONObject(text);
            if (m.has("setupComplete")) {
                s.ready = true;
                if (!s.primary) promote(s);   // 예비 세션 준비 완료 → 갈아타기
                status("");
                return;
            }
            if (m.has("goAway")) { beginSwap(s); return; }
            if (!s.primary) return;           // 갈아타는 중인 예비 세션의 자막은 억제(음성만 받아 준비)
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

    private static double rms(short[] b) {
        long sum = 0;
        for (short v : b) sum += (long) v * v;
        return Math.sqrt((double) sum / b.length);
    }

    private void sendAll(byte[] pcm) {
        String msg = "{\"realtimeInput\":{\"audio\":{\"data\":\"" + Base64.encodeToString(pcm, Base64.NO_WRAP) + "\",\"mimeType\":\"audio/pcm;rate=16000\"}}}";
        synchronized (sess) { for (Sess s : sess) if (s.ready && !s.dead) s.ws.send(msg); }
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
            final ArrayDeque<byte[]> preroll = new ArrayDeque<>();   // 말 시작 직전 조각(미리담기)
            boolean speaking = false;
            long voiceUntil = 0;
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

                // 말소리 구간만 전송: RMS 로 켜고(히스테리시스), 끝난 뒤 HANG_MS 동안 더 보냄.
                double level = rms(buf);
                long now = System.currentTimeMillis();
                if (level >= RMS_ON) voiceUntil = now + HANG_MS;
                else if (level >= RMS_OFF && now < voiceUntil) voiceUntil = now + HANG_MS;
                boolean active = now < voiceUntil;
                if (active) {
                    if (!speaking) {                       // 말 시작 → 미리담은 앞부분부터 보냄
                        speaking = true;
                        for (byte[] pb : preroll) sendAll(pb);
                    }
                    sendAll(bytes);
                } else {
                    speaking = false;
                }
                preroll.addLast(bytes.clone());
                while (preroll.size() > PREROLL) preroll.removeFirst();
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
