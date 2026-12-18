package com.runnerpulse.connect;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.UpdateAvailability;

/** Periodic best-effort Play availability check; no APK downloads or server version guesses. */
public final class PlayUpdateNotificationJob extends JobService {
    private static final int JOB_ID = 51756;
    private static final int NOTICE_ID = 51757;
    private static final String CHANNEL = "runnerpulse_play_updates";
    private static final long INTERVAL = 6L * 60L * 60L * 1000L;
    private JobParameters running;

    static void schedule(Context context) {
        if (!BuildConfig.PLAY_DISTRIBUTION) return;
        try {
            JobScheduler scheduler = context.getSystemService(JobScheduler.class);
            if (scheduler == null || scheduler.getPendingJob(JOB_ID) != null) return;
            scheduler.schedule(new JobInfo.Builder(JOB_ID,
                    new ComponentName(context, PlayUpdateNotificationJob.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(INTERVAL)
                    .setPersisted(true)
                    .build());
        } catch (RuntimeException ignored) { /* Opening the app still checks Play. */ }
    }

    static synchronized void notifyAvailable(Context context, int versionCode) {
        if (!BuildConfig.PLAY_DISTRIBUTION || versionCode <= BuildConfig.VERSION_CODE) return;
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        if (manager == null || !manager.areNotificationsEnabled()) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Aggiornamenti Runner Pulse",
                NotificationManager.IMPORTANCE_DEFAULT);
        channel.setDescription("Nuove versioni disponibili per il tuo account su Google Play");
        manager.createNotificationChannel(channel);
        if (manager.getNotificationChannel(CHANNEL).getImportance() == NotificationManager.IMPORTANCE_NONE) return;
        SharedPreferences prefs = context.getSharedPreferences("rp_play_update_notices", Context.MODE_PRIVATE);
        if (prefs.getInt("notified_version", 0) >= versionCode) return;
        String id = context.getPackageName();
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=" + id));
        store.setPackage("com.android.vending");
        PendingIntent open = PendingIntent.getActivity(context, NOTICE_ID, store,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        String body = "È disponibile una nuova versione di Runner Pulse su Google Play. Tocca per aggiornare.";
        try {
            manager.notify(NOTICE_ID, new NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("Runner Pulse · Aggiornamento")
                    .setContentText(body).setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                    .setContentIntent(open).setAutoCancel(true).setOnlyAlertOnce(true).build());
            prefs.edit().putInt("notified_version", versionCode).apply();
        } catch (RuntimeException ignored) { }
    }

    @Override public boolean onStartJob(JobParameters params) {
        if (!BuildConfig.PLAY_DISTRIBUTION) return false;
        running = params;
        try {
            AppUpdateManagerFactory.create(this).getAppUpdateInfo()
                .addOnSuccessListener(info -> {
                    if (running != params) return;
                    if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE)
                        notifyAvailable(this, info.availableVersionCode());
                    finish(params, false);
                }).addOnFailureListener(error -> finish(params, false));
            return true;
        } catch (RuntimeException e) {
            running = null;
            return false;
        }
    }

    private void finish(JobParameters params, boolean retry) {
        if (running != params) return;
        running = null;
        jobFinished(params, retry);
    }

    @Override public boolean onStopJob(JobParameters params) {
        if (running == params) running = null;
        return false;
    }
}
