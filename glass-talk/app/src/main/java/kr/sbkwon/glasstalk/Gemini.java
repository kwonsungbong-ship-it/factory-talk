package kr.sbkwon.glasstalk;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Gemini REST (교정·번역·회의 전사) + Google 무료 번역 대체. 모두 백그라운드 스레드에서 호출. */
public final class Gemini {
    static final String API = "https://generativelanguage.googleapis.com/v1beta/";

    private static Map<String, String> hdr(Context c) {
        Map<String, String> h = new HashMap<>();
        h.put("Content-Type", "application/json");
        h.put("x-goog-api-key", Prefs.key(c));
        return h;
    }

    public static boolean hasKey(Context c) { String k = Prefs.key(c); return k.startsWith("AIza") || k.startsWith("AQ."); }

    /** 사용 가능한 flash 모델 중 가장 최신. lite=true면 -lite 우선(빠름). 하루 캐시. */
    public static synchronized String model(Context c, boolean lite) throws IOException {
        String ck = lite ? "model_lite" : "model_full";
        long at = Prefs.p(c).getLong("model_at", 0);
        String cached = Prefs.s(c, ck, "");
        if (!cached.isEmpty() && System.currentTimeMillis() - at < 86400_000L) return cached;
        Net.Resp r = Net.req("GET", API + "models?pageSize=200", hdr(c), null, 15000);
        if (r.code == 401 || r.code == 403) throw new IOException("API 키 거부 (HTTP " + r.code + ")");
        String bestLite = "", bestFull = ""; double vl = -1, vf = -1;
        if (r.code == 200) {
            try {
                JSONArray ms = new JSONObject(r.body).optJSONArray("models");
                Pattern pat = Pattern.compile("^gemini-(\\d+(?:\\.\\d+)?)-flash(-lite)?$");
                for (int i = 0; ms != null && i < ms.length(); i++) {
                    JSONObject m = ms.getJSONObject(i);
                    JSONArray gm = m.optJSONArray("supportedGenerationMethods"); if (gm == null || !gm.toString().contains("generateContent")) continue;
                    String n = m.getString("name").replace("models/", "");
                    Matcher mt = pat.matcher(n);
                    if (!mt.find()) continue;
                    double v = Double.parseDouble(mt.group(1));
                    if (mt.group(2) != null) { if (v > vl) { vl = v; bestLite = n; } }
                    else if (v > vf) { vf = v; bestFull = n; }
                }
            } catch (Exception ignored) { }
        }
        if (bestFull.isEmpty()) bestFull = "gemini-flash-latest";
        if (bestLite.isEmpty()) bestLite = bestFull;
        Prefs.p(c).edit().putString("model_lite", bestLite).putString("model_full", bestFull).putLong("model_at", System.currentTimeMillis()).apply();
        return lite ? bestLite : bestFull;
    }

    static void forgetModel(Context c) { Prefs.p(c).edit().putLong("model_at", 0).apply(); }

