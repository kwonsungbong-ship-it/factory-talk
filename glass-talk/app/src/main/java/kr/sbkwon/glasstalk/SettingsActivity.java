package kr.sbkwon.glasstalk;

import android.app.Activity;
import android.os.Bundle;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

public class SettingsActivity extends Activity {
    private TextView lrn, keyMsg;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Ui.theme(this);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Ui.BG);
        LinearLayout root = Ui.col(this);
        root.setPadding(Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 16), Ui.dp(this, 32));
        root.addView(Ui.text(this, "⚙ 설정", 20, Ui.FG, true));

        h(root, "사용 언어");
        root.addView(Ui.text(this, "켜진 언어끼리 서로 통역해요. 한국어 다음 첫 언어가 '상대방 언어'(폰 스피커로 들려줄 언어)예요.", 13, Ui.MUTED, false));
        final List<String> on = Prefs.langs(this);
        for (final String k : L.ALL.keySet()) {
            CheckBox c = Ui.check(this, L.of(k).name + (k.equals("ko") ? " (고정)" : ""), on.contains(k));
            c.setEnabled(!k.equals("ko"));
            c.setOnCheckedChangeListener((v, checked) -> {
                List<String> cur = Prefs.langs(this);
                if (checked && !cur.contains(k)) cur.add(k);
                if (!checked) cur.remove(k);
                if (cur.size() < 2) { v.setChecked(true); return; }
                Prefs.langs(this, cur);
            });
            root.addView(c);
        }

        h(root, "안경 · 소리");
        root.addView(sw("안경 마이크 사용 (내 목소리 위주) — 끄면 폰 마이크로 상대방 말까지 들어요", Prefs.GLASS_MIC, false));
        root.addView(sw("상대방 언어 번역은 폰 스피커로 들려주기", Prefs.SPEAKER_OUT, true));
        root.addView(sw("번역 음성 자동 재생 (한국어 번역은 안경으로)", Prefs.AUTO_VOICE, true));
        root.addView(sw("안경을 톡 치면 실시간 통역 켜기/끄기", Prefs.TAP, true));
        root.addView(Ui.text(this, "안경 마이크를 켜면 블루투스 통화 경로를 쓰기 때문에 모든 소리가 안경으로 나가요(상대방 번역은 화면 글자로 보여 주세요).", 12, Ui.MUTED, false));

        h(root, "음성인식 AI 교정 · 학습 용어");
        root.addView(sw("버튼 통역에서 인식 결과를 용어 사전으로 교정", Prefs.FIX, true));
        lrn = Ui.text(this, "", 14, Ui.FG, false);
        root.addView(lrn);
        Button up = Ui.button(this, "학습 용어 지금 업데이트", Ui.PANEL, Ui.FG);
        up.setOnClickListener(v -> { lrn.setText("업데이트 중…"); Gloss.updateAsync(this, true, this::showLearned); });
        root.addView(up, Ui.margin(this, Ui.mw(), 0, 6, 0, 0));
        root.addView(Ui.text(this, "Factory Talk와 같은 용어 사전을 써요. 매일 새벽 유튜브 공장 영상에서 새 용어를 학습해 자동으로 늘어나요.", 12, Ui.MUTED, false));

        h(root, "회의 요약 언어");
        RadioGroup rg = new RadioGroup(this);
        String cur = Prefs.s(this, "sum_lang", "ko");
        for (String k : L.ALL.keySet()) {
            RadioButton r = new RadioButton(this);
            r.setText(L.of(k).name); r.setTextColor(Ui.FG); r.setTag(k); r.setId(1000 + new ArrayList<>(L.ALL.keySet()).indexOf(k));
            rg.addView(r);
            if (k.equals(cur)) r.setChecked(true);
        }
        rg.setOnCheckedChangeListener((g, id) -> Prefs.putS(this, "sum_lang", (String) g.findViewById(id).getTag()));
        root.addView(rg);

        h(root, "Gemini API 키");
        root.addView(Ui.text(this, Prefs.builtinKey() ? "앱 내장 키 사용 중. 다른 키를 쓰려면 아래에 입력하세요." : "aistudio.google.com/apikey 에서 무료 키를 발급해 붙여 넣으세요.", 13, Ui.MUTED, false));
        final EditText key = Ui.input(this, "AIza… 또는 AQ.…", true);
        key.setText(Prefs.s(this, "key", ""));
        root.addView(key, Ui.margin(this, Ui.mw(), 0, 6, 0, 0));
        LinearLayout kr = Ui.row(this);
        Button save = Ui.button(this, "저장", Ui.PANEL, Ui.FG), test = Ui.button(this, "연결 테스트", Ui.PANEL, Ui.FG);
        save.setOnClickListener(v -> { Prefs.putS(this, "key", key.getText().toString().trim()); Prefs.p(this).edit().putLong("model_at", 0).apply(); keyMsg.setText("저장됨"); });
        test.setOnClickListener(v -> {
            Prefs.putS(this, "key", key.getText().toString().trim());
            Prefs.p(this).edit().putLong("model_at", 0).apply();
            keyMsg.setText("테스트 중…");
            new Thread(() -> {
                String m;
                try { m = "OK (" + Gemini.model(this, true) + "): " + Gemini.text(this, "Translate to Vietnamese, reply with the translation only: 밑창이 떨어졌어요", true, 20000); }
                catch (Exception e) { m = "실패: " + e.getMessage(); }
                final String fm = m;
                Ui.MAIN.post(() -> keyMsg.setText(fm));
            }).start();
        });
        kr.addView(save); kr.addView(test, Ui.margin(this, Ui.lp(-2, -2, 0), 8, 0, 0, 0));
        root.addView(kr, Ui.margin(this, Ui.mw(), 0, 6, 0, 0));
        keyMsg = Ui.text(this, "", 13, Ui.MUTED, false);
        root.addView(keyMsg);
        root.addView(Ui.text(this, "버전 " + BuildConfig.VERSION_NAME, 12, Ui.MUTED, false), Ui.margin(this, Ui.mw(), 0, 20, 0, 0));
        sv.addView(root);
        setContentView(sv);
        showLearned();
    }

    private void showLearned() {
        long at = Gloss.learnedAt(this);
        lrn.setText("자동 학습 용어: " + Gloss.learnedCount(this) + "개" + (at > 0 ? " (확인 " + new SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(new Date(at)) + ")" : ""));
    }

    private void h(LinearLayout root, String s) { root.addView(Ui.text(this, s, 16, Ui.FG, true), Ui.margin(this, Ui.mw(), 0, 18, 0, 4)); }

    private CheckBox sw(String label, final String key, boolean def) {
        CheckBox c = Ui.check(this, label, Prefs.b(this, key, def));
        c.setOnCheckedChangeListener((v, on) -> Prefs.putB(this, key, on));
        return c;
    }
}
