package kr.sbkwon.fieldtalk

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 화면을 꺼도 통역이 계속되도록 하는 포그라운드 서비스. */
class InterpreterService : Service() {
    private val app get() = application as App
    private var wake: PowerManager.WakeLock? = null
    private var watch: Job? = null

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        when (i?.action) {
            MUTE -> { app.interpreter.stopSpeaking(); return START_NOT_STICKY }
            STOP -> { app.interpreter.stop(); if (watch == null) stopSelf(); return START_NOT_STICKY }
        }
        try {
            ServiceCompat.startForeground(
                this, 1, notification(),
                if (android.os.Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0,
            )
        } catch (e: Exception) { // 마이크 권한이 없거나 백그라운드에서 시작한 경우
            stopSelf(); return START_NOT_STICKY
        }
        if (wake == null) wake = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "fieldtalk:live").apply { acquire(6 * 60 * 60 * 1000L) }
        watch?.cancel()
        val job = app.interpreter.start()
        watch = app.scope.launch {
            job.join()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        watch?.cancel()
        app.interpreter.stop()
        wake?.runCatching { if (isHeld) release() }
        wake = null
    }

    private fun action(name: String, code: Int) = PendingIntent.getService(
        this, code, Intent(this, InterpreterService::class.java).setAction(name), PendingIntent.FLAG_IMMUTABLE)

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel("live", "통역 중", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, "live")
            .setSmallIcon(R.drawable.ic_stat).setContentTitle("통역 중").setContentText("마이크를 사용하고 있습니다")
            .setContentIntent(open).setOngoing(true)
            .addAction(0, "음성 중단", action(MUTE, 1)).addAction(0, "종료", action(STOP, 2))
            .build()
    }

    companion object {
        private const val MUTE = "mute"
        private const val STOP = "stop"
        fun start(c: Context) = ContextCompat.startForegroundService(c, Intent(c, InterpreterService::class.java))
    }
}
