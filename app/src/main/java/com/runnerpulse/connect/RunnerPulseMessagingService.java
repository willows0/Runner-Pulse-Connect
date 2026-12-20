package com.runnerpulse.connect;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.core.app.NotificationCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;

public final class RunnerPulseMessagingService extends FirebaseMessagingService {
    static final String CHANNEL = "runnerpulse_coach";
    static void createChannel(android.content.Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Notifiche Coach", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Resoconti e analisi del Coach Runner Pulse");
            context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
    @Override public void onNewToken(String token) {
        super.onNewToken(token);
        // Never register without authenticated user consent. JS requests token on opt-in.
    }
    @Override public void onMessageReceived(RemoteMessage message) {
        Map<String,String> data = message.getData();
        if (data == null || data.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
        createChannel(this);
        String title = data.getOrDefault("title", "Runner Pulse · Coach AI");
        String body = data.getOrDefault("body", "Hai un nuovo messaggio dal Coach.");
        boolean update = "app_update".equals(data.get("type"));
        boolean testUpdate = "app_update_test".equals(data.get("type"));
        if (BuildConfig.PLAY_DISTRIBUTION && (update || testUpdate)) return;
        // Invitation reminders open the tester opt-in page directly, not the invisible public listing.
        if ("beta_test_link".equals(data.get("type"))) {
            Intent invite = new Intent(Intent.ACTION_VIEW, Uri.parse(PlayTestLinks.INTERNAL));
            PendingIntent open = PendingIntent.getActivity(this, 94711, invite,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            NotificationCompat.Builder notification = new NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(body)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true).setContentIntent(open);
            getSystemService(NotificationManager.class).notify(94711, notification.build());
            return;
        }
        if (update || testUpdate) {
            try {
                long offered = Long.parseLong(data.getOrDefault("versionCode", "0"));
                long installed = getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
                if (offered <= installed || offered > 2100000000L) return;
            } catch (Exception e) { return; }
        }
        String path = data.getOrDefault("url", "/index.html?weeklyCoach=1");
        if (update) path = "/index.html?appUpdate=1";
        if (testUpdate) path = "/index.html?appUpdateTest=1";
        if (!path.startsWith("/") || path.startsWith("//")) path = "/index.html?weeklyCoach=1";
        Intent intent = new Intent(this, WebViewLauncherActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.putExtra("runnerpulse_notification_path", path);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent pending = PendingIntent.getActivity(this, path.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder n = new NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle(title).setContentText(body)
            .setAutoCancel(true).setContentIntent(pending).setPriority(NotificationCompat.PRIORITY_DEFAULT);
        if (update || testUpdate) {
            Intent download = new Intent(intent);
            download.putExtra("runnerpulse_update_download", update);
            PendingIntent action = PendingIntent.getActivity(this, testUpdate ? 84322 : 84321, download, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            n.addAction(android.R.drawable.stat_sys_download, "Aggiorna", action);
            n.setStyle(new NotificationCompat.BigTextStyle().bigText(body));
        }
        getSystemService(NotificationManager.class).notify(data.getOrDefault("tag", "runnerpulse-coach").hashCode(), n.build());
    }
}
