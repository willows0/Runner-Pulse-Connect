package com.runnerpulse.connect;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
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

/**
 * Google Play track-aware mandatory update gate.
 *
 * The app is blocked only after Play itself confirms that a newer version is
 * available to the signed-in test account. During an initial network outage,
 * an eight-second bounded check fails open instead of stranding testers.
 * The installed build is never compared to an unverified server version.
 */
final class PlayUpdateCheck {
    private static final long CHECK_INTERVAL_MS = 60_000L;
    private static final long INITIAL_CHECK_TIMEOUT_MS = 8_000L;
    private static final int ORANGE = Color.rgb(255, 149, 48);

    private final Activity activity;
    private final AppUpdateManager manager;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable scheduled = this::check;
    private final Runnable timeout = this::initialTimeout;

    private boolean foreground;
    private boolean destroyed;
    private boolean checking;
    private boolean initialResolved;
    private int generation;
    private long checkedAt = -CHECK_INTERVAL_MS;
    private int mandatoryVersion;
    private AlertDialog checkingDialog;
    private AlertDialog requiredDialog;

    PlayUpdateCheck(Activity activity) {
        this.activity = activity;
        this.manager = AppUpdateManagerFactory.create(activity);
    }

    void resume() {
        foreground = true;
        PlayUpdateNotificationJob.schedule(activity);
        if (mandatoryVersion > BuildConfig.VERSION_CODE) {
            showMandatory();
            return;
        }
        if (!initialResolved) showChecking();
        schedule(0);
    }

    void focus() {
        if (mandatoryVersion > BuildConfig.VERSION_CODE) showMandatory();
        else schedule(300);
    }

    void pause() {
        foreground = false;
        handler.removeCallbacks(scheduled);
    }

    void destroy() {
        destroyed = true;
        pause();
        generation++;
        handler.removeCallbacks(timeout);
        dismissChecking();
        if (requiredDialog != null) {
            requiredDialog.dismiss();
            requiredDialog = null;
        }
    }

    private boolean usable() {
        return foreground && !destroyed && !activity.isFinishing() && !activity.isDestroyed();
    }

    private void schedule(long delay) {
        if (!usable()) return;
        handler.removeCallbacks(scheduled);
        handler.postDelayed(scheduled, delay);
    }

    private void showChecking() {
        if (checkingDialog != null || initialResolved || !usable()) return;
        checkingDialog = new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Runner Pulse")
                .setMessage("Verifica della versione su Google Play…")
                .create();
        checkingDialog.setCancelable(false);
        checkingDialog.setCanceledOnTouchOutside(false);
        checkingDialog.show();
        style(checkingDialog);
    }

    private void dismissChecking() {
        if (checkingDialog != null) {
            checkingDialog.dismiss();
            checkingDialog = null;
        }
    }

    private void initialTimeout() {
        if (initialResolved || destroyed) return;
        // A missing Play API response must not make the entire app unusable.
        generation++;
        checking = false;
        initialResolved = true;
        dismissChecking();
        Log.w("RunnerPulseUpdate", "Controllo Play non raggiungibile: accesso consentito, riprova dopo");
    }

    private void check() {
        if (!usable() || checking) return;
        if (mandatoryVersion > BuildConfig.VERSION_CODE) {
            showMandatory();
            return;
        }
        if (SystemClock.elapsedRealtime() - checkedAt < CHECK_INTERVAL_MS) return;
        checkedAt = SystemClock.elapsedRealtime();
        checking = true;
        final int request = ++generation;
        if (!initialResolved) {
            showChecking();
            handler.removeCallbacks(timeout);
            handler.postDelayed(timeout, INITIAL_CHECK_TIMEOUT_MS);
        }
        try {
            manager.getAppUpdateInfo()
                .addOnSuccessListener(info -> {
                    if (destroyed || request != generation) return;
                    checking = false;
                    initialResolved = true;
                    handler.removeCallbacks(timeout);
                    int availability = info.updateAvailability();
                    if ((availability == UpdateAvailability.UPDATE_AVAILABLE
                            || availability == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS)
                            && info.availableVersionCode() > BuildConfig.VERSION_CODE) {
                        mandatoryVersion = info.availableVersionCode();
                        PlayUpdateNotificationJob.notifyAvailable(activity, mandatoryVersion);
                        dismissChecking();
                        showMandatory();
                    } else {
                        dismissChecking();
                    }
                })
                .addOnFailureListener(error -> {
                    if (destroyed || request != generation) return;
                    checking = false;
                    initialResolved = true;
                    handler.removeCallbacks(timeout);
                    dismissChecking();
                    Log.d("RunnerPulseUpdate", "Controllo Google Play non disponibile", error);
                });
        } catch (RuntimeException error) {
            if (request != generation) return;
            checking = false;
            initialResolved = true;
            handler.removeCallbacks(timeout);
            dismissChecking();
            Log.d("RunnerPulseUpdate", "Controllo Google Play non disponibile", error);
        }
    }

    private void showMandatory() {
        if (!usable() || mandatoryVersion <= BuildConfig.VERSION_CODE) return;
        if (requiredDialog != null && requiredDialog.isShowing()) return;
        dismissChecking();

        AlertDialog next = new AlertDialog.Builder(activity, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Aggiornamento obbligatorio")
                .setIcon(activity.getApplicationInfo().icon)
                .setMessage("È disponibile una versione più recente di Runner Pulse per il tuo account tester.\n\n"
                        + "Versione installata: " + BuildConfig.VERSION_NAME
                        + "\nPer continuare devi aggiornare l'app tramite il test interno di Google Play.")
                .setPositiveButton("Aggiorna", null)
                .setNegativeButton("Esci", (dialog, which) -> activity.finish())
                .create();
        next.setCancelable(false);
        next.setCanceledOnTouchOutside(false);
        next.setOnDismissListener(dialog -> {
            if (requiredDialog == next) requiredDialog = null;
            // Do not unlock the running old build. The new APK starts a new process.
            if (usable() && mandatoryVersion > BuildConfig.VERSION_CODE) scheduleMandatoryAgain();
        });
        requiredDialog = next;
        next.show();
        style(next);
        // Override the default positive-button dismissal: opening Play must not
        // reveal an obsolete Runner Pulse build on returning to the app.
        next.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(ORANGE);
        next.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> openStore());
        next.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(Color.rgb(194, 206, 218));
    }

    private void scheduleMandatoryAgain() {
        handler.postDelayed(() -> {
            if (usable() && mandatoryVersion > BuildConfig.VERSION_CODE) showMandatory();
        }, 200);
    }

    private static void style(AlertDialog next) {
        if (next.getWindow() == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Color.rgb(15, 33, 50));
        bg.setCornerRadius(20 * next.getContext().getResources().getDisplayMetrics().density);
        next.getWindow().setBackgroundDrawable(bg);
    }

    private void openStore() {
        // Public listing is intentionally inaccessible before tester opt-in.
        Intent internalTest = new Intent(Intent.ACTION_VIEW, Uri.parse(PlayTestLinks.INTERNAL));
        try {
            activity.startActivity(internalTest);
        } catch (RuntimeException ignored) {
            Toast.makeText(activity,
                    "Apri il link del test interno Runner Pulse con l'account Google abilitato.",
                    Toast.LENGTH_LONG).show();
        }
    }
}
