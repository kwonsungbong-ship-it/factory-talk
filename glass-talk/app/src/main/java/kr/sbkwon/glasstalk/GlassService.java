package kr.sbkwon.glasstalk;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.IBinder;
import android.view.KeyEvent;

/**
 * 화면이 꺼져도 통역·녹음이 계속되도록 하는 포그라운드 서비스.
 * 미디어 세션으로 안경 터치(재생/일시정지)를 받아 실시간 통역을 켜고 끈다.
 */
public class GlassService extends Service {
    public static final String A_START = "start", A_LIVE = "live_toggle", A_LIVE_ON = "live_on", A_LIVE_OFF = "live_off",
            A_REC = "rec_toggle", A_QUIT = "quit";
    static final String CH = "glass";
    public static Runnable tapListener; // 버튼 모드일 때 화면이 받음
    private MediaSession ms;

    public static void send(Context c, String action) {
        Intent i = new Intent(c, GlassService.class).setAction(action);
        if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CH, "안경 비서", NotificationManager.IMPORTANCE_LOW));
        ms = new MediaSession(this, "GlassTalk");
        ms.setCallback(new MediaSession.Callback() {
            @Override public boolean onMediaButtonEvent(Intent i) {
                KeyEvent k = i.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                if (k == null || k.getAction() != KeyEvent.ACTION_DOWN || k.getRepeatCount() > 0) return true;
                switch (k.getKeyCode()) {
                    case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE: case KeyEvent.KEYCODE_MEDIA_PLAY: case KeyEvent.KEYCODE_MEDIA_PAUSE:
                    case KeyEvent.KEYCODE_HEADSETHOOK:
                        onTap(); return true;
                }
                return super.onMediaButtonEvent(i);
            }
            @Override public void onPlay() { onTap(); }
            @Override public void onPause() { onTap(); }
        });
        ms.setActive(true);
        Live.get(this).setListenerService(this::refresh);
    }

    private void onTap() {
        if (!Prefs.b(this, Prefs.TAP, true)) return;
        if (Prefs.b(this, Prefs.LIVE_MODE, true)) Live.get(this).toggle();
        else if (tapListener != null) tapListener.run();
        refresh();
    }

    /** 이 앱의 미디어 세션이 안경 버튼을 받도록 아주 짧은 무음을 재생. */
    private void claimMediaButtons() {
        ms.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)
                .setState(Live.get(this).running() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0, 1).build());
        new Thread(() -> {
            try {
                AudioTrack t = new AudioTrack.Builder()
                        .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(6400).build();
                t.play(); t.write(new byte[6400], 0, 6400); Thread.sleep(250); t.stop(); t.release();
            } catch (Exception ignored) { }
        }).start();
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        String a = i != null && i.getAction() != null ? i.getAction() : A_START;
        goForeground();
        switch (a) {
            case A_LIVE: Live.get(this).toggle(); break;
            case A_LIVE_ON: Live.get(this).start(); break;
            case A_LIVE_OFF: Live.get(this).stop(); break;
            case A_REC:
                if (Rec.on()) Rec.stop(this);
                else { if (Live.get(this).running()) Live.get(this).stop(); new Thread(() -> { Rec.start(this); Ui.MAIN.post(this::refresh); }).start(); }
                break;
            case A_QUIT:
                Live.get(this).stop(); Rec.stop(this);
                stopForeground(true); stopSelf();
                return START_NOT_STICKY;
        }
        claimMediaButtons();
        refresh();
        return START_STICKY;
    }

    private void goForeground() {
        Notification n = build();
        boolean mic = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED;
        if (Build.VERSION.SDK_INT >= 30)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK | (mic ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE : 0));
        else if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else startForeground(1, n);
    }

    void refresh() {
        if (ms != null) ms.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE)
                .setState(Live.get(this).running() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0, 1).build());
        getSystemService(NotificationManager.class).notify(1, build());
    }

    private Notification build() {
        boolean live = Live.get(this).running(), rec = Rec.on();
        String title = rec ? "회의 녹음 중" : live ? "실시간 통역 중" : "안경 비서 대기 중";
        String text = rec ? "알림의 버튼으로 멈출 수 있어요" : live ? Live.get(this).status : "안경을 톡 치면 실시간 통역이 켜져요";
        int fl = PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), fl);
        PendingIntent tog = PendingIntent.getService(this, 1, new Intent(this, GlassService.class).setAction(rec ? A_REC : A_LIVE), fl);
        PendingIntent quit = PendingIntent.getService(this, 2, new Intent(this, GlassService.class).setAction(A_QUIT), fl);
        return new Notification.Builder(this, CH)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(title).setContentText(text).setContentIntent(open).setOngoing(true)
                .addAction(new Notification.Action.Builder(null, rec ? "녹음 멈추기" : live ? "통역 끄기" : "통역 켜기", tog).build())
                .addAction(new Notification.Action.Builder(null, "종료", quit).build())
                .build();
    }

    @Override public void onDestroy() {
        Live.get(this).setListenerService(null);
        if (ms != null) ms.release();
        super.onDestroy();
    }
}
