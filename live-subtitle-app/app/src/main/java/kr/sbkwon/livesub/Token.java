package kr.sbkwon.livesub;

import android.net.Uri;

import org.json.JSONObject;

import java.util.concurrent.TimeUnit;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Supabase 엣지 함수에서 Gemini Live ephemeral token(짧은 수명·1회용·제약)을 받아온다.
 * 진짜 Gemini 키는 서버(함수 secret)에만 있고 APK 에는 들어가지 않는다.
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
                    .addHeader("x-app-secret", BuildConfig.APP_SECRET)
                    .build();
            try (Response r = HTTP.newCall(req).execute()) {
                if (!r.isSuccessful() || r.body() == null) return "";
                return new JSONObject(r.body().string()).optString("token", "");
            }
        } catch (Exception e) {
            return "";
        }
    }
}
