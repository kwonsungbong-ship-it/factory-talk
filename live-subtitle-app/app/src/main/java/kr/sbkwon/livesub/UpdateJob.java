package kr.sbkwon.livesub;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** 하루 한 번 새 버전 확인 → 있으면 알림. */
public class UpdateJob extends JobService {
    @Override public boolean onStartJob(JobParameters params) {
        new Thread(() -> {
            Updater.Rel rel = Updater.latest();
            if (rel != null && rel.code > Updater.current()) Updater.notifyNew(this, rel);
            jobFinished(params, rel == null);
        }, "update-job").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return true; }
}