    /** 텍스트 생성 (파일 첨부 가능). */
    public static String generate(Context c, boolean lite, JSONArray parts, JSONObject genCfg, int timeoutMs) throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            String model = model(c, lite);
            JSONObject body = new JSONObject();
            body.put("contents", new JSONArray().put(new JSONObject().put("parts", parts)));
            if (genCfg != null) body.put("generationConfig", genCfg);
            Net.Resp r = Net.req("POST", API + "models/" + model + ":generateContent", hdr(c), body.toString().getBytes(StandardCharsets.UTF_8), timeoutMs);
            if (r.code == 404 && attempt == 0) { forgetModel(c); continue; }
            if (r.code != 200) throw new IOException("Gemini HTTP " + r.code + " " + errMsg(r.body));
            JSONObject j = new JSONObject(r.body);
            JSONArray ps = j.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < ps.length(); i++) {
                JSONObject p = ps.getJSONObject(i);
                if (p.optBoolean("thought")) continue;
                sb.append(p.optString("text"));
            }
            return sb.toString().trim();
        }
        throw new IOException("모델 없음");
    }

    static String errMsg(String body) {
        try { return new JSONObject(body).getJSONObject("error").optString("message"); } catch (Exception e) { return body.length() > 200 ? body.substring(0, 200) : body; }
    }

    public static String text(Context c, String prompt, boolean lite, int timeoutMs) throws Exception {
        return generate(c, lite, new JSONArray().put(new JSONObject().put("text", prompt)), new JSONObject().put("temperature", 0.1), timeoutMs);
    }

    /** 음성인식 결과를 용어 사전 기준으로 교정. 실패하면 원문. */
    public static String fix(Context c, String text, String lang) {
        if (!hasKey(c) || text.trim().length() < 2) return text;
        String prompt = "This is raw speech-recognition output in " + L.of(lang).en + " from a footwear (shoe) factory in Vietnam. "
                + "Correct ONLY words that were clearly misrecognized: wrong homophones, wrong Vietnamese tones/diacritics, wrong Chinese characters, garbled factory terms, numbers or model names. "
                + "Use the glossary below (Korean = Vietnamese = Chinese = English = Japanese). Do NOT rephrase, translate, summarize or remove content. If the text already looks right, return it unchanged.\n\nGlossary:\n"
                + Gloss.all(c) + "\n\nText: " + text + "\n\nReturn ONLY the corrected " + L.of(lang).en + " text.";
        try {
            String out = text(c, prompt, true, 10000).replaceAll("^[\"'`“]+|[\"'`”]+$", "").trim();
            if (out.isEmpty() || out.length() > text.length() * 2 + 20) return text;
            return out;
        } catch (Exception e) { return text; }
    }

    /** AI 번역(용어 사전 적용). 실패하면 Google 무료 번역. */
    public static Map<String, String> translate(Context c, String text, String src, List<String> targets) {
        Map<String, String> out = new LinkedHashMap<>();
        if (hasKey(c)) {
            try {
                StringBuilder tl = new StringBuilder(), js = new StringBuilder();
                for (String t : targets) { tl.append(t).append('=').append(L.of(t).en).append(", "); js.append('"').append(t).append("\":\"...\","); }
                String prompt = "You translate spoken sentences in a footwear (shoe) factory in Vietnam between Korean, Vietnamese, Chinese, English and Japanese. "
                        + "Translate naturally as a factory coworker would say it: short, clear, polite workplace tone. Keep numbers, sizes, model names and dates exactly. "
                        + "Use this glossary when relevant (Korean = Vietnamese = Chinese = English = Japanese):\n" + Gloss.all(c)
                        + "\n\nSource language: " + L.of(src).en + "\nSource: " + text + "\n\nTarget languages: " + tl
                        + "\nReturn ONLY JSON: {" + js.substring(0, js.length() - 1) + "}";
                String r = text(c, prompt, true, 20000).replaceAll("^```json\\s*|```$", "").trim();
                int a = r.indexOf('{'), b = r.lastIndexOf('}');
                JSONObject o = new JSONObject(r.substring(a, b + 1));
                for (String t : targets) if (o.optString(t).length() > 0) out.put(t, o.optString(t));
            } catch (Exception ignored) { }
        }
        for (String t : targets) {
            if (out.containsKey(t)) continue;
            try { out.put(t, gt(text, L.of(src).gt, L.of(t).gt)); } catch (Exception e) { out.put(t, "번역 실패: " + e.getMessage()); }
        }
        return out;
    }

    /** Google 무료 번역 (키 불필요). */
    public static String gt(String q, String sl, String tl) throws Exception {
        String u = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=" + sl + "&tl=" + tl + "&dt=t&q=" + URLEncoder.encode(q, "UTF-8");
        Net.Resp r = Net.req("GET", u, null, null, 12000);
        if (r.code != 200) throw new IOException("HTTP " + r.code);
        JSONArray a = new JSONArray(r.body).getJSONArray(0);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < a.length(); i++) sb.append(a.getJSONArray(i).optString(0));
        return sb.toString();
    }

    /** 회의 녹음 전사: Files API 업로드 → 사전 포함 프롬프트로 화자별 대화록 + 한국어 번역 + 요약. */
    public static String transcribe(Context c, File f, String mime, String summaryLang, ProgressCb cb) throws Exception {
        cb.on("업로드 중…");
        Map<String, String> h = hdr(c);
        h.put("X-Goog-Upload-Protocol", "resumable");
        h.put("X-Goog-Upload-Command", "start");
        h.put("X-Goog-Upload-Header-Content-Length", String.valueOf(f.length()));
        h.put("X-Goog-Upload-Header-Content-Type", mime);
        Net.Resp s = Net.req("POST", "https://generativelanguage.googleapis.com/upload/v1beta/files", h,
                new JSONObject().put("file", new JSONObject().put("display_name", f.getName())).toString().getBytes(StandardCharsets.UTF_8), 30000);
        String up = s.header("x-goog-upload-url");
        if (up == null) throw new IOException("업로드 시작 실패 HTTP " + s.code + " " + errMsg(s.body));
        byte[] data = new byte[(int) f.length()];
        try (FileInputStream in = new FileInputStream(f)) { int off = 0, n; while (off < data.length && (n = in.read(data, off, data.length - off)) > 0) off += n; }
        Map<String, String> h2 = new HashMap<>();
        h2.put("X-Goog-Upload-Offset", "0");
        h2.put("X-Goog-Upload-Command", "upload, finalize");
        Net.Resp u = Net.req("POST", up, h2, data, 600000);
        if (u.code != 200) throw new IOException("업로드 실패 HTTP " + u.code + " " + errMsg(u.body));
        JSONObject file = new JSONObject(u.body).getJSONObject("file");
        String name = file.getString("name"), uri = file.getString("uri");
        for (int i = 0; i < 120 && !"ACTIVE".equals(file.optString("state")); i++) {
            cb.on("Gemini가 파일 처리 중…");
            Thread.sleep(3000);
            Net.Resp g = Net.req("GET", API + name, hdr(c), null, 15000);
            if (g.code == 200) file = new JSONObject(g.body);
            if ("FAILED".equals(file.optString("state"))) throw new IOException("파일 처리 실패");
        }
        cb.on("전사·요약 중… (길이에 따라 1~5분)");
        String sl = L.of(summaryLang).en;
        String prompt = "This recording is a meeting or conversation in a footwear (shoe) factory in Vietnam (Korean, Vietnamese, Chinese, English or Japanese may be mixed). "
                + "Use this glossary for factory terms (Korean = Vietnamese = Chinese = English = Japanese):\n" + Gloss.all(c) + "\n\n"
                + "Write in this exact structure, headings in " + sl + ":\n"
                + "## Summary (5-10 bullet lines, in " + sl + ")\n## Decisions (in " + sl + ")\n## Action items (owner, due date if mentioned, in " + sl + ")\n"
                + "## Full transcript\nOne line per utterance: [mm:ss] Speaker N: original words in the spoken language. "
                + "If the utterance is not in " + sl + ", add the next line indented: → " + sl + " translation. "
                + "Separate speakers by voice (Speaker 1, Speaker 2...); use real names if they are mentioned. Do not invent content; mark unclear parts as (불명확).";
        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("file_data", new JSONObject().put("mime_type", mime).put("file_uri", uri)))
                .put(new JSONObject().put("text", prompt));
        String out = generate(c, false, parts, new JSONObject().put("temperature", 0.2), 900000);
        try { Net.req("DELETE", API + name, hdr(c), null, 15000); } catch (Exception ignored) { }
        return out;
    }

    public interface ProgressCb { void on(String msg); }
}
