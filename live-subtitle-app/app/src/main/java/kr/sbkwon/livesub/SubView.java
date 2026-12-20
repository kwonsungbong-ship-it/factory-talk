package kr.sbkwon.livesub;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/** 다른 앱 위에 뜨는 자막 화면. 글자색·배경 음영·외곽선을 직접 그린다. */
public class SubView extends View {
    private final Engine engine;
    private final TextPaint fill = new TextPaint(Paint.ANTI_ALIAS_FLAG), stroke = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint sFill = new TextPaint(Paint.ANTI_ALIAS_FLAG), sStroke = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final List<Object[]> rows = new ArrayList<>(); // {fillLayout, strokeLayout}
    private boolean outline;
    private int pad;
    public boolean hint; // 위치 이동용 테두리 표시

    public SubView(Context c, Engine e) {
        super(c);
        engine = e;
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeJoin(Paint.Join.ROUND);
        sStroke.setStyle(Paint.Style.STROKE);
        sStroke.setStrokeJoin(Paint.Join.ROUND);
        fill.setTypeface(Typeface.DEFAULT_BOLD);
        stroke.setTypeface(Typeface.DEFAULT_BOLD);
        applyPrefs();
    }

    private float sp(float v) { return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics()); }

    public void applyPrefs() {
        Context c = getContext();
        int tc = P.i(c, P.TEXT_COLOR, P.DEF_TEXT);
        float size = sp(P.i(c, P.FONT_SP, 22));
        outline = P.b(c, P.OUTLINE, true);
        fill.setColor(tc); fill.setTextSize(size);
        stroke.setColor(Color.BLACK); stroke.setTextSize(size); stroke.setStrokeWidth(Math.max(3f, size / 7f));
        sFill.setColor((tc & 0x00FFFFFF) | 0xC0000000); sFill.setTextSize(size * 0.6f);
        sStroke.setColor(Color.BLACK); sStroke.setTextSize(size * 0.6f); sStroke.setStrokeWidth(Math.max(2f, size * 0.6f / 7f));
        int a = P.i(c, P.BG_ALPHA, 45);
        bg.setColor((P.i(c, P.BG_COLOR, P.DEF_BG) & 0x00FFFFFF) | ((int) (a * 2.55f) << 24));
        pad = (int) sp(10);
        requestLayout();
        invalidate();
    }

    public void refresh() { requestLayout(); invalidate(); }

    private StaticLayout layout(CharSequence t, TextPaint p, int w) {
        return StaticLayout.Builder.obtain(t, 0, t.length(), p, Math.max(1, w))
                .setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build();
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int inner = w - pad * 2;
        rows.clear();
        boolean orig = P.b(getContext(), P.ORIGINAL, false);
        List<Engine.Line> ls = engine.visibleLines(P.i(getContext(), P.LINES, 2));
        for (Engine.Line l : ls) {
            String src = l.src.toString().trim(), tr = l.tr.toString().trim();
            if (orig && !src.isEmpty()) rows.add(new Object[]{layout(src, sFill, inner), layout(src, sStroke, inner)});
            rows.add(new Object[]{layout(tr, fill, inner), layout(tr, stroke, inner)});
        }
        if (rows.isEmpty()) {
            String s = engine.status.isEmpty() ? (hint ? "자막 대기 중 · 끌어서 이동" : "자막 대기 중…") : engine.status;
            if (!s.isEmpty()) rows.add(new Object[]{layout(s, sFill, inner), layout(s, sStroke, inner)});
        }
        int h = pad * 2;
        for (Object[] r : rows) h += ((StaticLayout) r[0]).getHeight();
        setMeasuredDimension(w, rows.isEmpty() ? (int) sp(28) : h);
    }

    @Override protected void onDraw(Canvas cv) {
        rect.set(0, 0, getWidth(), getHeight());
        float r = sp(10);
        if (Color.alpha(bg.getColor()) > 0) cv.drawRoundRect(rect, r, r, bg);
        else if (hint) {
            Paint d = new Paint(Paint.ANTI_ALIAS_FLAG);
            d.setStyle(Paint.Style.STROKE); d.setStrokeWidth(2); d.setColor(0x66FFFFFF);
            rect.inset(1, 1);
            cv.drawRoundRect(rect, r, r, d);
        }
        float y = pad;
        for (Object[] row : rows) {
            StaticLayout f = (StaticLayout) row[0], s = (StaticLayout) row[1];
            cv.save();
            cv.translate(pad, y);
            if (outline) s.draw(cv);
            f.draw(cv);
            cv.restore();
            y += f.getHeight();
        }
    }
}
