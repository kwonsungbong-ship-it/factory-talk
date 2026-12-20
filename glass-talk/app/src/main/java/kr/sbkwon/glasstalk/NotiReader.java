package kr.sbkwon.glasstalk;

import android.app.Notification;
import android.os.Bundle;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

import java.util.LinkedHashMap;
import java.util.Map;

/** 메신저 알림을 안경으로 읽어주기 (외국어는 한국어로 번역해서). */
public class NotiReader extends NotificationListenerService {
    public static final Map<String, String> APPS = new LinkedHashMap<>();
    static {
        APPS.put("com.kakao.talk", "카카오톡");
        APPS.put("jp.naver.line.android", "LINE");
        APPS.put("com.zing.zalo", "Zalo");
        APPS.put("com.tencent.mm", "WeChat");
        APPS.put("com.facebook.orca", "Messenger");
        APPS.put("com.whatsapp", "WhatsApp");
        APPS.put("org.telegram.messenger", "Telegram");
        APPS.put("com.google.android.apps.messaging", "문자(Google 메시지)");
        APPS.put("com.samsung.android.messaging", "문자(삼성)");
        APPS.put("com.microsoft.teams", "Teams");
        APPS.put("com.microsoft.office.outlook", "Outlook");
        APPS.put("com.google.android.gm", "Gmail");
    }
    private String lastKey = "";
    private long lastAt;

    public static boolean appOn(android.content.Context c, String pkg) {
        return Prefs.b(c, "noti_app_" + pkg, !pkg.contains("outlook") && !pkg.contains("gm"));
    }

    @Override public void onListenerConnected() { Speaker.init(this); }

    @Override public void onNotificationPosted(StatusBarNotification sbn) {
        if (!Prefs.b(this, "noti_on", false)) return;
        String pkg = sbn.getPackageName();
        boolean known = APPS.containsKey(pkg);
        if (known ? !appOn(this, pkg) : !Prefs.b(this, "noti_all", false)) return;
        Notification n = sbn.getNotification();
        if ((n.flags & Notification.FLAG_GROUP_SUMMARY) != 0 || (n.flags & Notification.FLAG_ONGOING_EVENT) != 0) return;
        if (Prefs.b(this, "noti_glasses_only", true) && Audio.glassesName(this) == null) return;
        Bundle x = n.extras;
        CharSequence title = x.getCharSequence(Notification.EXTRA_TITLE);
        CharSequence text = x.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence[] lines = x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES);
        if (lines != null && lines.length > 0) text = lines[lines.length - 1];
        if (text == null || text.length() == 0) return;
        final String who = title == null ? "" : title.toString();
        final String body = text.toString();
        String key = pkg + who + body;
        long now = System.currentTimeMillis();
        if (key.equals(lastKey) && now - lastAt < 60000) return;
        lastKey = key; lastAt = now;
        final String app = known ? APPS.get(pkg) : "";
        new Thread(() -> {
            String say = body.length() > 300 ? body.substring(0, 300) : body;
            if (Prefs.b(this, "noti_translate", true) && !hasHangul(say)) {
                try { say = Gemini.gt(say, "auto", "ko"); } catch (Exception ignored) { }
            }
            final String line = (app.isEmpty() ? "" : app + ", ") + (who.isEmpty() ? "" : who + ": ") + say;
            Ui.MAIN.post(() -> Speaker.speak(this, line, L.of("ko").tts, false));
        }).start();
    }

    static boolean hasHangul(String s) {
        int h = 0, letters = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isLetter(c)) { letters++; if (c >= 0xAC00 && c <= 0xD7A3) h++; }
        }
        return letters == 0 || h * 2 >= letters;
    }
}
