package com.runnerpulse.connect;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import com.google.android.play.core.appupdate.AppUpdateManager;
import com.google.android.play.core.appupdate.AppUpdateManagerFactory;
import com.google.android.play.core.install.model.UpdateAvailability;

import java.util.function.BooleanSupplier;

/** Play track-aware update detection. Installation is always handled by Google Play. */
final class PlayUpdateCheck {
    private static final long CHECK_INTERVAL_MS = 60_000L;
    private static final long REMIND_AFTER_MS = 24 * 60 * 60 * 1000L;
    private static final int ORANGE = Color.rgb(255, 149, 48);
    private final Activity activity;
    private final BooleanSupplier safeToPrompt;
    private final AppUpdateManager manager;
    private final SharedPreferences preferences;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable scheduled = this::check;
    private boolean foreground, destroyed, checking;
    private long checkedAt = -CHECK_INTERVAL_MS;
    private int pendingVersion;
    private AlertDialog dialog;

    PlayUpdateCheck(Activity activity, BooleanSupplier safeToPrompt) {
        this.activity = activity;
        this.safeToPrompt = safeToPrompt;
        this.manager = AppUpdateManagerFactory.create(activity);
        this.preferences = activity.getSharedPreferences("rp_play_updates", Activity.MODE_PRIVATE);
    }

    void resume() { foreground = true; PlayUpdateNotificationJob.schedule(activity); schedule(1200L); }
    void focus() { schedule(700L); }
    void pause() { foreground = false; handler.removeCallbacks(scheduled); }
    void destroy() {
        destroyed = true;
        pause();
        if (dialog != null) { dialog.dismiss(); dialog = null; }
    }
    private boolean usable() {
        return foreground && !destroyed && !activity.isFinishing() && !activity.isDestroyed();
    }
    private void schedule(long delay) {
        if (!usable()) return;
        handler.removeCallbacks(scheduled);
        handler.postDelayed(scheduled, delay);
    }
    private boolean ready() {
        return usable() && activity.hasWindowFocus() && safeToPrompt.getAsBoolean();
    }
    private void check() {
        if (!usable() || checking || dialog != null) return;
        if (!ready()) return; // resume, focus and splash completion trigger another check
        if (pendingVersion > BuildConfig.VERSION_CODE) {
            int code = pendingVersion;
            pendingVersion = 0;
            prompt(code);
            return;
        }
        if (SystemClock.elapsedRealtime() - checkedAt < CHECK_INTERVAL_MS) return;
        checking = true;
        checkedAt = SystemClock.elapsedRealtime();
        try {
            manager.getAppUpdateInfo().addOnSuccessListener(info -> {
                checking = false;
                if (destroyed) return;
                if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE
                        && info.availableVersionCode() > BuildConfig.VERSION_CODE) {
                    pendingVersion = info.availableVersionCode();
                    PlayUpdateNotificationJob.notifyAvailable(activity, pendingVersion);
                    if (ready()) schedule(0L);
                } else {
                    pendingVersion = 0;
                }
            }).addOnFailureListener(error -> {
                checking = false;
                Log.d("RunnerPulseUpdate", "Controllo Play non disponibile", error);
            });
        } catch (RuntimeException error) {
            checking = false;
            Log.d("RunnerPulseUpdate", "Controllo Play non disponibile", error);
        }
    }
    static boolean shouldPrompt(int installed, int available, int dismissed, long remindAt, long now) {
        return available > installed && (available != dismissed || now >= remindAt);
    }
    private void defer(int code) {
        preferences.edit().putInt("dismissed_version", code)
                .putLong("remind_at", System.currentTimeMillis() + REMIND_AFTER_MS).apply();
    }
    private void prompt(int code) {
        if (!ready() || dialog != null) { pendingVersion = code; return; }
        if (!shouldPrompt(BuildConfig.VERSION_CODE, code,
                preferences.getInt("dismissed_version", 0), preferences.getLong("remind_at", 0),
                System.currentTimeMillis())) return;
        AlertDialog next = new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Aggiornamento disponibile")
                .setIcon(activity.getApplicationInfo().icon)
                .setMessage("È disponibile una nuova versione di Runner Pulse su Google Play.\n\nVersione installata: "
                        + BuildConfig.VERSION_NAME + "\nAggiorna per ricevere le ultime migliorie.")
                .setPositiveButton("Aggiorna su Google Play", (d, w) -> {
                    // Avoid an immediate repeated prompt when coming back from the Store.
                    defer(code);
                    openStore();
                })
                .setNegativeButton("Più tardi", (d, w) -> defer(code))
                .setOnCancelListener(d -> defer(code))
                .create();
        next.setOnDismissListener(d -> { if (dialog == next) dialog = null; });
        dialog = next;
        next.show();
        if (next.getWindow() != null) {
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.rgb(15, 33, 50));
            bg.setCornerRadius(20 * activity.getResources().getDisplayMetrics().density);
            next.getWindow().setBackgroundDrawable(bg);
        }
        next.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ORANGE);
        next.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.rgb(194, 206, 218));
    }
    private void openStore() {
        String id = activity.getPackageName();
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=" + id));
        store.setPackage("com.android.vending");
        try { activity.startActivity(store); return; }
        catch (RuntimeException ignored) { }
        try { activity.startActivity(new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://play.google.com/store/apps/details?id=" + id))); }
        catch (RuntimeException ignored) {
            Toast.makeText(activity, "Apri Google Play per aggiornare Runner Pulse.", Toast.LENGTH_LONG).show();
        }
    }
}
