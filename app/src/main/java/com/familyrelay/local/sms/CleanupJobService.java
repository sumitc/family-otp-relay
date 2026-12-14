package com.familyrelay.local.sms;

import android.app.job.JobParameters;
import android.app.job.JobService;

/** Weekly opt-in cleanup. Does nothing unless the user turned it on. */
public final class CleanupJobService extends JobService {
    @Override
    public boolean onStartJob(JobParameters params) {
        if (!Cleanup.enabled(this)) {
            return false;
        }
        new Thread(() -> {
            try {
                Cleanup.delete(this, Cleanup.preview(this));
            } catch (RuntimeException e) {
                Diagnostics.record("cleanup job failed: "
                        + e.getClass().getSimpleName());
            }
            jobFinished(params, false);
        }, "cleanup-job").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters params) {
        return false;
    }
}
