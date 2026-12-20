package kr.sbkwon.livesub;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

/** 설정 + 시작/정지 화면. */
public class MainActivity extends Activity {
    static final int REQ_PERM = 1, REQ_PROJ = 2;
    static final int[] COLORS = {0xFFFFFFFF, 0xFFFFE14D, 0xFF7CFC9A, 0xFF66D9FF, 0xFFFF9EC7, 0xFFFFA94D, 0xFF000000, 0xFF333333, 0xFF1E3A8A, 0xFF14532D};
    static final int BG = 0xFF14181F, CARD = 0xFF1E2430, ACCENT = 0xFF4F8EF7;

    private LinearLayout root;
    private Button startBtn;
    private TextView statusTv;
    private TextView updateBar;

    private int dp(float v) { return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()); }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(20), dp(16), dp(40));
        sv.addView(root);
        setContentView(sv);
        build();
        showLastCrash();
        // 업데이트 확인은 앱 시작을 절대 막지 않게 통째로 보호
        try {
            Updater.schedule(this);
            boolean fromNotif = getIntent() != null && getIntent().getBooleanExtra("update", false);
            Updater.check(this, fromNotif, this::showUpdate);
        } catch (Throwable e) {
            P.put(this, "update_err", "start: " + e);
        }
    }

    /** 지난번에 앱이 죽었으면 오류 내용을 보여 주고 지운다(복사해서 보내 주면 원인 찾기 쉬움). */
    private void showLastCrash() {
        final String c = P.s(this, "last_crash", "");
        if (c.isEmpty()) return;
        P.p(this).edit().remove("last_crash").apply();
        TextView tv = text(c, 11, 0xFFDDDDDD, false);
        tv.setTextIsSelectable(true);
        int p = dp(16); tv.setPadding(p, p, p, p);
        ScrollView sc = new ScrollView(this); sc.addView(tv);
        new android.app.AlertDialog.Builder(this)
                .setTitle("지난번에 앱이 멈췄어요 — 오류 내용")
                .setView(sc)
                .setPositiveButton("복사", (d, w) -> {
                    android.content.ClipboardManager cm = getSystemService(android.content.ClipboardManager.class);
                    if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", c));
                    Toast.makeText(this, "복사했어요", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("닫기", null)
                .show();
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i != null && i.getBooleanExtra("update", false)) Updater.check(this, true, this::askNow);
    }

    private boolean asked;

    private void askNow(Updater.Rel rel) { asked = true; showUpdate(rel); Updater.ask(this, rel); }

    /** 새 버전: 맨 위 띠를 보이고, 이번 실행에서 처음이면 대화상자도. */
    private void showUpdate(Updater.Rel rel) {
        updateBar.setText("⬆ 새 버전 " + rel.name() + " 이 있어요 — 눌러서 업데이트");
        updateBar.setVisibility(View.VISIBLE);
        updateBar.setOnClickListener(v -> Updater.ask(this, rel));
        if (!asked) { asked = true; Updater.ask(this, rel); }
    }

    @Override protected void onResume() {
        super.onResume();
        SubService.onState = () -> runOnUiThread(this::updateState);
        updateState();
        try { Updater.resume(this); } catch (Throwable ignored) { }
    }

    @Override protected void onPause() { super.onPause(); SubService.onState = null; }

    // ---------- 화면 구성 ----------
    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout card(String title) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable g = new GradientDrawable(); g.setColor(CARD); g.setCornerRadius(dp(12));
        c.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(12);
        c.setLayoutParams(lp);
        if (title != null) { TextView t = text(title, 13, 0xFF9AA4B2, true); t.setPadding(0, 0, 0, dp(6)); c.addView(t); }
        root.addView(c);
        return c;
    }

    private void build() {
        root.addView(text("실시간 자막", 26, Color.WHITE, true));
        root.addView(text("Gemini 4 Live Translate · 한국어 기준 5개 언어", 13, 0xFF9AA4B2, false));

        updateBar = text("", 15, Color.WHITE, true);
        updateBar.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable ug = new GradientDrawable(); ug.setColor(0xFF2E7D32); ug.setCornerRadius(dp(12));
        updateBar.setBackground(ug);
        LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(-1, -2); ul.topMargin = dp(12);
        updateBar.setLayoutParams(ul);
        updateBar.setVisibility(View.GONE);
        root.addView(updateBar);

        LinearLayout c0 = card(null);
        statusTv = text("", 14, 0xFFCFD6E0, false);
        c0.addView(statusTv);
        startBtn = new Button(this);
        startBtn.setTextSize(18);
        startBtn.setAllCaps(false);
        startBtn.setTextColor(Color.WHITE);
        startBtn.setOnClickListener(v -> { if (SubService.running()) SubService.send(this, SubService.A_STOP); else tryStart(); });
        LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(-1, dp(56)); bl.topMargin = dp(8);
        c0.addView(startBtn, bl);

        // 번역 방향
        LinearLayout c1 = card("번역");
        c1.addView(text("베트남어·영어·일본어·중국어 → 한국어 자막 (항상 켜짐)", 14, Color.WHITE, false));
        TextView t = text("한국어로 말하면 →", 14, Color.WHITE, false); t.setPadding(0, dp(10), 0, 0);
        c1.addView(t);
        RadioGroup rg = new RadioGroup(this); rg.setOrientation(RadioGroup.HORIZONTAL);
        String cur = P.s(this, P.KO_TO, "vi");
        for (String[] l : P.LANGS) {
            RadioButton r = radio(l[1]);
            rg.addView(r);
            if (l[0].equals(cur)) r.setChecked(true);
            r.setOnCheckedChangeListener((bt, on) -> { if (on) { P.put(this, P.KO_TO, l[0]); restartIfRunning(); } });
        }
        c1.addView(rg);

        // 소리 입력
        LinearLayout c2 = card("소리 입력");
        RadioGroup sg = new RadioGroup(this);
        String src = P.s(this, P.SOURCE, "mic");
        String[][] srcs = {{"mic", "마이크 (앞사람 말)"}, {"system", "폰 소리 (유튜브·영상)"}, {"both", "마이크 + 폰 소리"}};
        for (String[] s : srcs) {
            RadioButton r = radio(s[1]);
            sg.addView(r);
            if (s[0].equals(src)) r.setChecked(true);
            r.setOnCheckedChangeListener((bt, on) -> { if (on) { P.put(this, P.SOURCE, s[0]); restartIfRunning(); } });
        }
        c2.addView(sg);
        c2.addView(text("폰 소리는 안드로이드 10 이상, 시작할 때 '화면 녹화/전송' 허용이 필요해요. 통화·회의 앱 소리는 안드로이드가 막아서 마이크로 들어야 해요.", 12, 0xFF9AA4B2, false));

        // 모양
        LinearLayout c3 = card("자막 모양");
        palette(c3, "글자 색", P.TEXT_COLOR, P.DEF_TEXT);
        palette(c3, "배경 음영 색", P.BG_COLOR, P.DEF_BG);
        slider(c3, "배경 진하기", P.BG_ALPHA, 45, 0, 100, "%", "0% = 글자만 보임");
        slider(c3, "글자 크기", P.FONT_SP, 22, 12, 48, "", null);
        slider(c3, "자막 창 너비", P.WIDTH_PCT, 94, 40, 100, "%", null);
        slider(c3, "표시할 문장 수", P.LINES, 2, 1, 5, "", null);
        check(c3, "글자 외곽선 (어떤 화면에서도 잘 보이게)", P.OUTLINE, true);
        check(c3, "말한 원문도 번역문 위에 같이 표시", P.ORIGINAL, true);
        check(c3, "위치 고정 (자막을 눌러도 뒤 앱이 눌림)", P.LOCK, false);

        // 키
        LinearLayout c4 = card("Gemini API 키 (선택)");
        EditText key = new EditText(this);
        key.setText(P.s(this, "key", ""));
        key.setHint("비워두면 서버가 토큰을 발급해요 (직접 키를 넣어도 됨)");
        key.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        key.setTextColor(Color.WHITE); key.setHintTextColor(0xFF6B7585);
        key.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { }
            public void afterTextChanged(Editable e) { P.put(MainActivity.this, "key", e.toString().trim()); }
        });
        c4.addView(key);
        c4.addView(text("자막을 끌어서 옮기고, 두 번 탭하면 지워져요. 알림에서 정지·위치 고정·지우기.", 12, 0xFF9AA4B2, false));

        // 버전 · 업데이트 확인
        TextView ver = text("버전 1.0." + Updater.current() + "  ·  업데이트 확인", 13, 0xFF7FA8F8, false);
        ver.setPadding(0, dp(18), 0, dp(4));
        ver.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        ver.setOnClickListener(v -> Updater.check(this, true, this::askNow));
        root.addView(ver);
    }

    private RadioButton radio(String label) {
        RadioButton r = new RadioButton(this);
        r.setText(label); r.setTextColor(Color.WHITE); r.setTextSize(14);
        r.setId(View.generateViewId());
        return r;
    }

    private void palette(LinearLayout parent, String label, final String key, int def) {
        parent.addView(text(label, 14, Color.WHITE, false));
        LinearLayout row = new LinearLayout(this);
        row.setPadding(0, dp(4), 0, dp(10));
        final View[] dots = new View[COLORS.length];
        for (int i = 0; i < COLORS.length; i++) {
            final int col = COLORS[i];
            View d = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(30), 1); lp.setMargins(dp(3), 0, dp(3), 0);
            d.setLayoutParams(lp);
            dots[i] = d;
            d.setOnClickListener(v -> { P.put(this, key, col); paintDots(dots, key, def); applyLive(); });
            row.addView(d);
        }
        paintDots(dots, key, def);
        parent.addView(row);
    }

    private void paintDots(View[] dots, String key, int def) {
        int sel = P.i(this, key, def);
        for (int i = 0; i < dots.length; i++) {
            GradientDrawable g = new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(COLORS[i]);
            g.setStroke(dp(COLORS[i] == sel ? 3 : 1), COLORS[i] == sel ? ACCENT : 0xFF555F6E);
            dots[i].setBackground(g);
        }
    }

    private void slider(LinearLayout parent, final String label, final String key, int def, final int min, int max, final String unit, String note) {
        final TextView t = text("", 14, Color.WHITE, false);
        parent.addView(t);
        SeekBar s = new SeekBar(this);
        s.setMax(max - min);
        s.setProgress(P.i(this, key, def) - min);
        final String n = note;
        t.setText(label + "  " + (s.getProgress() + min) + unit);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int p, boolean user) {
                int v = p + min;
                t.setText(label + "  " + v + unit + (n != null && v == min ? "  (" + n + ")" : ""));
                if (user) { P.put(MainActivity.this, key, v); applyLive(); }
            }
            public void onStartTrackingTouch(SeekBar sb) { }
            public void onStopTrackingTouch(SeekBar sb) { }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(8);
        parent.addView(s, lp);
    }

    private void check(LinearLayout parent, String label, final String key, boolean def) {
        CheckBox c = new CheckBox(this);
        c.setText(label); c.setTextColor(Color.WHITE); c.setTextSize(14);
        c.setChecked(P.b(this, key, def));
        c.setOnCheckedChangeListener((b, on) -> { P.put(this, key, on); applyLive(); });
        parent.addView(c);
    }

    private void applyLive() { if (SubService.I != null) SubService.I.applyPrefs(); }

    /** 백그라운드에서 서비스가 안 죽게 배터리 최적화 예외를 한 번 요청. */
    private void askBattery() {
        if (Build.VERSION.SDK_INT < 23 || P.b(this, "asked_batt", false)) return;
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm == null || pm.isIgnoringBatteryOptimizations(getPackageName())) return;
        P.put(this, "asked_batt", true);
        try {
            startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName())));
        } catch (Exception ignored) { }
    }

    private void restartIfRunning() {
        if (SubService.running()) { SubService.send(this, SubService.A_STOP); startBtn.postDelayed(this::tryStart, 600); }
    }

    private void updateState() {
        boolean on = SubService.running();
        startBtn.setText(on ? "■  자막 정지" : "▶  자막 시작");
        GradientDrawable g = new GradientDrawable(); g.setColor(on ? 0xFFD9534F : ACCENT); g.setCornerRadius(dp(12));
        startBtn.setBackground(g);
        String st = SubService.I != null ? SubService.I.status() : "";
        statusTv.setText(on ? (st.isEmpty() ? "자막 표시 중 — 다른 앱으로 가도 계속 떠 있어요" : st) : (st.isEmpty() ? "꺼져 있음" : st));
    }

    // ---------- 시작 (권한 → 화면 위 표시 → 폰 소리 허용) ----------
    private void tryStart() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ||
                (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
            String[] perms = Build.VERSION.SDK_INT >= 33
                    ? new String[]{Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS}
                    : new String[]{Manifest.permission.RECORD_AUDIO};
            requestPermissions(perms, REQ_PERM);
            return;
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "'다른 앱 위에 표시'를 허용한 뒤 돌아와서 다시 눌러주세요", Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
            return;
        }
        askBattery();
        String src = P.s(this, P.SOURCE, "mic");
        if (!"mic".equals(src) && Build.VERSION.SDK_INT >= 29) {
            MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
            startActivityForResult(mpm.createScreenCaptureIntent(), REQ_PROJ);
            return;
        }
        SubService.start(this, 0, null);
    }

    @Override public void onRequestPermissionsResult(int req, String[] perms, int[] res) {
        if (req == REQ_PERM) {
            if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) tryStart();
            else Toast.makeText(this, "마이크 권한이 있어야 자막을 만들 수 있어요", Toast.LENGTH_LONG).show();
        }
    }

    @Override protected void onActivityResult(int req, int code, Intent data) {
        super.onActivityResult(req, code, data);
        if (req != REQ_PROJ) return;
        if (code == RESULT_OK && data != null) SubService.start(this, code, data);
        else {
            Toast.makeText(this, "폰 소리 허용을 안 해서 마이크로만 시작해요", Toast.LENGTH_LONG).show();
            SubService.start(this, 0, null);
        }
    }
}
