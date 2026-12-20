package kr.sbkwon.glasstalk;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** 아주 작은 HTTP 도우미 (HttpURLConnection). 메인 스레드에서 부르지 말 것. */
public final class Net {
    public static class Resp {
        public int code; public String body; public Map<String, java.util.List<String>> headers;
        public String header(String k) {
            if (headers == null) return null;
            for (Map.Entry<String, java.util.List<String>> e : headers.entrySet())
                if (e.getKey() != null && e.getKey().equalsIgnoreCase(k) && !e.getValue().isEmpty()) return e.getValue().get(0);
            return null;
        }
    }

    public static Resp req(String method, String url, Map<String, String> hdr, byte[] body, int timeoutMs) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod(method);
        c.setConnectTimeout(Math.min(timeoutMs, 15000));
        c.setReadTimeout(timeoutMs);
        if (hdr != null) for (Map.Entry<String, String> e : hdr.entrySet()) c.setRequestProperty(e.getKey(), e.getValue());
        if (body != null) {
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            try (OutputStream os = c.getOutputStream()) { os.write(body); }
        }
        Resp r = new Resp();
        r.code = c.getResponseCode();
        r.headers = c.getHeaderFields();
        InputStream is = r.code >= 400 ? c.getErrorStream() : c.getInputStream();
        r.body = is == null ? "" : read(is);
        c.disconnect();
        return r;
    }

    public static String read(InputStream is) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[16384]; int n;
        while ((n = is.read(b)) > 0) bo.write(b, 0, n);
        is.close();
        return new String(bo.toByteArray(), StandardCharsets.UTF_8);
    }
}
