package kr.sbkwon.glasstalk;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** XML 없이 화면을 만드는 작은 도구 (Factory Talk와 같은 어두운 현장용 테마). */
public final class Ui {
    public static final Handler MAIN = new Handler(Looper.getMainLooper());
    public static final int BG = 0xFF121A24, PANEL = 0xFF1B2633, LINE = 0xFF2C3A4B, FG = 0xFFF2F5F8, MUTED = 0xFF9FB0C2, OK = 0xFF3CCF8A, BAD = 0xFFFF6B6B;

    public static int dp(Context c, float v) { return Math.round(v * c.getResources().getDisplayMetrics().density); }

    public static void theme(Activity a) {
        Window w = a.getWindow();
        w.setStatusBarColor(BG);
        w.setNavigationBarColor(BG);
    }

    public static GradientDrawable round(int color, float r, int stroke) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color); g.setCornerRadius(r);
        if (stroke != 0) g.setStroke(2, stroke);
        return g;
    }

    public static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s); t.setTextSize(sp); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    public static Button button(Context c, String s, int bg, int fg) {
        Button b = new Button(c);
        b.setText(s); b.setAllCaps(false); b.setTextColor(fg); b.setTextSize(15);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(bg, dp(c, 10), LINE), null));
        b.setPadding(dp(c, 12), dp(c, 6), dp(c, 12), dp(c, 6));
        b.setMinHeight(dp(c, 44)); b.setMinimumHeight(dp(c, 44));
        return b;
    }

    public static LinearLayout col(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    public static LinearLayout row(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.HORIZONTAL); l.setGravity(Gravity.CENTER_VERTICAL); return l; }

    public static LinearLayout.LayoutParams lp(int w, int h, float weight) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h, weight); return p; }
    public static LinearLayout.LayoutParams mw() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    public static LinearLayout.LayoutParams margin(Context c, LinearLayout.LayoutParams p, int l, int t, int r, int b) { p.setMargins(dp(c, l), dp(c, t), dp(c, r), dp(c, b)); return p; }

    public static LinearLayout card(Context c) {
        LinearLayout l = col(c);
        l.setBackground(round(PANEL, dp(c, 14), 0));
        l.setPadding(dp(c, 14), dp(c, 12), dp(c, 14), dp(c, 12));
        return l;
    }

    public static CheckBox check(Context c, String s, boolean v) {
        CheckBox b = new CheckBox(c);
        b.setText(s); b.setTextColor(FG); b.setTextSize(15); b.setChecked(v);
        b.setButtonTintList(ColorStateList.valueOf(OK));
        return b;
    }

    public static EditText input(Context c, String hint, boolean password) {
        EditText e = new EditText(c);
        e.setHint(hint); e.setHintTextColor(MUTED); e.setTextColor(FG); e.setTextSize(15);
        e.setBackground(round(BG, dp(c, 8), LINE));
        e.setPadding(dp(c, 10), dp(c, 10), dp(c, 10), dp(c, 10));
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return e;
    }

    public static View gap(Context c, int h) { View v = new View(c); v.setLayoutParams(new LinearLayout.LayoutParams(1, dp(c, h))); return v; }

    public static TextView tag(Context c, String k) {
        L l = L.of(k);
        TextView t = text(c, l.name, 11, 0xFF0A0F16, true);
        t.setBackground(round(l.color, dp(c, 6), 0));
        t.setPadding(dp(c, 7), dp(c, 3), dp(c, 7), dp(c, 3));
        return t;
    }
}
