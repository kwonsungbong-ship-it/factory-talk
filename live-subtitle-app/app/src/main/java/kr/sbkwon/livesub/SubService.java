package kr.sbkwon.livesub;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.IBinder;
import android.util.DisplayMetrics;
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowManager;

/** 자막 창 + 번역 엔진을 돌리는 포그라운드 서비스. */
public class SubService extends Service implements Engine.Listener {
    public static final String A_START = "start", A_STOP = "stop", A_LOCK = "lock", A_CLEAR = "clear";
    public static final String X_CODE = "code", X_DATA = "data";
    static final String CH = "sub";
    public static SubService I;
    public static Runnable onState; // 앱 화면 갱신용

    private WindowManager wm;
    private WindowManager.LayoutParams lp;
    private SubView view;
    private Engine engine;
    private MediaProjection projection;
    private final Runnable ticker = new Runnable() {
        @Override public void run() { if (engine != null) engine.tick(); Engine.MAIN.postDelayed(this, 500); }
    };

    public static boolean running() { return I != null && I.engine != null && I.engine.running(); }

    public static void start(Context c, int code, Intent data) {
        Intent i = new Intent(c, SubService.class).setAction(A_START);
        if (data != null) i.putExtra(X_CODE, code).putExtra(X_DATA, data);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    public static void send(Context c, String action) {
        if (I == null) return;
        c.startService(new Intent(c, SubService.class).setAction(action));
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        I = this;
        NotificationManager nm = getSystemService(NotificationManager.class);
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(new NotificationChannel(CH, "실시간 자막", NotificationManager.IMPORTANCE_LOW));
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    private PendingIntent pi(String action, int req) {
        return PendingIntent.getService(this, req, new Intent(this, SubService.class).setAction(action),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification notif() {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CH) : new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        boolean lock = P.b(this, P.LOCK, false);
        return b.setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle("실시간 자막 켜짐")
                .setContentText(lock ? "위치 고정됨 (터치가 뒤 앱으로 전달)" : "자막을 끌어서 옮기고, 두 번 탭하면 지워져요")
                .setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, "정지", pi(A_STOP, 1)).build())
                .addAction(new Notification.Action.Builder(null, lock ? "고정 해제" : "위치 고정", pi(A_LOCK, 2)).build())
                .addAction(new Notification.Action.Builder(null, "지우기", pi(A_CLEAR, 3)).build())
                .build();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent != null ? intent.getAction() : null;
        if (a == null) {
            // 시스템이 서비스를 죽였다 되살린 경우(START_STICKY). 화면 투사 토큰은 복구가
            // 안 되니 마이크 모드로 되살린다. (백그라운드 마이크 FGS 가 막히면 조용히 종료.)
            try { begin(new Intent(this, SubService.class).setAction(A_START)); }
            catch (Throwable t) { stopSelf(); }
            return START_STICKY;
        }
        if (A_START.equals(a)) begin(intent);
        else if (A_STOP.equals(a)) { end(); return START_NOT_STICKY; }
        else if (A_LOCK.equals(a)) { P.put(this, P.LOCK, !P.b(this, P.LOCK, false)); applyPrefs(); }
        else if (A_CLEAR.equals(a)) { if (engine != null) engine.clear(); }
        return START_STICKY;   // 죽으면 다시 켜지게
    }

    private void begin(Intent intent) {
        Intent data = intent.getParcelableExtra(X_DATA);
        int code = intent.getIntExtra(X_CODE, 0);
        int type = 0;
        if (Build.VERSION.SDK_INT >= 29) {
            type = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE;
            if (data != null) type |= ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION;
            startForeground(1, notif(), type);
        } else startForeground(1, notif());

        if (data != null && code == Activity.RESULT_OK && Build.VERSION.SDK_INT >= 29) {
            try {
                MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(MEDIA_PROJECTION_SERVICE);
                if (projection != null) projection.stop();
                projection = mpm.getMediaProjection(code, data);
                if (projection != null) projection.registerCallback(new MediaProjection.Callback() {
                    @Override public void onStop() { projection = null; }
                }, Engine.MAIN);
            } catch (Exception e) { projection = null; }
        }

        if (engine != null) engine.stop();
        engine = new Engine(this, this);
        showOverlay();
        engine.start(projection);
        Engine.MAIN.removeCallbacks(ticker);
        Engine.MAIN.post(ticker);
        if (onState != null) onState.run();
    }

    private void end() {
        Engine.MAIN.removeCallbacks(ticker);
        if (engine != null) engine.stop();
        engine = null;
        if (projection != null) { try { projection.stop(); } catch (Exception ignored) { } projection = null; }
        hideOverlay();
        stopForeground(true);
        stopSelf();
        if (onState != null) onState.run();
    }

    @Override public void onDestroy() {
        Engine.MAIN.removeCallbacks(ticker);
        if (engine != null) engine.stop();
        hideOverlay();
        if (projection != null) try { projection.stop(); } catch (Exception ignored) { }
        I = null;
        if (onState != null) onState.run();
        super.onDestroy();
    }

    // ---------- 자막 창 ----------
    private int widthPx() {
        DisplayMetrics dm = getResources().getDisplayMetrics();
        return dm.widthPixels * P.i(this, P.WIDTH_PCT, 94) / 100;
    }

    private void showOverlay() {
        if (view != null) return;
        view = new SubView(this, engine);
        int type = Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE;
        lp = new WindowManager.LayoutParams(widthPx(), WindowManager.LayoutParams.WRAP_CONTENT, type,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        DisplayMetrics dm = getResources().getDisplayMetrics();
        lp.x = P.i(this, P.POS_X, (dm.widthPixels - lp.width) / 2);
        lp.y = P.i(this, P.POS_Y, dm.heightPixels * 2 / 3);
        applyLock();
        final GestureDetector gd = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(MotionEvent e) { if (engine != null) engine.clear(); return true; }
        });
        view.setOnTouchListener(new android.view.View.OnTouchListener() {
            float sx, sy; int ox, oy;
            @Override public boolean onTouch(android.view.View v, MotionEvent e) {
                gd.onTouchEvent(e);
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        sx = e.getRawX(); sy = e.getRawY(); ox = lp.x; oy = lp.y;
                        view.hint = true; view.refresh(); return true;
                    case MotionEvent.ACTION_MOVE:
                        lp.x = ox + (int) (e.getRawX() - sx); lp.y = oy + (int) (e.getRawY() - sy);
                        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
                        return true;
                    case MotionEvent.ACTION_UP:
                    case MotionEvent.ACTION_CANCEL:
                        P.put(SubService.this, P.POS_X, lp.x); P.put(SubService.this, P.POS_Y, lp.y);
                        Engine.MAIN.postDelayed(() -> { if (view != null) { view.hint = false; view.refresh(); } }, 1500);
                        return true;
                }
                return false;
            }
        });
        wm.addView(view, lp);
    }

    private void applyLock() {
        boolean lock = P.b(this, P.LOCK, false);
        if (lock) {
            lp.flags |= WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            // 안드로이드 12+: 터치를 뒤 앱으로 넘기려면 창 투명도가 0.8 이하여야 함
            if (Build.VERSION.SDK_INT >= 31) lp.alpha = 0.8f;
        } else {
            lp.flags &= ~WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE;
            lp.alpha = 1f;
        }
    }

    private void hideOverlay() {
        if (view != null) { try { wm.removeView(view); } catch (Exception ignored) { } view = null; }
    }

    /** 설정이 바뀌면 앱 화면에서 호출. */
    public void applyPrefs() {
        if (view == null) return;
        lp.width = widthPx();
        applyLock();
        view.applyPrefs();
        try { wm.updateViewLayout(view, lp); } catch (Exception ignored) { }
        getSystemService(NotificationManager.class).notify(1, notif());
    }

    @Override public void onCaptions() { if (view != null) view.refresh(); }

    @Override public void onStatus(String s) {
        if (view != null) view.refresh();
        if (onState != null) onState.run();
    }

    public String status() { return engine != null ? engine.status : ""; }
}
