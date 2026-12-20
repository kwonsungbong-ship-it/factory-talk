package kr.sbkwon.glasstalk;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.MediaPlayer;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.io.File;
import java.util.Locale;

/** 기기 TTS. toSpeaker=true면 파일로 합성해 폰 스피커로 재생(상대방용), 아니면 기본 경로(안경). */
public final class Speaker {
    private static TextToSpeech tts;
    private static boolean ready;
    private static int seq;

    public static synchronized void init(Context c) {
        if (tts != null) return;
        final Context app = c.getApplicationContext();
        tts = new TextToSpeech(app, st -> ready = st == TextToSpeech.SUCCESS);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onError(String id) { }
            @Override public void onDone(String id) {
                if (!id.startsWith("file:")) return;
                final File f = new File(id.substring(5));
                Ui.MAIN.post(() -> playToSpeaker(app, f));
            }
        });
    }

    public static void speak(Context c, String text, Locale loc, boolean toSpeaker) {
        init(c);
        if (!ready || text == null || text.trim().isEmpty()) return;
        tts.setLanguage(loc);
        tts.setSpeechRate(0.95f);
        if (!toSpeaker) {
            tts.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            tts.speak(text, TextToSpeech.QUEUE_ADD, null, "say" + (seq++));
            return;
        }
        File f = new File(c.getCacheDir(), "tts_" + (seq++ % 8) + ".wav");
        tts.synthesizeToFile(text, new Bundle(), f, "file:" + f.getAbsolutePath());
    }

    private static void playToSpeaker(Context c, File f) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(f.getAbsolutePath());
            AudioDeviceInfo spk = Audio.speaker(c);
            if (spk != null && android.os.Build.VERSION.SDK_INT >= 28) mp.setPreferredDevice(spk);
            mp.setOnCompletionListener(MediaPlayer::release);
            mp.prepare();
            mp.start();
        } catch (Exception ignored) { }
    }

    public static void stop() { if (tts != null) tts.stop(); }
}
