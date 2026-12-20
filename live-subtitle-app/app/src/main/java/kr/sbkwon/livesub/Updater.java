package kr.sbkwon.livesub;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * 앱 안 업데이트.
 * GitHub Releases 에서 가장 높은 sub-v1.0.N 을 찾아 지금 versionCode(= N)보다 크면 알린다.
 * 누르면 LiveSubtitle.apk 를 받아 PackageInstaller 로 설치 화면을 띄운다(같은 서명이라 덮어 설치).
 */
final class Updater {
    private Updater() { }

    static final String RELEASES = "https://api.github.com/repos/kwonsungbong-ship-it/factory-talk/releases?per_page=50";
    static final String ASSET = "LiveSubtitle.apk";
    static final String CH = "update";
    static final int NOTIF_ID = 7;
    static final int JOB_ID = 7001;
    private static final Pattern TAG = Pattern.compile("^sub-v1\\.0\\.(\\d+)$");
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    static final OkHttpClient HTTP = new OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build();

    /** 찾은 새 버전 (없으면 code = 0). */
    static final class Rel {
        int code; String url = ""; long size;
        String name() { return "1.0." + code; }
    }

    static int current() { return BuildConfig.VERSION_CODE; }

    /** 네트워크 — 메인 스레드에서 부르지 말 것. 실패하면 null. */
    static Rel latest() {
        Request req = new Request.Builder().url(RELEASES)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "LiveSubtitle-app")
                .build();
        try (Response r = HTTP.newCall(req).execute()) {
            if (!r.isSuccessful() || r.body() == null) return null;
            JSONArray arr = new JSONArray(r.body().string());
            Rel best = new Rel();
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.getJSONObject(i);
                if (o.optBoolean("draft") || o.optBoolean("prerelease")) continue;
                Matcher m = TAG.matcher(o.optString("tag_name"));
                if (!m.matches()) continue;
                int n = Integer.parseInt(m.group(1));
                if (n <= best.code) continue;
                JSONArray as = o.optJSONArray("assets");
                if (as == null) continue;
                for (int j = 0; j < as.length(); j++) {
                    JSONObject a = as.getJSONObject(j);
                    if (ASSET.equals(a.optString("name"))) {
                        best.code = n;
                        best.url = a.optString("browser_download_url");
                        best.size = a.optLong("size");
                    }
                }
            }
            return best;
        } catch (Exception e) {
            return null;
        }
    }

    // ---------- 하루 한 번 백그라운드 확인 → 알림 ----------
    /** 실패해도 앱은 계속 — 업데이트 알림만 빠진다. 재부팅 땐 앱을 열 때 다시 등록. */
    static void schedule(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class);
            if (js == null || js.getPendingJob(JOB_ID) != null) return;
            js.schedule(new JobInfo.Builder(JOB_ID, new ComponentName(c, UpdateJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(TimeUnit.HOURS.toMillis(24))
                    .build());
        } catch (Throwable e) {
            P.put(c, "update_err", "schedule: " + e);
        }
    }

    /** 새 버전 알림 (같은 버전은 한 번만). */
    static void notifyNew(Context c, Rel rel) {
        if (P.i(c, "notified_ver", 0) >= rel.code) return;
        NotificationManager nm = c.getSystemService(NotificationManager.class);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel(CH, "업데이트", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(c, MainActivity.class).putExtra("update", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi = PendingIntent.getActivity(c, 7, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        android.app.Notification n = new android.app.Notification.Builder(c, CH)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle("실시간 자막 새 버전 " + rel.name())
                .setContentText("눌러서 업데이트하세요 (지금 " + "1.0." + current() + ")")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        try { nm.notify(NOTIF_ID, n); } catch (SecurityException ignored) { }
        P.put(c, "notified_ver", rel.code);
    }

    // ---------- 화면에서: 확인 → 대화상자 → 받기 → 설치 ----------
    interface Found { void on(Rel rel); }

    /** 확인해서 새 버전이 있으면 found 를 메인 스레드에서 부른다. manual 이면 '최신' / '확인 실패' 도 알려 준다. */
    static void check(Activity a, boolean manual, Found found) {
        new Thread(() -> {
            Rel rel;
            try { rel = latest(); } catch (Throwable e) { rel = null; }
            final Rel fr = rel;
            MAIN.post(() -> {
                Rel rel2 = fr;
                if (a.isFinishing()) return;
                if (rel2 == null) { if (manual) Toast.makeText(a, "업데이트 확인 실패 — 인터넷 확인", Toast.LENGTH_SHORT).show(); return; }
                if (rel2.code > current()) { try { found.on(rel2); } catch (Throwable ignored) { } }
                else if (manual) Toast.makeText(a, "최신 버전이에요 (1.0." + current() + ")", Toast.LENGTH_SHORT).show();
            });
        }, "update-check").start();
    }

    static void ask(Activity a, Rel rel) {
        new AlertDialog.Builder(a)
                .setTitle("새 버전 " + rel.name())
                .setMessage("지금 버전: 1.0." + current() + "\n업데이트할까요? (약 " + Math.max(1, rel.size / 1024 / 1024) + "MB, 설정은 그대로 남아요)")
                .setPositiveButton("업데이트", (d, w) -> start(a, rel))
                .setNegativeButton("나중에", null)
                .show();
    }

    private static Rel pending;

    /** 알 수 없는 앱 설치 허용이 필요하면 설정으로 보내고, 돌아오면 resume() 에서 이어간다. */
    static void start(Activity a, Rel rel) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            pending = rel;
            new AlertDialog.Builder(a)
                    .setTitle("설치 허용 필요")
                    .setMessage("업데이트를 설치하려면 이 앱에 '알 수 없는 앱 설치'를 한 번 허용해 주세요. 허용하고 돌아오면 바로 이어서 받아요.")
                    .setPositiveButton("설정 열기", (d, w) -> a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:" + a.getPackageName()))))
                    .setNegativeButton("취소", (d, w) -> pending = null)
                    .show();
            return;
        }
        download(a, rel);
    }

    /** MainActivity.onResume 에서 부른다. */
    static void resume(Activity a) {
        if (pending == null) return;
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) return;
        Rel rel = pending; pending = null;
        download(a, rel);
    }

    private static void download(Activity a, Rel rel) {
        TextView tv = new TextView(a);
        int p = (int) (20 * a.getResources().getDisplayMetrics().density);
        tv.setPadding(p, p, p, p);
        tv.setTextSize(15);
        tv.setText("받는 중… 0%");
        AlertDialog dlg = new AlertDialog.Builder(a).setTitle("업데이트 " + rel.name()).setView(tv).setCancelable(false).show();
        new Thread(() -> {
            File f = new File(a.getCacheDir(), "update.apk");
            String err = null;
            try {
                Request req = new Request.Builder().url(rel.url).header("User-Agent", "LiveSubtitle-app").build();
                try (Response r = HTTP.newCall(req).execute()) {
                    ResponseBody b = r.body();
                    if (!r.isSuccessful() || b == null) throw new Exception("HTTP " + r.code());
                    long total = b.contentLength() > 0 ? b.contentLength() : rel.size;
                    try (InputStream in = b.byteStream(); OutputStream out = new FileOutputStream(f)) {
                        byte[] buf = new byte[64 * 1024];
                        long done = 0; int last = -1, n;
                        while ((n = in.read(buf)) > 0) {
                            out.write(buf, 0, n);
                            done += n;
                            int pct = total > 0 ? (int) (done * 100 / total) : 0;
                            if (pct != last) { last = pct; final int pp = pct; MAIN.post(() -> tv.setText("받는 중… " + pp + "%")); }
                        }
                    }
                }
                MAIN.post(() -> tv.setText("설치 준비 중…"));
                install(a.getApplicationContext(), f);
            } catch (Exception e) {
                err = e.getMessage();
            }
            final String fe = err;
            MAIN.post(() -> {
                try { dlg.dismiss(); } catch (Exception ignored) { }
                if (fe != null) Toast.makeText(a, "업데이트 받기 실패: " + fe, Toast.LENGTH_LONG).show();
            });
        }, "update-download").start();
    }

    private static void install(Context c, File f) throws Exception {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams sp = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        sp.setAppPackageName(c.getPackageName());
        if (Build.VERSION.SDK_INT >= 31) sp.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = pi.createSession(sp);
        try (PackageInstaller.Session s = pi.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("base.apk", 0, f.length())) {
                byte[] buf = new byte[64 * 1024]; int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent i = new Intent(c, InstallReceiver.class);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            PendingIntent cb = PendingIntent.getBroadcast(c, id, i, flags);
            s.commit(cb.getIntentSender());
        }
    }
}
