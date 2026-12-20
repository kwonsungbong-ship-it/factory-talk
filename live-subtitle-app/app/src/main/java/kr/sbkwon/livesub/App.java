package kr.sbkwon.livesub;

import android.app.Application;

import java.io.PrintWriter;
import java.io.StringWriter;

/** 앱이 죽으면 오류 내용을 저장해 두었다가 다음에 열 때 보여 준다(원인 찾기용). */
public class App extends Application {
    @Override public void onCreate() {
        super.onCreate();
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                String s = "1.0." + BuildConfig.VERSION_CODE + " / Android " + android.os.Build.VERSION.RELEASE
                        + " / " + android.os.Build.MODEL + " / " + t.getName() + "\n" + sw;
                // commit(): 곧 프로세스가 끝나므로 바로 쓴다
                P.p(this).edit().putString("last_crash", s.length() > 6000 ? s.substring(0, 6000) : s).commit();
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }
}
