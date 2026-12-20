package kr.sbkwon.glasstalk;

import android.content.Context;
import android.media.AudioDeviceInfo;
import android.media.MediaRecorder;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** 회의 녹음 (AAC). 안경 마이크 또는 폰 마이크. */
public final class Rec {
    private static MediaRecorder mr;
    private static boolean glass;
    public static File file;
    public static long startedAt;

    public static File dir(Context c) { File d = new File(c.getExternalFilesDir(null), "meetings"); d.mkdirs(); return d; }
    public static boolean on() { return mr != null; }

    /** 백그라운드 스레드에서 호출 (안경 마이크 연결 대기). */
    public static synchronized String start(Context c) {
        if (mr != null) return null;
        glass = Prefs.b(c, Prefs.GLASS_MIC, false) && Audio.glassesName(c) != null;
        if (glass && !Audio.micOn(c)) glass = false;
        try {
            file = new File(dir(c), new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date()) + ".aac");
            MediaRecorder m = new MediaRecorder();
            m.setAudioSource(glass ? MediaRecorder.AudioSource.VOICE_COMMUNICATION : MediaRecorder.AudioSource.MIC);
            m.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS);
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            m.setAudioChannels(1);
            m.setAudioSamplingRate(glass ? 16000 : 32000);
            m.setAudioEncodingBitRate(glass ? 32000 : 48000);
            m.setOutputFile(file.getAbsolutePath());
            if (glass && android.os.Build.VERSION.SDK_INT >= 28) { AudioDeviceInfo bt = Audio.btInput(c); if (bt != null) m.setPreferredDevice(bt); }
            m.prepare();
            m.start();
            mr = m;
            startedAt = System.currentTimeMillis();
            return null;
        } catch (Exception e) {
            if (glass) Audio.micOff(c);
            return "녹음 시작 실패: " + e.getMessage();
        }
    }

    public static synchronized void stop(Context c) {
        if (mr == null) return;
        try { mr.stop(); } catch (Exception ignored) { }
        mr.release();
        mr = null;
        if (glass) Audio.micOff(c);
    }
}
