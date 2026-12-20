package kr.sbkwon.livesub;

import android.net.Uri;

import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Supabase 엣지 함수에서 Gemini Live ephemeral token(짧은 수명·1회용·제약)을 받아온다.
 * 진짜 Gemini 키는 서버(Supabase Vault)에만 있고 APK 에는 들어가지 않는다.
 * 토큰은 목표 언어·모델이 박힌 제약 토큰이라, 요청할 때 그 값을 함께 보낸다.
 */
final class Token {
    private Token() { }

    // WebSocket 클라이언트(readTimeout 0)와 분리 — 함수가 멈춰도 블록되지 않게 타임아웃을 둔다.
    private static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .callTimeout(15, TimeUnit.SECONDS)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build();

    /** 마지막 요청의 HTTP 상태(0 = 연결 실패). 429 = 서버 하루 상한 도달. */
    static volatile int lastCode = 0;

    // 함수 출입 암호(Gemini 키 아님). 그대로 적지 않고 두 배열을 XOR 해서 실행 때만 만든다.
    // 뜯겨도 얻는 건 번역 전용·1회용·2분짜리 토큰뿐이고, 서버에 하루 발급 상한이 있다.
    // 바꿀 땐 Supabase Vault 의 APP_SECRET 과 함께 바꾼다.
    private static final byte[] A = {-3, 101, 123, 81, -46, -117, 97, 96, -88, -41, 50, 15, 19, -105, 99, -88,
            -111, -14, 28, 18, -85, 67, -44, 65, 18, -63, -89, 65, -111, -24, 84, -81};
    private static final byte[] K = {-110, 43, 44, 41, -126, -39, 4, 24, -100, -125, 4, 85, 121, -39, 34, -100,
            -62, -106, 72, 124, -13, 48, -89, 10, 96, -115, -44, 38, -7, -95, 5, -100};

    private static String gate() {
        String b = BuildConfig.APP_SECRET;           // 빌드 때 TOKEN_FN_SECRET 을 주면 그 값이 우선
        if (b != null && !b.isEmpty()) return b;
        byte[] o = new byte[A.length];
        for (int i = 0; i < A.length; i++) o[i] = (byte) (A[i] ^ K[i]);
        return new String(o, java.nio.charset.StandardCharsets.US_ASCII);
    }

    /** 성공하면 "auth_tokens/..." 토큰, 실패하면 빈 문자열. */
    static String fetch(String target, String model) {
        String base = BuildConfig.TOKEN_URL;
        if (base == null || base.isEmpty()) return "";
        try {
            String url = Uri.parse(base).buildUpon()
                    .appendQueryParameter("target", target)
                    .appendQueryParameter("model", model)
                    .build().toString();
            Request req = new Request.Builder()
                    .url(url)
                    .addHeader("x-app-secret", gate())
                    .build();
            lastCode = 0;
            try (Response r = HTTP.newCall(req).execute()) {
                lastCode = r.code();
                if (!r.isSuccessful() || r.body() == null) return "";
                return new JSONObject(r.body().string()).optString("token", "");
            }
        } catch (Exception e) {
            return "";
        }
    }
}
