package kr.sbkwon.glasstalk;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Bundle;
import android.provider.Settings;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Map;

public class NotiActivity extends Activity {
    private TextView perm;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.theme(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.col(this);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 24));
        root.addView(Ui.text(this, "🔔 알림 읽어주기", 20, Ui.FG, true));
        root.addView(Ui.text(this, "메신저 알림을 안경으로 읽어줘요. 외국어 메시지는 한국어로 번역해서 읽어요.", 13, Ui.MUTED, false));
        perm = Ui.text(this, "", 14, Ui.FG, false);
        root.addView(perm, Ui.margin(this, Ui.mw(), 0, 12, 0, 4));
        Button open = Ui.button(this, "알림 접근 권한 설정 열기", Ui.PANEL, Ui.FG);
        open.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        root.addView(open, Ui.mw());
        root.addView(Ui.gap(this, 10));
        root.addView(sw("알림 읽어주기 켜기", "noti_on", false));
        root.addView(sw("안경이 연결됐을 때만 읽기", "noti_glasses_only", true));
        root.addView(sw("외국어 메시지는 한국어로 번역해서 읽기", "noti_translate", true));
        root.addView(Ui.text(this, "읽어줄 앱", 16, Ui.FG, true), Ui.margin(this, Ui.mw(), 0, 14, 0, 4));
        for (Map.Entry<String, String> e : NotiReader.APPS.entrySet()) {
            final String pkg = e.getKey();
            CheckBox c = Ui.check(this, e.getValue(), NotiReader.appOn(this, pkg));
            c.setOnCheckedChangeListener((v, on) -> Prefs.putB(this, "noti_app_" + pkg, on));
            root.addView(c);
        }
        root.addView(sw("그 밖의 모든 앱도 읽기", "noti_all", false));
        Button test = Ui.button(this, "▶ 읽기 테스트", Ui.PANEL, Ui.FG);
        test.setOnClickListener(v -> Speaker.speak(this, "Zalo, Linh: 내일 오전에 샘플 확인 부탁드립니다.", L.of("ko").tts, false));
        root.addView(test, Ui.margin(this, Ui.mw(), 0, 12, 0, 0));
        sv.addView(root);
        setContentView(sv);
    }

    private CheckBox sw(String label, final String key, boolean def) {
        CheckBox c = Ui.check(this, label, Prefs.b(this, key, def));
        c.setOnCheckedChangeListener((v, on) -> Prefs.putB(this, key, on));
        return c;
    }

    @Override protected void onResume() {
        super.onResume();
        String flat = Settings.Secure.getString(getContentResolver(), "enabled_notification_listeners");
        boolean ok = flat != null && flat.contains(new ComponentName(this, NotiReader.class).flattenToString());
        perm.setText(ok ? "✅ 알림 접근 허용됨" : "⚠ 알림 접근이 꺼져 있어요 — 아래 버튼으로 '안경 비서'를 허용해 주세요");
        perm.setTextColor(ok ? Ui.OK : Ui.BAD);
    }
}
