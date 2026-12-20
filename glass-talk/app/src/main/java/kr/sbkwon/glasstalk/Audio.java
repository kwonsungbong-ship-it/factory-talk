package kr.sbkwon.glasstalk;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** 블루투스 안경(미지아 오디오 안경 2 등) 연결 확인과 마이크/스피커 경로. */
public final class Audio {
    static final int TYPE_BLE_HEADSET = 26, TYPE_BLE_SPEAKER = 27;

    public static AudioManager am(Context c) { return (AudioManager) c.getSystemService(Context.AUDIO_SERVICE); }

    static boolean isBt(int t) {
        return t == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == TYPE_BLE_HEADSET || t == TYPE_BLE_SPEAKER;
    }

    /** 연결된 블루투스 오디오 기기 이름 (없으면 null). */
    public static String glassesName(Context c) {
        for (AudioDeviceInfo d : am(c).getDevices(AudioManager.GET_DEVICES_OUTPUTS))
            if (isBt(d.getType())) return String.valueOf(d.getProductName());
        return null;
    }

    public static AudioDeviceInfo speaker(Context c) {
        for (AudioDeviceInfo d : am(c).getDevices(AudioManager.GET_DEVICES_OUTPUTS))
            if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return d;
        return null;
    }

    public static AudioDeviceInfo btInput(Context c) {
        for (AudioDeviceInfo d : am(c).getDevices(AudioManager.GET_DEVICES_INPUTS))
            if (d.getType() == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || d.getType() == TYPE_BLE_HEADSET) return d;
        return null;
    }

    /** 안경 마이크 켜기 (통화 경로). 백그라운드 스레드에서 호출 — 최대 4초 대기. */
    @SuppressWarnings("deprecation")
    public static boolean micOn(Context c) {
        AudioManager am = am(c);
        am.setMode(AudioManager.MODE_IN_COMMUNICATION);
        if (Build.VERSION.SDK_INT >= 31) {
            for (AudioDeviceInfo d : am.getAvailableCommunicationDevices()) {
                int t = d.getType();
                if (t == AudioDeviceInfo.TYPE_BLUETOOTH_SCO || t == TYPE_BLE_HEADSET) {
                    boolean ok = am.setCommunicationDevice(d);
                    try { Thread.sleep(700); } catch (InterruptedException ignored) { }
                    return ok;
                }
            }
            return false;
        }
        final CountDownLatch latch = new CountDownLatch(1);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context ctx, Intent i) {
                if (i.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, -1) == AudioManager.SCO_AUDIO_STATE_CONNECTED) latch.countDown();
            }
        };
        c.getApplicationContext().registerReceiver(r, new IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED));
        am.startBluetoothSco();
        am.setBluetoothScoOn(true);
        boolean ok = false;
        try { ok = latch.await(4, TimeUnit.SECONDS); } catch (InterruptedException ignored) { }
        try { c.getApplicationContext().unregisterReceiver(r); } catch (Exception ignored) { }
        return ok;
    }

    @SuppressWarnings("deprecation")
    public static void micOff(Context c) {
        AudioManager am = am(c);
        if (Build.VERSION.SDK_INT >= 31) am.clearCommunicationDevice();
        else { am.setBluetoothScoOn(false); am.stopBluetoothSco(); }
        am.setMode(AudioManager.MODE_NORMAL);
    }
}
