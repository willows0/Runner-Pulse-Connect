package com.runnerpulse.connect;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import java.util.ArrayList;
import android.os.Build;
import android.os.PowerManager;
import android.content.pm.PackageManager;
import com.google.firebase.messaging.FirebaseMessaging;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.os.Handler;
import android.os.Looper;
import android.graphics.Typeface;
import android.view.View;
import android.view.MotionEvent;
import android.os.SystemClock;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.PermissionRequest;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import android.webkit.WebSettings;
import android.webkit.WebView;
import org.json.JSONObject;
import android.webkit.WebViewClient;
import android.webkit.ValueCallback;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.browser.customtabs.CustomTabsIntent;

/** Full-screen web shell. Google OAuth cannot be completed inside embedded WebView. */
public final class WebViewLauncherActivity extends Activity {
    // When Runner Pulse is actually visible, open the real incoming call screen
    // directly rather than waiting for Android to promote a heads-up banner.
    private static volatile java.lang.ref.WeakReference<WebViewLauncherActivity> visibleForCalls =
            new java.lang.ref.WeakReference<>(null);
    static boolean showIncomingCallIfForeground(String id, String caller, String kind) {
        WebViewLauncherActivity activity = visibleForCalls.get();
        if (activity == null || !id.matches("[a-f0-9]{64}")) return false;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed() ||
                    visibleForCalls.get() != activity) return;
            Intent screen = new Intent(activity, IncomingCallActivity.class);
            screen.setAction("com.runnerpulse.connect.INCOMING_CALL");
            screen.setData(Uri.parse("runnerpulse://incoming/" + id));
            screen.putExtra("rp_call_id", id);
            screen.putExtra("rp_caller_name", caller);
            screen.putExtra("rp_call_kind", "video".equals(kind)?"video":"audio");
            activity.startActivity(screen);
        });
        return true;
    }
    static boolean showIncomingGroupCallIfForeground(String id, String group, String groupName,
                                                     String caller, String kind, long expiresAt) {
        WebViewLauncherActivity activity = visibleForCalls.get();
        if (activity == null || !id.matches("[a-f0-9]{64}") || !group.matches("[a-f0-9]{64}")) return false;
        activity.runOnUiThread(() -> {
            if (activity.isFinishing() || activity.isDestroyed() ||
                    visibleForCalls.get() != activity) return;
            Intent screen = new Intent(activity, IncomingCallActivity.class);
            screen.setAction("com.runnerpulse.connect.INCOMING_GROUP_CALL");
            screen.setData(Uri.parse("runnerpulse://incoming-group/" + id));
            screen.putExtra("rp_call_id",id);
            screen.putExtra("rp_group_id",group);
            screen.putExtra("rp_group_name",groupName);
            screen.putExtra("rp_caller_name",caller);
            screen.putExtra("rp_call_kind","video".equals(kind)?"video":"audio");
            screen.putExtra("rp_call_expires_at",expiresAt);
            activity.startActivity(screen);
        });
        return true;
    }
    private static final String HOME = "https://runner-pulse-web.onrender.com/";
    private static final String RESERVE = "https://runner-pulse-avvio-production.up.railway.app/";
    private String activeHome = RESERVE;
    private static boolean trustedUrl(String url) {
        if (url == null) return false;
        Uri u = Uri.parse(url);
        return "https".equals(u.getScheme()) && u.getUserInfo()==null &&
            (u.getPort()==-1 || u.getPort()==443) &&
            ("runner-pulse-web.onrender.com".equals(u.getHost()) ||
             "runner-pulse-avvio-production.up.railway.app".equals(u.getHost()));
    }
    private static boolean officialBrowserLink(Uri uri) {
        if (uri == null) return false;
        String link = uri.toString();
        return "https://www.facebook.com/1559477807241698".equals(link)
            || "https://www.instagram.com/runnerpulse0/".equals(link)
            || "https://www.youtube.com/@runnerpulse123".equals(link)
            || (HOME + "scopri").equals(link);
    }
    private void openOfficialBrowserLink(Uri uri) {
        // Prefer a separate Chrome tab, preserving the existing Runner Pulse WebView.
        try {
            Intent chrome = new Intent(Intent.ACTION_VIEW, uri);
            chrome.addCategory(Intent.CATEGORY_BROWSABLE);
            chrome.setPackage("com.android.chrome");
            chrome.putExtra(android.provider.Browser.EXTRA_CREATE_NEW_TAB, true);
            startActivity(chrome);
            return;
        } catch (android.content.ActivityNotFoundException | SecurityException ignored) { }
        // Chrome may not be installed or enabled. Use a browser Custom Tab instead.
        try { new CustomTabsIntent.Builder().build().launchUrl(this, uri); }
        catch (Exception ignored) {
            android.widget.Toast.makeText(this, "Browser non disponibile / Browser unavailable", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private long lastActivityShare = -2000;
    private void shareActivityImage(String encoded) {
        try {
            byte[] png = android.util.Base64.decode(encoded, android.util.Base64.DEFAULT);
            if (png.length < 24 || png.length > 3_750_000 || png[0] != (byte)0x89 || png[1] != 80 || png[2] != 78 || png[3] != 71 || png[4] != 13 || png[5] != 10 || png[6] != 26 || png[7] != 10) throw new IllegalArgumentException("PNG");
            android.graphics.BitmapFactory.Options options = new android.graphics.BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length, options);
            if (options.outWidth != 1080 || options.outHeight != 1350 || !"image/png".equals(options.outMimeType)) throw new IllegalArgumentException("Dimensioni PNG");
            java.io.File folder = new java.io.File(getCacheDir(), "rp_shared_cards");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new java.io.IOException("cache");
            java.io.File[] files = folder.listFiles();
            if (files != null) for (java.io.File old : files) {
                if (old.isFile() && old.getName().startsWith("runner-pulse-") && old.lastModified() < System.currentTimeMillis() - 86400000L) old.delete();
            }
            java.io.File file = java.io.File.createTempFile("runner-pulse-", ".png", folder);
            try (java.io.FileOutputStream out = new java.io.FileOutputStream(file)) { out.write(png); }
            Uri uri = androidx.core.content.FileProvider.getUriForFile(this, getPackageName() + ".activityshare", file);
            Intent send = new Intent(Intent.ACTION_SEND).setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.setClipData(android.content.ClipData.newRawUri("Runner Pulse", uri));
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "Condividi Runner Pulse"));
        } catch (Exception error) {
            android.widget.Toast.makeText(this, "Impossibile condividere l'immagine", android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    // Read aloud with an installed Italian voice only. Never select a network voice.
    private android.speech.tts.TextToSpeech coachTts;
    private boolean coachTtsReady;
    private boolean coachForeground;
    private boolean refreshTtsOnResume;
    private static final int WEATHER_LOCATION_REQUEST=8025;
    private static final int PHONE_GPS_REQUEST=8026;
    private String phoneGpsPermissionId;
    private boolean phoneGpsPermissionReady;
    private boolean phoneGpsActivityAsked;
    private boolean phoneGpsPrecise(){return ContextCompat.checkSelfPermission(this,android.Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED;}
    private void emitPhoneGpsPermission(String id,boolean allowed){
        if(id==null||web==null||web.getUrl()==null||!trustedUrl(web.getUrl())||isFinishing()||isDestroyed())return;
        web.evaluateJavascript("window.dispatchEvent(new CustomEvent('runnerpulse:phone-gps-permission',{detail:{id:"+org.json.JSONObject.quote(id)+",allowed:"+allowed+"}}));",null);
    }
    private boolean phoneGpsActivityGranted(){
        return Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(this,
                android.Manifest.permission.ACTIVITY_RECOGNITION) == PackageManager.PERMISSION_GRANTED;
    }
    // Ask only from the explicit GPS start action; never from weather or app launch.
    private void preparePhoneGps(String id){
        if(!coachOrigin())return;
        if(phoneGpsPermissionId!=null){emitPhoneGpsPermission(id,false);return;}
        ArrayList<String> missing = new ArrayList<>();
        if(!phoneGpsPrecise()){
            // Android 12+: request coarse and fine together for the precision choice.
            missing.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
            missing.add(android.Manifest.permission.ACCESS_COARSE_LOCATION);
        }
        if(!phoneGpsActivityGranted() && !phoneGpsActivityAsked){
            missing.add(android.Manifest.permission.ACTIVITY_RECOGNITION);
            phoneGpsActivityAsked=true;
        }
        if(missing.isEmpty()){emitPhoneGpsPermission(id,phoneGpsPrecise());return;}
        phoneGpsPermissionId=id;
        phoneGpsPermissionReady=false;
        try{ActivityCompat.requestPermissions(this,missing.toArray(new String[0]),PHONE_GPS_REQUEST);}
        catch(Exception e){phoneGpsPermissionReady=true;completePhoneGpsPermission();}
    }
    // The permission result can arrive before onResume. Wait for the foreground
    // WebView before starting the existing GPS foreground service.
    private void completePhoneGpsPermission(){
        if(!phoneGpsPermissionReady||phoneGpsPermissionId==null||!coachOrigin()||!hasWindowFocus())return;
        String id=phoneGpsPermissionId;
        phoneGpsPermissionId=null;
        phoneGpsPermissionReady=false;
        // Activity recognition is optional: refusing it must not block GPS.
        emitPhoneGpsPermission(id,phoneGpsPrecise());
    }
    private void keepGpsScreen(boolean enabled){
        if(enabled&&coachOrigin()&&phoneGpsPrecise())getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    }
    private android.webkit.GeolocationPermissions.Callback weatherLocationCallback;
    private String weatherLocationOrigin;
    private boolean weatherOrigin(String origin) { return trustedUrl(origin); }
    private void finishWeatherLocation(boolean allowed) { if(weatherLocationCallback!=null){weatherLocationCallback.invoke(weatherLocationOrigin,allowed,false);weatherLocationCallback=null;weatherLocationOrigin=null;} }
    private String coachSpeechId;
    private static final String COACH_VOICE_NAME = "it-it-x-itc-local";
    private long lastCoachSpeech = -2000;
    private boolean coachOrigin() { return web != null && web.getUrl() != null && trustedUrl(web.getUrl()) && !isFinishing() && !isDestroyed() && coachForeground; }
    private void stopCoachTts() {
        coachSpeechId = null;
        if (coachTts != null) try { coachTts.stop(); } catch (Exception ignored) { }
    }
    private void coachSpeechResult(String id, boolean error) {
        if (web == null || web.getUrl() == null || !trustedUrl(web.getUrl())) return;
        String detail = "{\"id\":" + org.json.JSONObject.quote(id) + ",\"error\":" + error + "}";
        web.evaluateJavascript("window.dispatchEvent(new CustomEvent('runnerpulse:native-coach-speech',{detail:"+detail+"}));", null);
    }
    private void initCoachTts() {
        coachTts = new android.speech.tts.TextToSpeech(this, status -> handler.post(() -> {
            if (isDestroyed() || coachTts == null) return;
            coachTtsReady = status == android.speech.tts.TextToSpeech.SUCCESS;
            if (!coachTtsReady) return;
            coachTts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) { }
                @Override public void onDone(String utteranceId) { handler.post(() -> { if (coachSpeechId != null && (coachSpeechId+":last").equals(utteranceId)) { String id=coachSpeechId;coachSpeechId=null;coachSpeechResult(id,false); } }); }
                @Override public void onError(String utteranceId) { handler.post(() -> { if (coachSpeechId != null && utteranceId != null && utteranceId.startsWith(coachSpeechId+":")) { String id=coachSpeechId;stopCoachTts();coachSpeechResult(id,true); } }); }
            });
        }));
    }
    private void speakCoachLocal(String text, String id) {
        if (!coachOrigin()) { coachSpeechResult(id,true);return; }
        if (SystemClock.elapsedRealtime()-lastCoachSpeech<300) { coachSpeechResult(id,true);return; }
        lastCoachSpeech=SystemClock.elapsedRealtime();stopCoachTts();
        if (!coachTtsReady || coachTts == null) { coachSpeechResult(id,true);return; }
        try {
            // Match the exact voice auditioned on the user's device, not its list position.
            android.speech.tts.Voice local=null;
            for(android.speech.tts.Voice v: coachLocalItalianVoices()) if(COACH_VOICE_NAME.equalsIgnoreCase(v.getName())){local=v;break;}
            if(local==null || coachTts.setVoice(local)!=android.speech.tts.TextToSpeech.SUCCESS){coachSpeechResult(id,true);return;}
            configureCoachSpeech();
            coachSpeechId=id;String rest=text.trim();int part=0;int max=Math.min(1800,android.speech.tts.TextToSpeech.getMaxSpeechInputLength());
            while (!rest.isEmpty()) {
                int cut=Math.min(max,rest.length());if (cut<rest.length()) {
                    int sentence=-1;for(int i=cut-1;i>=cut/3;i--){char ch=rest.charAt(i);if((ch=='.'||ch=='!'||ch=='?'||ch==';')&&Character.isWhitespace(rest.charAt(i+1))){sentence=i+1;break;}}
                    int space=rest.lastIndexOf(' ',cut);if(sentence>0)cut=sentence;else if(space>cut/2)cut=space;
                }
                String chunk=rest.substring(0,cut);rest=rest.substring(cut).trim();String utterance=id+":"+(rest.isEmpty()?"last":Integer.toString(part));
                int code=coachTts.speak(chunk,part++==0?android.speech.tts.TextToSpeech.QUEUE_FLUSH:android.speech.tts.TextToSpeech.QUEUE_ADD,speechParams(),utterance);
                if(code!=android.speech.tts.TextToSpeech.SUCCESS){stopCoachTts();coachSpeechResult(id,true);return;}
            }
        } catch(Exception failure) { stopCoachTts();coachSpeechResult(id,true); }
    }

    private java.util.ArrayList<android.speech.tts.Voice> coachLocalItalianVoices(){
        java.util.ArrayList<android.speech.tts.Voice> out=new java.util.ArrayList<>();
        if(!coachTtsReady || coachTts==null)return out;
        java.util.Set<android.speech.tts.Voice> voices=coachTts.getVoices();
        if(voices!=null)for(android.speech.tts.Voice v:voices){
            if(v!=null && v.getName()!=null && v.getLocale()!=null && "it".equals(v.getLocale().getLanguage()) && !v.isNetworkConnectionRequired() && (v.getFeatures()==null || !v.getFeatures().contains(android.speech.tts.TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)))out.add(v);
        }
        out.sort((a,b)->{int q=Integer.compare(b.getQuality(),a.getQuality());return q!=0?q:a.getName().compareTo(b.getName());});
        return out;
    }
    private void configureCoachSpeech(){
        coachTts.setPitch(1.0f); // preserve the speaker's natural timbre
        coachTts.setSpeechRate(0.93f);
        coachTts.setAudioAttributes(new android.media.AudioAttributes.Builder().setUsage(android.media.AudioAttributes.USAGE_MEDIA).setContentType(android.media.AudioAttributes.CONTENT_TYPE_SPEECH).build());
    }
    private Bundle speechParams(){Bundle b=new Bundle();b.putFloat(android.speech.tts.TextToSpeech.Engine.KEY_PARAM_VOLUME,1f);return b;}
    private void openVoiceSettings(){
        if(!coachOrigin())return;
        refreshTtsOnResume=true;
        try{startActivity(new Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));}
        catch(Exception ignored){try{startActivity(new Intent("com.android.settings.TTS_SETTINGS"));}catch(Exception ignored2){startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));}}
    }
    private static final int FILE_CHOOSER_REQUEST = 8021;
    private static final int SPEECH_INPUT_REQUEST = 8023;
    private ValueCallback<Uri[]> fileChooserCallback;
    private WebView web;
    private AppUpdateCheck appUpdateCheck;
    private PlayUpdateCheck playUpdateCheck;
    private boolean safeForPlayUpdate() {
        if (splash != null || healthQueue.current() != null || phoneGpsPermissionId != null
                || fileChooserCallback != null) return false;
        // Do not suggest installing an update while the native GPS service is active.
        try {
            android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
            if (am != null) for (android.app.ActivityManager.RunningServiceInfo service : am.getRunningServices(Integer.MAX_VALUE)) {
                if (PhoneGpsService.class.getName().equals(service.service.getClassName())) return false;
            }
        } catch (RuntimeException ignored) { }
        return true;
    }
    private ProgressBar progress;
    private TextView error;
    private String pendingState;
    private String pendingCalendarResult;
    private FrameLayout splash;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private int splashChecks;
    private int startupAttempts;
    private int startupGeneration;
    private boolean startupComplete;
    // Keep an Answer action while the WebView initializes, instead of
    // interrupting the first page load with a second full WebView navigation.
    private String pendingNativeCallPath;
    private static String validIncomingCallPath(Intent intent) {
        if(intent == null)return null;
        String path=NativeBridgeSecurity.canonicalNotificationPath(
                intent.getStringExtra("runnerpulse_notification_path"));
        if(path==null||!path.startsWith("/index.html?"))return null;
        try {
            Uri uri=Uri.parse(HOME.substring(0,HOME.length()-1)+path);
            if(!"1".equals(uri.getQueryParameter("community")))return null;
            String id=uri.getQueryParameter("callId");
            if(id!=null&&id.matches("[a-f0-9]{64}"))return path;
            String group=uri.getQueryParameter("group");
            String groupCall=uri.getQueryParameter("groupCallId");
            if(group!=null&&group.matches("[a-f0-9]{64}")&&
                    groupCall!=null&&groupCall.matches("[a-f0-9]{64}"))return path;
        }catch(RuntimeException ignored){}
        return null;
    }
    private void deliverPendingNativeCall() {
        if(!startupComplete||pendingNativeCallPath==null||web==null)return;
        String path=pendingNativeCallPath;
        pendingNativeCallPath=null;
        Intent deliver=new Intent();
        deliver.putExtra("runnerpulse_notification_path",path);
        receiveNotificationTap(deliver);
    }
    private boolean startupFailed;
    private boolean startupVisualPending;
    private final Runnable startupRetry = () -> {
        if (web != null && !startupComplete && !startupFailed) {
            if (startupAttempts >= 4) {
                startupFailure();
            } else {
                // Railway is the primary backend when Render is unavailable.
                // Try Render only after two unsuccessful Railway loads.
                activeHome = (startupAttempts == 2) ? HOME : RESERVE;
                web.stopLoading();
                web.loadUrl(activeHome);
            }
        }
    };
    private void retryStartup() {
        if (startupComplete || startupFailed || web == null) return;
        handler.removeCallbacks(startupRetry);
        if (startupAttempts >= 4) { startupFailure(); return; }
        handler.postDelayed(startupRetry, Math.min(4000L, 1500L + startupAttempts * 500L));
    }
    private void startupFailure() {
        startupFailed = true;
        startupGeneration++; // Invalidate pending readiness callbacks before a manual retry.
        startupVisualPending = false;
        handler.removeCallbacks(startupRetry);
        if (web != null) web.stopLoading();
        // Keep the native overlay opaque, even when Render is returning an error page.
        progress.setVisibility(View.GONE);
        error.setText("Connessione non riuscita. Tocca qui per riprovare.\nIn alternativa apri Runner Pulse dal browser.");
        error.setGravity(android.view.Gravity.CENTER);
        error.setVisibility(View.VISIBLE);
        error.setOnClickListener(v -> {
            startupFailed = false; startupAttempts = 0;
            error.setVisibility(View.GONE); progress.setVisibility(View.VISIBLE);
            web.loadUrl(activeHome);
        });
    }
    private void dismissSplash() {
        if (splash == null) return;
        FrameLayout old = splash;
        splash = null;
        old.setVisibility(View.GONE);
        if (old.getParent() instanceof android.view.ViewGroup) {
            ((android.view.ViewGroup) old.getParent()).removeView(old);
        }
    }
    private boolean backPending = false;
    // Avoid launching repeated Health Connect activities during Home startup.
    // The web page can request the same data repeatedly as widgets initialize.
    private long lastHealthStatusAt = 0L;
    private long lastHealthStepsAt = 0L;
    private long lastHealthSyncAt = 0L;
    private long lastHealthSleepAt = 0L;
    private long lastHealthVitalsAt = 0L;
    private long lastHealthHomeAt = 0L;
    private long lastSamsungHomeAt = 0L;
    // Only one native Health Connect activity at a time. Without this queue,
    // concurrent Home / authorization / exercise requests can clear an earlier
    // activity and cancel its lifecycleScope while it is still reading records.
    private final NativeHealthRequestQueue healthQueue = new NativeHealthRequestQueue();
    private String samsungHealthOwner = "";
    private boolean healthActivityInBackground = false;

    private void requestNativeHealth(String action) {
        if (!allowHealthRequest(action)) return;
        String next = healthQueue.enqueue(action);
        if (next != null) launchNativeHealth(next);
    }

    private void launchNativeHealth(String action) {
        try {
            Intent intent = new Intent(this, MainActivity.class);
            intent.setAction(Intent.ACTION_VIEW);
            intent.setData(Uri.parse("runnerpulseconnect://" + action));
            if ("home-samsung".equals(action)) intent.putExtra("rp_health_owner", samsungHealthOwner);
            String nonce = NativeHealthNonceRegistry.get().issue(action);
            if (nonce == null) throw new IllegalStateException("Health request nonce unavailable");
            intent.putExtra(NativeHealthNonceRegistry.EXTRA_NONCE, nonce);
            startActivity(intent);
        } catch (Exception error) {
            android.util.Log.w("RunnerPulseHealth", "Impossibile avviare la lettura: " + action, error);
            NativeHealthNonceRegistry.get().revoke(action);
            String next = healthQueue.abort(action);
            if (next != null) handler.post(() -> launchNativeHealth(next));
        }
    }

    private void finishNativeHealth(String resultType) {
        String completedAction = healthQueue.current();
        String next = healthQueue.complete(resultType);
        if (completedAction != null && !completedAction.equals(healthQueue.current())) {
            NativeHealthNonceRegistry.get().revoke(completedAction);
        }
        // Return control to the WebView before starting another transparent activity.
        if (next != null) handler.postDelayed(() -> launchNativeHealth(next), 350L);
    }

    private boolean allowHealthRequest(String kind) {
        long now = SystemClock.elapsedRealtime();
        if ("status".equals(kind)) {
            if (lastHealthStatusAt != 0L && now - lastHealthStatusAt < 20000L) return false;
            lastHealthStatusAt = now;
        } else if ("steps".equals(kind)) {
            if (lastHealthStepsAt != 0L && now - lastHealthStepsAt < 30000L) return false;
            lastHealthStepsAt = now;
        } else if ("home-samsung".equals(kind)) {
            if (lastSamsungHomeAt != 0L && now - lastSamsungHomeAt < 60000L) return false;
            lastSamsungHomeAt = now;
        } else if ("home".equals(kind)) {
            if (lastHealthHomeAt != 0L && now - lastHealthHomeAt < 60000L) return false;
            lastHealthHomeAt = now;
        } else if ("sleep".equals(kind)) {
            if (lastHealthSleepAt != 0L && now - lastHealthSleepAt < 120000L) return false;
            lastHealthSleepAt = now;
        } else if ("vitals".equals(kind)) {
            if (lastHealthVitalsAt != 0L && now - lastHealthVitalsAt < 120000L) return false;
            lastHealthVitalsAt = now;
        } else if ("sync".equals(kind)) {
            if (lastHealthSyncAt != 0L && now - lastHealthSyncAt < 60000L) return false;
            lastHealthSyncAt = now;
        }
        return true;
    }
    private static final int PUSH_PERMISSION_REQUEST = 8017;
    private boolean pushPermissionPending = false;
    private void emitPushToken(String token, String error) {
        if (web == null) return;
        String js = "window.dispatchEvent(new CustomEvent('runnerpulse:native-push-token',{detail:{token:" + JSONObject.quote(token == null ? "" : token) + ",error:" + JSONObject.quote(error == null ? "" : error) + "}}))";
        web.post(() -> web.evaluateJavascript(js, null));
    }
    // Esternalizza la dettatura al riconoscitore vocale Android: nessun audio
    // viene letto dalla WebView, il telefono restituisce soltanto il testo.
    private void emitSpeechResult(String text, String error, boolean cancelled) {
        if (web == null) return;
        String js = "window.dispatchEvent(new CustomEvent('runnerpulse:native-speech-result',{detail:{text:"
            + JSONObject.quote(text == null ? "" : text) + ",error:"
            + JSONObject.quote(error == null ? "" : error) + ",cancelled:"
            + (cancelled ? "true" : "false") + "}}));";
        web.post(() -> web.evaluateJavascript(js, null));
    }
    // V4.5: explicit foreground-only, one recognition turn at a time.
    private static final int COACH_MIC_REQUEST=8027;
    private static final int CHAT_MEDIA_MIC_REQUEST=8030;
    private PermissionRequest pendingChatMicRequest;
    private String[] pendingMediaResources;
    // R563: audio-mode routing for WebRTC is only active while a call is running.
    // Microphone permissions remain opt-in and restricted to a trusted main frame.
    private android.media.AudioManager communityAudioManager;
    private int communityPreviousAudioMode=android.media.AudioManager.MODE_NORMAL;
    private boolean communityCallAudioPrepared=false;
    private boolean communityPreviousSpeakerphone=false;
    private boolean communityVideoAudio=false;
    private android.media.AudioDeviceCallback communityVideoDeviceCallback;

    // The proximity lock belongs to active earpiece voice calls only. A WebView
    // cannot control the real sensor or safely fake a black screen in CSS.
    private PowerManager.WakeLock communityProximityLock;
    private boolean communityProximityEnabled=false;
    private android.media.AudioManager.OnCommunicationDeviceChangedListener communityDeviceListener;
    private void setCommunityProximity(boolean enabled) {
        if(!enabled) {
            communityProximityEnabled=false;
            if(communityProximityLock!=null) {
                try {if(communityProximityLock.isHeld())communityProximityLock.release();}
                catch(RuntimeException err){android.util.Log.w("RunnerPulseAudio","Unable to release proximity lock",err);}
            }
            return;
        }
        if(!communityCallAudioPrepared)return;
        // Never black out the screen while audio is routed to a speaker,
        // wired headset or Bluetooth, even if an old WebRTC event races.
        android.media.AudioManager routed=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
        if(routed!=null) {
            if(Build.VERSION.SDK_INT>=31) {
                android.media.AudioDeviceInfo device=routed.getCommunicationDevice();
                if(device!=null&&device.getType()!=android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE) {
                    setCommunityProximity(false);
                    return;
                }
            }else if(routed.isSpeakerphoneOn()||routed.isBluetoothScoOn()||routed.isWiredHeadsetOn()) {
                setCommunityProximity(false);
                return;
            }
        }
        try {
            PowerManager power=(PowerManager)getSystemService(POWER_SERVICE);
            if(power==null||!power.isWakeLockLevelSupported(0x00000020))return;
            if(communityProximityLock==null)communityProximityLock=power.newWakeLock(0x00000020,"runnerpulse:voice_proximity");
            if(!communityProximityLock.isHeld())communityProximityLock.acquire();
            communityProximityEnabled=true;
        }catch(RuntimeException err){android.util.Log.w("RunnerPulseAudio","Proximity sensor unavailable",err);}
    }

    private org.json.JSONObject inspectCommunityAudio() throws org.json.JSONException {
        android.media.AudioManager am=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
        org.json.JSONObject state=new org.json.JSONObject();
        state.put("micGranted",ContextCompat.checkSelfPermission(this,android.Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED);
        state.put("micMuted",am!=null&&am.isMicrophoneMute());
        state.put("callMode",am!=null&&am.getMode()==android.media.AudioManager.MODE_IN_COMMUNICATION);
        state.put("prepared",communityCallAudioPrepared);
        state.put("proximityEnabled",communityProximityEnabled);
        state.put("voiceVolume",am==null?-1:am.getStreamVolume(android.media.AudioManager.STREAM_VOICE_CALL));
        state.put("mediaVolume",am==null?-1:am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC));
        return state;
    }
    // Select the communication OUTPUT, not an arbitrary physical input.
    // Android pairs it with the matching microphone and its voice processing.
    private static boolean externalCommunicationDevice(android.media.AudioDeviceInfo device){
        if(device==null)return false;
        int type=device.getType();
        return type==android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO||
            type==android.media.AudioDeviceInfo.TYPE_BLE_HEADSET||
            type==android.media.AudioDeviceInfo.TYPE_BLE_SPEAKER||
            type==android.media.AudioDeviceInfo.TYPE_HEARING_AID||
            type==android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET||
            type==android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES||
            type==android.media.AudioDeviceInfo.TYPE_USB_HEADSET||
            type==android.media.AudioDeviceInfo.TYPE_USB_DEVICE;
    }
    private String routeCommunityVideo(){
        if(!communityCallAudioPrepared)return "unknown";
        android.media.AudioManager am=communityAudioManager;
        if(am==null)return "unknown";
        communityVideoAudio=true;
        setCommunityProximity(false);
        try{
            if(am.getMode()!=android.media.AudioManager.MODE_IN_COMMUNICATION)
                am.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
            if(communityVideoDeviceCallback==null){
                communityVideoDeviceCallback=new android.media.AudioDeviceCallback(){
                    @Override public void onAudioDevicesAdded(android.media.AudioDeviceInfo[] added){
                        if(communityVideoAudio&&communityCallAudioPrepared)
                            for(android.media.AudioDeviceInfo device:added)if(device.isSink()&&externalCommunicationDevice(device)){routeCommunityVideo();break;}
                    }
                    @Override public void onAudioDevicesRemoved(android.media.AudioDeviceInfo[] removed){
                        if(communityVideoAudio&&communityCallAudioPrepared)
                            for(android.media.AudioDeviceInfo device:removed)if(device.isSink()&&externalCommunicationDevice(device)){routeCommunityVideo();break;}
                    }
                };
                am.registerAudioDeviceCallback(communityVideoDeviceCallback,new android.os.Handler(android.os.Looper.getMainLooper()));
            }
            if(Build.VERSION.SDK_INT>=31){
                android.media.AudioDeviceInfo current=am.getCommunicationDevice();
                java.util.List<android.media.AudioDeviceInfo> available=am.getAvailableCommunicationDevices();
                if(externalCommunicationDevice(current))
                    for(android.media.AudioDeviceInfo item:available)
                        if(item.getId()==current.getId())return "external";
                for(android.media.AudioDeviceInfo item:available)
                    if(externalCommunicationDevice(item)&&am.setCommunicationDevice(item))return "external";
                if(current!=null&&current.getType()==android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)return "speaker";
                for(android.media.AudioDeviceInfo item:available)
                    if(item.getType()==android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER&&am.setCommunicationDevice(item))return "speaker";
                return "unknown";
            }
            if(am.isBluetoothScoOn()||am.isWiredHeadsetOn())return "external";
            for(android.media.AudioDeviceInfo item:am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS)){
                if(externalCommunicationDevice(item)){
                    // Let Chromium/Android establish the legacy headset route.
                    am.setSpeakerphoneOn(false);return "external";
                }
            }
            am.setSpeakerphoneOn(true);return "speaker";
        }catch(RuntimeException err){
            android.util.Log.w("RunnerPulseAudio","Video audio routing unavailable",err);
            return "unknown";
        }
    }
    private boolean routeCommunityAudio(String device){
        if(!communityCallAudioPrepared)return false;
        android.media.AudioManager am=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
        if(am==null||!("speaker".equals(device)||"earpiece".equals(device)))return false;
        if("speaker".equals(device))setCommunityProximity(false);
        try{
            if(Build.VERSION.SDK_INT>=31){
                final int type="speaker".equals(device)?android.media.AudioDeviceInfo.TYPE_BUILTIN_SPEAKER:android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE;
                for(android.media.AudioDeviceInfo item:am.getAvailableCommunicationDevices())
                    if(item.getType()==type){boolean routed=am.setCommunicationDevice(item);if(routed&&"earpiece".equals(device)&&communityProximityEnabled)setCommunityProximity(true);return routed;}
                return false;
            }
            am.setSpeakerphoneOn("speaker".equals(device));
            return true;
        }catch(RuntimeException err){
            android.util.Log.w("RunnerPulseAudio","Unable to route communication audio",err);
            return false;
        }
    }
    private void prepareCommunityAudio(boolean calling){
        stopConversationRecognition();
        stopCoachTts();
        if(!calling)return;
        try{
            android.media.AudioManager am=(android.media.AudioManager)getSystemService(AUDIO_SERVICE);
            if(am==null)return;
            if(!communityCallAudioPrepared){
                communityPreviousAudioMode=am.getMode();
                communityPreviousSpeakerphone=am.isSpeakerphoneOn();
                communityCallAudioPrepared=true;
                communityAudioManager=am;
            }
            am.setMode(android.media.AudioManager.MODE_IN_COMMUNICATION);
            if(Build.VERSION.SDK_INT>=31&&communityDeviceListener==null) {
                communityDeviceListener=device->{
                    if(communityProximityEnabled&&device!=null&&
                       device.getType()!=android.media.AudioDeviceInfo.TYPE_BUILTIN_EARPIECE)
                        setCommunityProximity(false);
                };
                am.addOnCommunicationDeviceChangedListener(getMainExecutor(),communityDeviceListener);
            }
        }catch(RuntimeException err){
            android.util.Log.w("RunnerPulseAudio","Android audio routing unavailable",err);
        }
    }
    private void finishCommunityAudio(){
        setCommunityProximity(false);
        if(!communityCallAudioPrepared)return;
        communityCallAudioPrepared=false;
        communityVideoAudio=false;
        try{
            if(communityAudioManager!=null){
                if(communityVideoDeviceCallback!=null){
                    try{communityAudioManager.unregisterAudioDeviceCallback(communityVideoDeviceCallback);}
                    catch(RuntimeException err){android.util.Log.w("RunnerPulseAudio","Video audio callback cleanup failed",err);}
                    communityVideoDeviceCallback=null;
                }
                if(Build.VERSION.SDK_INT>=31&&communityDeviceListener!=null) {
                    communityAudioManager.removeOnCommunicationDeviceChangedListener(communityDeviceListener);
                    communityDeviceListener=null;
                }
                if(Build.VERSION.SDK_INT>=31)communityAudioManager.clearCommunicationDevice();
                else communityAudioManager.setSpeakerphoneOn(communityPreviousSpeakerphone);
                communityAudioManager.setMode(communityPreviousAudioMode);
            }
        }catch(RuntimeException err){
            android.util.Log.w("RunnerPulseAudio","Audio mode restore unavailable",err);
        }finally{
            communityAudioManager=null;
        }
    }
    private void finishChatMicRequest(boolean granted){
        final PermissionRequest request=pendingChatMicRequest;
        pendingChatMicRequest=null;
        String[] resources=pendingMediaResources;
        pendingMediaResources=null;
        if(request==null)return;
        try{
            if(granted&&resources!=null&&web!=null&&web.getUrl()!=null&&trustedUrl(web.getUrl())&&!isFinishing()&&!isDestroyed()&&trustedUrl(request.getOrigin().toString())){prepareCommunityAudio(false);request.grant(resources);}
            else request.deny();
        }catch(Exception ignored){}
    }
    private android.speech.SpeechRecognizer conversationRecognizer;
    private String conversationRequest;
    private void stopConversationRecognition(){
        conversationRequest=null;
        android.speech.SpeechRecognizer r=conversationRecognizer;conversationRecognizer=null;
        if(r!=null){try{r.cancel();}catch(Exception ignored){}try{r.destroy();}catch(Exception ignored){}}
    }
    private void conversationResult(String id,String text,String error){
        if(!coachOrigin())return;
        String detail="{\"id\":"+JSONObject.quote(id)+",\"text\":"+JSONObject.quote(text==null?"":text)+",\"error\":"+JSONObject.quote(error==null?"":error)+"}";
        web.evaluateJavascript("window.dispatchEvent(new CustomEvent('runnerpulse:conversation-result',{detail:"+detail+"}));",null);
    }
    private void startConversationRecognition(String id){
        if(!coachOrigin())return;
        if(ContextCompat.checkSelfPermission(this,android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            conversationResult(id,"","Autorizza il microfono, poi riattiva la conversazione.");
            try{ActivityCompat.requestPermissions(this,new String[]{android.Manifest.permission.RECORD_AUDIO},COACH_MIC_REQUEST);}catch(Exception ignored){}return;
        }
        stopConversationRecognition();stopCoachTts();
        try{
            if(!android.speech.SpeechRecognizer.isRecognitionAvailable(this)){conversationResult(id,"","Riconoscimento vocale non disponibile.");return;}
            final android.speech.SpeechRecognizer r=android.speech.SpeechRecognizer.createSpeechRecognizer(this);
            conversationRecognizer=r;conversationRequest=id;
            r.setRecognitionListener(new android.speech.RecognitionListener(){
                private boolean valid(){return conversationRecognizer==r&&id.equals(conversationRequest)&&coachOrigin();}
                @Override public void onReadyForSpeech(Bundle p){}
                @Override public void onBeginningOfSpeech(){}
                @Override public void onRmsChanged(float rms){}
                @Override public void onBufferReceived(byte[] buffer){}
                @Override public void onEndOfSpeech(){}
                @Override public void onPartialResults(Bundle p){}
                @Override public void onEvent(int type,Bundle p){}
                @Override public void onError(int error){
                    if(!valid())return;stopConversationRecognition();
                    String message;
                    switch(error){
                        case android.speech.SpeechRecognizer.ERROR_NO_MATCH:
                        case android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT: message="Nessun messaggio riconosciuto.";break;
                        case android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS: message="Autorizza il microfono nelle impostazioni Android.";break;
                        case android.speech.SpeechRecognizer.ERROR_NETWORK:
                        case android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT: message="Riconoscimento vocale: connessione non disponibile.";break;
                        case android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY: message="Microfono occupato. Riprova.";break;
                        default: message="Riconoscimento vocale non disponibile. Riprova.";
                    }
                    conversationResult(id,"",message);
                }
                @Override public void onResults(Bundle result){if(!valid())return;ArrayList<String> values=result.getStringArrayList(android.speech.SpeechRecognizer.RESULTS_RECOGNITION);String text=values==null||values.isEmpty()?"":values.get(0);stopConversationRecognition();conversationResult(id,text,"");}
            });
            Intent intent=new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE,"it-IT");intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS,1);
            r.startListening(intent);
        }catch(Exception e){stopConversationRecognition();conversationResult(id,"","Riconoscimento vocale non disponibile.");}
    }
    private static final int EXPORT_RP_REQUEST=8028;
    private String pendingExportText;
    private void exportRunnerPulseFile(String name,String text){
        if(!coachOrigin()||pendingExportText!=null||text==null||text.length()>2000000||name==null||!name.matches("runner-pulse-(percorso[.]gpx|[0-9]{4}-[0-9]{2}[.]txt)"))return;
        pendingExportText=text;
        try{Intent intent=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(name.endsWith(".gpx")?"application/gpx+xml":"text/plain");intent.putExtra(Intent.EXTRA_TITLE,name);startActivityForResult(intent,EXPORT_RP_REQUEST);}
        catch(Exception e){pendingExportText=null;android.widget.Toast.makeText(this,"Esportazione non disponibile",android.widget.Toast.LENGTH_SHORT).show();}
    }
    private void startSpeechInput() {
        try {
            Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "it-IT");
            intent.putExtra(RecognizerIntent.EXTRA_PROMPT, "Detta il messaggio per Runner Pulse");
            intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
            startActivityForResult(intent, SPEECH_INPUT_REQUEST);
        } catch (android.content.ActivityNotFoundException e) {
            emitSpeechResult(null, "Riconoscimento vocale Android non disponibile. Attiva la dettatura Google o usa il microfono della tastiera.", false);
        } catch (Exception e) {
            emitSpeechResult(null, "Impossibile avviare la dettatura Android. Controlla le impostazioni vocali del telefono.", false);
        }
    }
    private void obtainPushToken(boolean promptPermission) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, "android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) {
            if (!promptPermission) { emitPushToken(null, "Autorizzazione notifiche non concessa."); return; }
            pushPermissionPending = true;
            ActivityCompat.requestPermissions(this, new String[]{"android.permission.POST_NOTIFICATIONS"}, PUSH_PERMISSION_REQUEST);
            return;
        }
        RunnerPulseMessagingService.createChannel(this);
        FirebaseMessaging.getInstance().getToken().addOnCompleteListener(task -> {
            if (task.isSuccessful() && task.getResult() != null) emitPushToken(task.getResult(), null);
            else emitPushToken(null, "Token Firebase non disponibile. Riprova.");
        });
    }
    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if(requestCode==COACH_MIC_REQUEST)return;
        if(requestCode==CHAT_MEDIA_MIC_REQUEST){boolean all=true;for(int result:grantResults)if(result!=PackageManager.PERMISSION_GRANTED)all=false;finishChatMicRequest(grantResults.length>0&&all);return;}
        if(requestCode==PHONE_GPS_REQUEST){phoneGpsPermissionReady=true;completePhoneGpsPermission();return;}
        if(requestCode==WEATHER_LOCATION_REQUEST){finishWeatherLocation(grantResults.length>0 && grantResults[0]==PackageManager.PERMISSION_GRANTED && web!=null && web.getUrl()!=null && trustedUrl(web.getUrl()) && !isFinishing());return;}
        if (requestCode != PUSH_PERMISSION_REQUEST || !pushPermissionPending) return;
        pushPermissionPending = false;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) obtainPushToken(false);
        else emitPushToken(null, "Notifiche bloccate: abilita Runner Pulse nelle impostazioni Android.");
    }


    /**
     * Origin- and main-frame-scoped replacement for the legacy
     * addJavascriptInterface bridge. A document-start shim preserves the
     * existing RunnerPulseHealthNative method names for the current web app,
     * but every call crosses WebMessageListener, where Android supplies the
     * source origin and frame. If either AndroidX WebKit feature is missing,
     * no native bridge is exposed at all rather than falling back to the
     * frame-agnostic legacy interface.
     */
    private void installNativeBridge() {
        if (!androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)
                || !androidx.webkit.WebViewFeature.isFeatureSupported(
                    androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)) {
            android.util.Log.w("RunnerPulseBridge",
                    "WebMessage/document-start unavailable; native bridge disabled");
            return;
        }
        java.util.Set<String> origins = new java.util.HashSet<>(java.util.Arrays.asList(
                "https://runner-pulse-web.onrender.com",
                "https://runner-pulse-avvio-production.up.railway.app"));
        androidx.webkit.WebViewCompat.addWebMessageListener(web, "RunnerPulseNativeBridge",
                origins,
                (view, message, sourceOrigin, isMainFrame, reply) -> {
                    if (!isMainFrame || sourceOrigin == null
                            || !"https".equals(sourceOrigin.getScheme())
                            || !trustedUrl(sourceOrigin.toString())
                            || (sourceOrigin.getPort() != -1 && sourceOrigin.getPort() != 443)) return;
                    final String raw = message.getData();
                    if (raw == null || raw.length() > 6_000_000) return;
                    runOnUiThread(() -> dispatchNativeBridge(raw));
                });
        String shim = "(()=>{"
                + "const send=(action,args)=>{try{const bridge=window.RunnerPulseNativeBridge;"
                + "if(bridge&&typeof bridge.postMessage==='function')"
                + "bridge.postMessage(JSON.stringify({action:action,args:Array.from(args)}));}catch(e){}};"
                + "const api={};"
                + "['shareActivityPng','speakCoach','speakCoachMale','preparePhoneGps',"
                + "'setPhoneGpsScreen','speakCoachFixed','stopCoachSpeech','openCoachVoiceSettings',"
                + "'startCoachConversation','stopCoachConversation','exportRunnerPulseFile',"
                + "'requestSpeechInput','openTestUpdate','requestPushToken','requestPushStatusToken',"
                + "'requestPermissionStatus','requestHealthAuthorization','requestHealthRevocation',"
                + "'requestSteps','requestSamsungHomeHealth','requestHomeHealth','requestSleep',"
                + "'requestVitals','requestExerciseSync'].forEach(name=>{api[name]=(...args)=>send(name,args);});"
                + "Object.defineProperty(window,'RunnerPulseHealthNative',"
                + "{value:Object.freeze(api),configurable:false,writable:false});"
                + "})();";
        androidx.webkit.WebViewCompat.addDocumentStartJavaScript(web, shim, origins);
    }

    private static String bridgeString(org.json.JSONArray args, int index, int maxLength) {
        if (args == null || index < 0 || index >= args.length() || args.isNull(index)) return null;
        Object value = args.opt(index);
        if (!(value instanceof String)) return null;
        String text = (String) value;
        return text.length() <= maxLength ? text : null;
    }

    private void dispatchNativeBridge(String raw) {
        if (!coachOrigin()) return;
        final String action;
        final org.json.JSONArray args;
        try {
            JSONObject request = new JSONObject(raw);
            action = request.optString("action", "");
            args = request.optJSONArray("args");
        } catch (Exception ignored) {
            return;
        }
        if (!NativeBridgeSecurity.isBridgeAction(action) || args == null || args.length() > 2) return;

        switch (action) {
            case "shareActivityPng": {
                String encoded = bridgeString(args, 0, 5_000_000);
                if (encoded == null) return;
                if (SystemClock.elapsedRealtime() - lastActivityShare < 1200) return;
                lastActivityShare = SystemClock.elapsedRealtime();
                shareActivityImage(encoded);
                return;
            }
            case "speakCoach":
            case "speakCoachMale": {
                String text = bridgeString(args, 0, 12000);
                String requestId = bridgeString(args, 1, 64);
                if (text == null || text.trim().isEmpty() || requestId == null
                        || !requestId.matches("[0-9-]{1,64}")) return;
                speakCoachLocal(text, requestId);
                return;
            }
            case "speakCoachFixed": {
                String text = bridgeString(args, 0, 12000);
                String requestId = bridgeString(args, 1, 80);
                if (text == null || requestId == null
                        || !requestId.matches("[A-Za-z0-9-]{1,80}")) return;
                speakCoachLocal(text, requestId);
                return;
            }
            case "preparePhoneGps": {
                String id = bridgeString(args, 0, 64);
                if (id == null || !id.matches("[0-9-]{1,64}")) return;
                preparePhoneGps(id);
                return;
            }
            case "setPhoneGpsScreen": {
                Object enabled = args.opt(0);
                if (!(enabled instanceof Boolean)) return;
                keepGpsScreen((Boolean) enabled);
                return;
            }
            case "stopCoachSpeech":
                stopCoachTts();
                return;
            case "openCoachVoiceSettings":
                openVoiceSettings();
                return;
            case "startCoachConversation": {
                String id = bridgeString(args, 0, 64);
                if (id == null || !id.matches("[0-9-]{1,64}")) return;
                startConversationRecognition(id);
                return;
            }
            case "stopCoachConversation":
                stopConversationRecognition();
                return;
            case "exportRunnerPulseFile": {
                String name = bridgeString(args, 0, 128);
                String text = bridgeString(args, 1, 2_000_000);
                if (name == null || text == null) return;
                exportRunnerPulseFile(name, text);
                return;
            }
            case "requestSpeechInput":
                startSpeechInput();
                return;
            case "openTestUpdate": {
                String path = bridgeString(args, 0, 160);
                if (path == null
                        || !path.matches("/runner-pulse[.]apk[?]testTicket=[a-f0-9]{64}")) return;
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW,
                            Uri.parse(activeHome.substring(0, activeHome.length() - 1) + path)));
                } catch (Exception ignored) { }
                return;
            }
            case "requestPushToken":
                obtainPushToken(true);
                return;
            case "requestPushStatusToken":
                obtainPushToken(false);
                return;
            case "requestPermissionStatus":
                requestNativeHealth("status");
                return;
            case "requestHealthAuthorization":
                requestNativeHealth("authorize");
                return;
            case "requestHealthRevocation":
                requestNativeHealth("revoke-auto");
                return;
            case "requestSteps":
                requestNativeHealth("steps");
                return;
            case "requestSamsungHomeHealth": {
                String uid = bridgeString(args, 0, 128);
                if (uid == null || !uid.matches("[A-Za-z0-9_-]{1,128}")
                        || healthQueue.contains("home-samsung")) return;
                if (!allowHealthRequest("home-samsung")) return;
                samsungHealthOwner = uid;
                String next = healthQueue.enqueue("home-samsung");
                if (next != null) launchNativeHealth(next);
                return;
            }
            case "requestHomeHealth":
                requestNativeHealth("home");
                return;
            case "requestSleep":
                requestNativeHealth("sleep");
                return;
            case "requestVitals":
                requestNativeHealth("vitals");
                return;
            case "requestExerciseSync":
                requestNativeHealth("sync");
                return;
            default:
                // isBridgeAction above is the allowlist; this is unreachable
                // unless the allowlist and dispatch drift apart.
        }
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        initCoachTts();
        setVolumeControlStream(android.media.AudioManager.STREAM_MUSIC);
        if (!BuildConfig.PLAY_DISTRIBUTION) appUpdateCheck = new AppUpdateCheck(this, () -> splash == null && healthQueue.current() == null);
        else {
            try { playUpdateCheck = new PlayUpdateCheck(this); }
            catch (RuntimeException error) { android.util.Log.d("RunnerPulseUpdate", "Play non disponibile", error); }
        }
        if (state != null) {pendingState=state.getString("mobileLoginState");pendingCalendarResult=state.getString("calendarResult");}
        // Explicit insets: Android 15 enforces edge-to-edge even for target SDK 35.
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().getDecorView().setSystemUiVisibility(0);
        FrameLayout frame = new FrameLayout(this);
        frame.setBackgroundColor(Color.rgb(14, 25, 48));
        ViewCompat.setOnApplyWindowInsetsListener(frame, (view, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                WindowInsetsCompat.Type.statusBars() | WindowInsetsCompat.Type.navigationBars() |
                WindowInsetsCompat.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        web = new WebView(this);
        web.setBackgroundColor(Color.rgb(14, 25, 48));
        frame.addView(web, new FrameLayout.LayoutParams(-1, -1));
        splash = new FrameLayout(this);
        splash.setBackgroundColor(Color.rgb(244, 113, 28));
        splash.setClickable(true);
        frame.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        TextView splashTitle = new TextView(this);
        splashTitle.setText("RUNNER PULSE");
        splashTitle.setTextColor(Color.WHITE);
        splashTitle.setTextSize(30);
        splashTitle.setTypeface(null, Typeface.BOLD);
        splashTitle.setGravity(android.view.Gravity.CENTER);
        FrameLayout.LayoutParams titleParams=new FrameLayout.LayoutParams(-1, 100, android.view.Gravity.CENTER);
        titleParams.bottomMargin=160;
        splash.addView(splashTitle,titleParams);
        progress = new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        progress.setIndeterminate(true);
        progress.setProgressTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        progress.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
        TextView splashMessage = new TextView(this);
        splashMessage.setText("Caricamento…");
        splashMessage.setTextSize(16); splashMessage.setTextColor(Color.WHITE); splashMessage.setGravity(android.view.Gravity.CENTER);
        FrameLayout.LayoutParams messageParams = new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.CENTER);
        messageParams.topMargin = Math.round(100 * getResources().getDisplayMetrics().density); splash.addView(splashMessage, messageParams);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(-1, 12, android.view.Gravity.CENTER);
        p.leftMargin=70; p.rightMargin=70; p.topMargin=80;
        splash.addView(progress, p);
        error = new TextView(this);
        error.setTextColor(Color.WHITE);
        error.setTextSize(16);
        error.setPadding(40, 40, 40, 40);
        error.setVisibility(View.GONE);
        splash.addView(error, new FrameLayout.LayoutParams(-1, -2, android.view.Gravity.CENTER));
        setContentView(frame);

        WebSettings settings = web.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setGeolocationEnabled(true);
        settings.setDatabaseEnabled(true);
        // WebRTC remote audio may need to play after a user has accepted a call.
        settings.setMediaPlaybackRequiresUserGesture(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        settings.setAllowFileAccess(false);
        // Android document picker returns content:// URIs, not file:// paths.
        settings.setAllowContentAccess(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
        String versionMarker = "";
        try { versionMarker = " RunnerPulseVersion/" + getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode(); }
        catch (PackageManager.NameNotFoundException ignored) { }
        settings.setUserAgentString(settings.getUserAgentString() + " RunnerPulseAndroidWebView/1" + versionMarker);
        installNativeBridge();
        // R563: origin-scoped control channel (no audio samples or recording data).
        // Android Chromium sometimes fails to select the communication input
        // unless its host prepares MODE_IN_COMMUNICATION before WebRTC capture.
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) {
            androidx.webkit.WebViewCompat.addWebMessageListener(web,"RunnerPulseAudioNative",
                new java.util.HashSet<>(java.util.Arrays.asList("https://runner-pulse-web.onrender.com","https://runner-pulse-avvio-production.up.railway.app")),
                (view,message,sourceOrigin,isMainFrame,reply)->{
                    if(!isMainFrame||!"https".equals(sourceOrigin.getScheme())||!trustedUrl(sourceOrigin.toString())||!coachOrigin())return;
                    final String raw=message.getData();
                    if(raw==null||raw.length()>256)return;
                    try{
                        JSONObject q=new JSONObject(raw);
                        String action=q.optString("action"),requestId=q.optString("requestId");
                        if(!requestId.matches("[0-9a-zA-Z-]{1,48}")||
                            !java.util.Arrays.asList("prepare","release","inspect","route","proximity").contains(action))return;
                        final boolean isCall="call".equals(q.optString("mode"));
                        if(!("record".equals(q.optString("mode"))||isCall))return;
                        runOnUiThread(()->{
                            if(!coachOrigin())return;
                            try{
                                JSONObject result=new JSONObject().put("requestId",requestId);
                                if("prepare".equals(action)){
                                    prepareCommunityAudio(isCall);result.put("ok",true);
                                    if(isCall&&"video".equals(q.optString("device")))result.put("route",routeCommunityVideo());
                                }
                                else if("release".equals(action)){finishCommunityAudio();result.put("ok",true);}
                                else if("inspect".equals(action)){
                                    if(!isCall)return;
                                    result=inspectCommunityAudio().put("requestId",requestId).put("ok",true);
                                }else if("proximity".equals(action)){
                                    if(!isCall)return;
                                    setCommunityProximity(q.optBoolean("enabled",false));
                                    result.put("ok",true).put("enabled",communityProximityEnabled);
                                }else{
                                    if(!isCall)return;
                                    if("video".equals(q.optString("device"))){
                                        String route=routeCommunityVideo();
                                        result.put("route",route).put("ok",!"unknown".equals(route));
                                    }else result.put("ok",routeCommunityAudio(q.optString("device")));
                                }
                                reply.postMessage(result.toString());
                            }catch(Exception err){
                                android.util.Log.w("RunnerPulseAudio","Native audio preparation unsuccessful",err);
                            }
                        });
                    }catch(Exception ignored){}
                });
        }
        // Origin-scoped channel: GPS commands and raw coordinates only in the trusted main frame.
        if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.WEB_MESSAGE_LISTENER)) {
            androidx.webkit.WebViewCompat.addWebMessageListener(web,"RunnerPulseGpsNative",
                new java.util.HashSet<>(java.util.Arrays.asList("https://runner-pulse-web.onrender.com","https://runner-pulse-avvio-production.up.railway.app")),
                (view,message,sourceOrigin,isMainFrame,reply)-> {
                    if(!isMainFrame || !("https".equals(sourceOrigin.getScheme())&&trustedUrl(sourceOrigin.toString())&&(sourceOrigin.getPort()==-1||sourceOrigin.getPort()==443)) || !coachOrigin())return;
                    String action="",requestId="";
                    try {
                        String raw=message.getData();if(raw==null||raw.length()>1024)return;
                        JSONObject q=new JSONObject(raw);action=q.optString("action");requestId=q.optString("requestId");
                        if(!requestId.matches("[0-9-]{1,64}")||!java.util.Arrays.asList("owner","snapshot","start","pause","finish","saved","discard").contains(action))return;
                        JSONObject result=PhoneGpsService.command(this,q.optString("owner"),action,q.optString("sport"),q.optString("id"),coachForeground);
                        reply.postMessage(new JSONObject().put("requestId",requestId).put("data",result).toString());
                    }catch(Exception e){try{reply.postMessage(new JSONObject().put("requestId",requestId).put("error",e instanceof IllegalArgumentException||e instanceof IllegalStateException?e.getMessage():"GPS non disponibile.").toString());}catch(Exception ignored){}}
                });
        }

        web.setWebChromeClient(new WebChromeClient() {
            @Override public void onPermissionRequest(PermissionRequest request){
                runOnUiThread(()->{
                    if(!coachOrigin()||!trustedUrl(request.getOrigin().toString())){
                        request.deny();return;
                    }
                    // Only WebRTC microphone and camera resources on trusted app origins.
                    // In particular, never grant protected media, MIDI or unrelated access.
                    boolean microphone=false,camera=false,allowed=request.getResources().length>0;
                    for(String resource:request.getResources()){
                        if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(resource))microphone=true;
                        else if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(resource))camera=true;
                        else allowed=false;
                    }
                    if(!allowed){request.deny();return;}
                    java.util.ArrayList<String> missing=new java.util.ArrayList<>();
                    if(microphone&&ContextCompat.checkSelfPermission(WebViewLauncherActivity.this,android.Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED)
                        missing.add(android.Manifest.permission.RECORD_AUDIO);
                    if(camera&&ContextCompat.checkSelfPermission(WebViewLauncherActivity.this,android.Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)
                        missing.add(android.Manifest.permission.CAMERA);
                    if(missing.isEmpty()){prepareCommunityAudio(false);request.grant(request.getResources());return;}
                    finishChatMicRequest(false);
                    pendingChatMicRequest=request;
                    pendingMediaResources=request.getResources().clone();
                    ActivityCompat.requestPermissions(WebViewLauncherActivity.this,missing.toArray(new String[0]),CHAT_MEDIA_MIC_REQUEST);
                });
            }
            @Override public void onPermissionRequestCanceled(PermissionRequest request){
                runOnUiThread(()->{if(pendingChatMicRequest==request){pendingChatMicRequest=null;pendingMediaResources=null;}});
            }
            @Override public void onGeolocationPermissionsShowPrompt(String origin, android.webkit.GeolocationPermissions.Callback callback) {
                if(!weatherOrigin(origin)||!coachOrigin()){callback.invoke(origin,false,false);return;}
                if(ContextCompat.checkSelfPermission(WebViewLauncherActivity.this,android.Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED){callback.invoke(origin,true,false);return;}
                finishWeatherLocation(false);weatherLocationOrigin=origin;weatherLocationCallback=callback;
                ActivityCompat.requestPermissions(WebViewLauncherActivity.this,new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION},WEATHER_LOCATION_REQUEST);
            }
            @Override public void onGeolocationPermissionsHidePrompt(){finishWeatherLocation(false);}
            @Override public boolean onShowFileChooser(WebView view,
                    ValueCallback<Uri[]> callback, FileChooserParams params) {
                if (fileChooserCallback != null) fileChooserCallback.onReceiveValue(null);
                fileChooserCallback = callback;
                try {
                    // Image-only uploads open the system photo library, not the generic file browser.
                    boolean photosOnly = false;
                    boolean otherTypes = false;
                    if (params != null && params.getAcceptTypes() != null) {
                        for (String value : params.getAcceptTypes()) {
                            if (value == null) continue;
                            for (String item : value.split(",")) {
                                String type = item.trim().toLowerCase(java.util.Locale.ROOT);
                                if (type.isEmpty()) continue;
                                if (type.startsWith("image/") || type.matches("\\.(jpe?g|png|webp|heic|heif|avif|bmp|gif)")) photosOnly = true;
                                else otherTypes = true;
                            }
                        }
                    }
                    if (photosOnly && !otherTypes && !params.isCaptureEnabled()) {
                        if (android.os.Build.VERSION.SDK_INT >= 33) {
                            try {
                                Intent photos = new Intent(android.provider.MediaStore.ACTION_PICK_IMAGES);
                                photos.setType("image/*");
                                startActivityForResult(photos, FILE_CHOOSER_REQUEST);
                                return true;
                            } catch (android.content.ActivityNotFoundException ignored) {
                                // Devices without Photo Picker use the image-filtered document chooser.
                            }
                        }
                        Intent photos = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        photos.addCategory(Intent.CATEGORY_OPENABLE);
                        photos.setType("image/*");
                        if (params.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE) {
                            photos.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
                        }
                        startActivityForResult(photos, FILE_CHOOSER_REQUEST);
                    } else {
                        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                        picker.addCategory(Intent.CATEGORY_OPENABLE);
                        picker.setType("*/*");
                        picker.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{
                            "application/octet-stream", "application/zip", "application/x-zip-compressed",
                            "application/vnd.ant.fit", "application/xml", "text/xml", "*/*"});
                        startActivityForResult(picker, FILE_CHOOSER_REQUEST);
                    }
                    return true;
                } catch (Exception e) {
                    fileChooserCallback = null;
                    callback.onReceiveValue(null);
                    android.widget.Toast.makeText(WebViewLauncherActivity.this,
                        "Impossibile aprire i file Android", android.widget.Toast.LENGTH_LONG).show();
                    return true;
                }
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme();
                if (request.isForMainFrame() && officialBrowserLink(uri)) {
                    openOfficialBrowserLink(uri);
                    return true;
                }
                // Play builds receive native updates exclusively through Google Play.
                if (BuildConfig.PLAY_DISTRIBUTION && trustedUrl(uri.toString()) &&
                    (UpdatePolicy.DOWNLOAD_PATH.equals(uri.getPath()) || uri.getQueryParameter("appUpdate") != null || uri.getQueryParameter("appUpdateTest") != null)) {
                    android.widget.Toast.makeText(WebViewLauncherActivity.this, "Aggiornamenti disponibili tramite Google Play", android.widget.Toast.LENGTH_SHORT).show();
                    return true;
                }
                if ("runnerpulsecalendar".equalsIgnoreCase(scheme) && "start".equalsIgnoreCase(uri.getHost())) {
                    String target = uri.getQueryParameter("url");
                    if (target == null) return true;
                    try {
                        Uri browserUrl=Uri.parse(target);
                        // Accettiamo soltanto l'URL di autorizzazione Google creato dal nostro server.
                        if (!"https".equalsIgnoreCase(browserUrl.getScheme()) ||
                            !"accounts.google.com".equalsIgnoreCase(browserUrl.getHost()) ||
                            !"/o/oauth2/v2/auth".equals(browserUrl.getPath()) ||
                            browserUrl.getQueryParameter("state") == null) return true;
                        try { new CustomTabsIntent.Builder().build().launchUrl(WebViewLauncherActivity.this, browserUrl); }
                        catch(Exception e){ startActivity(new Intent(Intent.ACTION_VIEW,browserUrl)); }
                    } catch(Exception ignored) { }
                    return true;
                }
                if ("runnerpulseauth".equalsIgnoreCase(scheme) && "start".equalsIgnoreCase(uri.getHost())) {
                    String state = uri.getQueryParameter("state");
                    if (state != null && state.matches("[A-Za-z0-9_-]{32,128}")) {
                        pendingState = state;
                        Uri browserUrl = Uri.parse(activeHome + "mobile-login.html?state=" + Uri.encode(state));
                        try { new CustomTabsIntent.Builder().build().launchUrl(WebViewLauncherActivity.this, browserUrl); }
                        catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, browserUrl)); }
                    }
                    return true;
                }
                if ("runnerpulseconnect".equalsIgnoreCase(scheme) ||
                    ("intent".equalsIgnoreCase(scheme) && "authorize".equalsIgnoreCase(uri.getHost()) &&
                     uri.toString().contains("scheme=runnerpulseconnect"))) {
                    try {
                        String action = "authorize";
                        if ("runnerpulseconnect".equalsIgnoreCase(scheme)) {
                            String hostAction = uri.getHost();
                            if ("revoke".equalsIgnoreCase(hostAction) || "status".equalsIgnoreCase(hostAction) || "sync".equalsIgnoreCase(hostAction) || "steps".equalsIgnoreCase(hostAction)) action = hostAction;
                        }
                        requestNativeHealth(action);
                    } catch (Exception e) {
                        android.widget.Toast.makeText(WebViewLauncherActivity.this,
                            "Impossibile aprire Health Connect: " + e.getClass().getSimpleName(),
                            android.widget.Toast.LENGTH_LONG).show();
                    }
                    return true;
                }
                if (!"https".equalsIgnoreCase(scheme)) return true;
                String host = uri.getHost();
                if (trustedUrl(uri.toString())) return false;
                // Google/Firebase auth must use a real browser; browser cookies are not shared with WebView.
                try { new CustomTabsIntent.Builder().build().launchUrl(WebViewLauncherActivity.this, uri); }
                catch (Exception e) { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
                return true;
            }
            @Override public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                if (trustedUrl(url)) activeHome = url.startsWith(RESERVE) ? RESERVE : HOME;
                keepGpsScreen(false);
                stopConversationRecognition();stopCoachTts();
                if (!startupComplete && !startupFailed && url != null && trustedUrl(url)) {
                    startupGeneration++; startupAttempts++; splashChecks = 0; startupVisualPending = false;
                    handler.removeCallbacks(startupRetry);
                    // A request which never completes also needs a bounded recovery.
                    handler.postDelayed(startupRetry, 14000L);
                }
            }
            @Override public void onPageFinished(WebView view, String url) {
                if (url != null && trustedUrl(url)) {
                    checkAppReady(); deliverCalendarResult();
                }
            }
            @Override public void onReceivedHttpError(WebView view, WebResourceRequest req, WebResourceResponse response) {
                if (req.isForMainFrame() && !startupComplete) retryStartup();
            }
            @Override public void onReceivedError(WebView view, android.webkit.WebResourceRequest req, android.webkit.WebResourceError err) {
                if (req.isForMainFrame()) {
                    if (!startupComplete) retryStartup();
                    else showError("Impossibile caricare Runner Pulse. Controlla la connessione e riapri l'app.");
                }
            }
        });
        // Restore the WebView history on Activity recreation. The web module
        // restores the authenticated SPA screen and scroll after a process death.
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::navigateBack);
        }
        android.webkit.WebBackForwardList restored = state == null ? null : web.restoreState(state);
        if (restored == null || restored.getCurrentItem() == null ||
            !trustedUrl(restored.getCurrentItem().getUrl())) {
            // A cold notification launch needs exactly one WebView navigation:
            // load the authenticated call deep link as the initial document.
            // Old behavior loaded Home and immediately loaded index.html again.
            String firstCallPath=validIncomingCallPath(getIntent());
            if(firstCallPath!=null){
                getIntent().removeExtra("runnerpulse_notification_path");
                web.loadUrl(activeHome.substring(0,activeHome.length()-1)+firstCallPath);
            } else web.loadUrl(activeHome);
        } else {
            handler.postDelayed(() -> { if (!startupComplete) checkAppReady(); }, 500L);
        }
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode==EXPORT_RP_REQUEST){
            String content=pendingExportText;pendingExportText=null;
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&content!=null){
                try(java.io.OutputStream stream=getContentResolver().openOutputStream(data.getData(),"w")){if(stream==null)throw new java.io.IOException();stream.write(content.getBytes(StandardCharsets.UTF_8));android.widget.Toast.makeText(this,"File salvato",android.widget.Toast.LENGTH_SHORT).show();}
                catch(Exception e){android.widget.Toast.makeText(this,"Salvataggio non riuscito",android.widget.Toast.LENGTH_SHORT).show();}
            }return;
        }
        if (requestCode == SPEECH_INPUT_REQUEST) {
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> candidates = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (candidates != null && !candidates.isEmpty() && candidates.get(0) != null && !candidates.get(0).trim().isEmpty()) {
                    emitSpeechResult(candidates.get(0), null, false);
                } else {
                    emitSpeechResult(null, "Nessuna parola riconosciuta. Riprova.", false);
                }
            } else {
                emitSpeechResult(null, null, true);
            }
            return;
        }
        if (requestCode != FILE_CHOOSER_REQUEST) return;
        ValueCallback<Uri[]> callback = fileChooserCallback;
        fileChooserCallback = null;
        if (callback == null) return;
        Uri[] uris = null;
        if (resultCode == RESULT_OK && data != null) {
            if (data.getClipData() != null) {
                int count = data.getClipData().getItemCount();
                uris = new Uri[count];
                for (int i = 0; i < count; i++) uris[i] = data.getClipData().getItemAt(i).getUri();
            } else if (data.getData() != null) uris = new Uri[]{data.getData()};
        }
        callback.onReceiveValue(uris);
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        receiveLoginCallback(intent);
        receiveCalendarCallback(intent);
        receiveHealthCallback(intent);
        receiveHealthSync(intent);
        receiveHealthSteps(intent);
        receiveHealthSleep(intent);
        receiveHealthVitals(intent);
        receiveHealthHome(intent);
        receiveNotificationTap(intent);
    }
    @Override protected void onPause() {
        if (visibleForCalls.get() == this) visibleForCalls.clear();
        coachForeground=false;
        // Keep a pending Android permission dialog alive; the callback validates the foreground origin before granting.
        stopConversationRecognition();
        if(web!=null&&web.getUrl()!=null&&trustedUrl(web.getUrl()))web.evaluateJavascript("window.dispatchEvent(new Event('runnerpulse:conversation-stopped'));",null);
        keepGpsScreen(false);
        if(web!=null&&web.getUrl()!=null&&trustedUrl(web.getUrl()))web.evaluateJavascript("window.dispatchEvent(new Event('runnerpulse:phone-gps-background'));",null);
        stopCoachTts();
        // Mark only pauses caused while a Health Connect request is active.
        if (healthQueue.current() != null) healthActivityInBackground = true;
        if (appUpdateCheck != null) appUpdateCheck.pause();
        if (playUpdateCheck != null) playUpdateCheck.pause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        visibleForCalls = new java.lang.ref.WeakReference<>(this);
        coachForeground=true;
        completePhoneGpsPermission();
        if(refreshTtsOnResume){refreshTtsOnResume=false;coachTtsReady=false;if(coachTts!=null)coachTts.shutdown();initCoachTts();}
        if (appUpdateCheck != null) appUpdateCheck.resume();
        if (playUpdateCheck != null) playUpdateCheck.resume();
        receiveLoginCallback(getIntent());
        receiveCalendarCallback(getIntent());
        receiveHealthCallback(getIntent());
        receiveHealthSync(getIntent());
        receiveHealthSteps(getIntent());
        receiveHealthSleep(getIntent());
        receiveHealthVitals(getIntent());
        receiveHealthHome(getIntent());
        receiveNotificationTap(getIntent());
        if (healthActivityInBackground) {
            healthActivityInBackground = false;
            // Android may bring the WebView back without a callback when the
            // transparent native activity is dismissed. Recover the queue only
            // when this WebView is actually foreground and no result arrived.
            final String awaiting = healthQueue.current();
            if (awaiting != null) handler.postDelayed(() -> {
                if (!awaiting.equals(healthQueue.current()) || !hasWindowFocus()) return;
                android.util.Log.w("RunnerPulseHealth", "Lettura interrotta prima del risultato: " + awaiting);
                if ("sync".equals(awaiting) && web != null) {
                    web.evaluateJavascript("window.dispatchEvent(new CustomEvent('runnerpulse:health-sync',{detail:{error:'Lettura interrotta. Riprova dal Profilo.'}}))", null);
                }
                NativeHealthNonceRegistry.get().revoke(awaiting);
                String next = healthQueue.abort(awaiting);
                if (next != null) handler.postDelayed(() -> launchNativeHealth(next), 350L);
            }, 1500L);
        }
    }
    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) completePhoneGpsPermission();
        if (hasFocus && appUpdateCheck != null) appUpdateCheck.focus();
        if (hasFocus && playUpdateCheck != null) playUpdateCheck.focus();
    }
    private void receiveNotificationTap(Intent intent) {
        if (web == null || intent == null || !intent.hasExtra("runnerpulse_notification_path")) return;
        String path = NativeBridgeSecurity.canonicalNotificationPath(
                intent.getStringExtra("runnerpulse_notification_path"));
        intent.removeExtra("runnerpulse_notification_path");
        if (path == null) return;
        // When an Answer arrives during a cold load, keep the current page
        // navigation intact and send it straight to the WebRTC call handler
        // as soon as the app DOM is ready. Never perform a second cold load.
        if(!startupComplete&&validIncomingCallPath(
                new Intent().putExtra("runnerpulse_notification_path",path))!=null){
            pendingNativeCallPath=path;
            return;
        }
        boolean updateDownload = intent.getBooleanExtra("runnerpulse_update_download", false);
        intent.removeExtra("runnerpulse_update_download");
        if (BuildConfig.PLAY_DISTRIBUTION && path != null && (path.contains("appUpdate=") || path.contains("appUpdateTest=") || path.startsWith(UpdatePolicy.DOWNLOAD_PATH))) return;
        if ("/index.html?appUpdate=1".equals(path) && appUpdateCheck != null) {
            appUpdateCheck.requestNow(updateDownload);
            return;
        }
        if (path != null && path.startsWith("/") && !path.startsWith("//")) {
            // Call notifications identify an invitation, not an authorization:
            // the authenticated Community API always verifies the active ring.
            try {
                Uri callUrl=Uri.parse("https://runner-pulse-web.onrender.com"+path);
                if ("/index.html".equals(callUrl.getPath()) &&
                    "1".equals(callUrl.getQueryParameter("community"))) {
                    String callId=callUrl.getQueryParameter("callId");
                    if(callId==null)callId=callUrl.getQueryParameter("groupCallId");
                    if(callId!=null&&callId.matches("[a-f0-9]{64}")){
                        android.app.NotificationManager manager=getSystemService(android.app.NotificationManager.class);
                        if(manager!=null)manager.cancel(callId.hashCode());
                    }
                }
            }catch(RuntimeException ignored){}
            final String nextUrl=activeHome.substring(0,activeHome.length()-1)+path;
            // Keep the existing WebRTC/microphone state alive when the user
            // answers from the full-screen Android incoming-call Activity.
            // If the web page is not ready, fall back to the original deep link.
            Uri link=Uri.parse("https://runner-pulse-web.onrender.com"+path);
            String groupId=link.getQueryParameter("group"),groupCallId=link.getQueryParameter("groupCallId");
            String groupAction=link.getQueryParameter("groupCallAction");
            if(groupId!=null&&groupId.matches("[a-f0-9]{64}")&&
                    groupCallId!=null&&groupCallId.matches("[a-f0-9]{64}")&&
                    startupComplete&&web.getUrl()!=null&&trustedUrl(web.getUrl())){
                final String action="answer".equals(groupAction)?"answer":"show";
                final String javascript="Boolean(window.rpCommunityReceiveGroupCallIntent && window.rpCommunityReceiveGroupCallIntent("+
                    JSONObject.quote(groupId)+","+JSONObject.quote(groupCallId)+","+JSONObject.quote(action)+"))";
                web.post(()->{
                    if(web==null)return;
                    web.evaluateJavascript(javascript,result->{
                        if(!"true".equals(result)&&web!=null)web.loadUrl(nextUrl);
                    });
                });
            } else {
            String callId=link.getQueryParameter("callId");
            if(callId!=null&&callId.matches("[a-f0-9]{64}")&&startupComplete&&
                    web.getUrl()!=null&&trustedUrl(web.getUrl())){
                String requested=link.getQueryParameter("callAction");
                final String action="answer".equals(requested)||"decline".equals(requested)?requested:"show";
                final String javascript="Boolean(window.rpCommunityReceiveCallIntent && window.rpCommunityReceiveCallIntent("+
                    JSONObject.quote(callId)+","+JSONObject.quote(action)+"))";
                web.post(()->{
                    if(web==null)return;
                    web.evaluateJavascript(javascript,result->{
                        if(!"true".equals(result)&&web!=null)web.loadUrl(nextUrl);
                    });
                });
            }else web.loadUrl(nextUrl);
            }
        }
    }
    /**
     * Consumes a Health result only when it answers the currently pending
     * request, carries that request's one-use nonce, and the WebView is on a
     * trusted Runner Pulse origin. The returned payload is re-serialized JSON,
     * never the raw Intent extra.
     */
    private String acceptHealthPayload(Intent intent, String extra, String resultType) {
        if (web == null || intent == null || !intent.hasExtra(extra)) return null;
        String payload = intent.getStringExtra(extra);
        String nonce = intent.getStringExtra(NativeHealthNonceRegistry.EXTRA_NONCE);
        intent.removeExtra(extra);
        intent.removeExtra(NativeHealthNonceRegistry.EXTRA_NONCE);
        String active = healthQueue.current();
        if (active == null || web.getUrl() == null || !trustedUrl(web.getUrl())) return null;
        boolean expected = active.equals(resultType)
                || ("home-samsung".equals(active) && "home".equals(resultType))
                || ("permission".equals(resultType) && ("status".equals(active)
                    || "authorize".equals(active) || "revoke".equals(active)
                    || "revoke-auto".equals(active)));
        if (!expected) return null;
        if (!NativeHealthNonceRegistry.get().consume(active, nonce)) return null;
        String canonical = NativeBridgeSecurity.canonicalHealthPayload(payload);
        if (canonical == null) finishNativeHealth(resultType);
        return canonical;
    }

    private boolean acceptHealthPermission(Intent intent) {
        if (web == null || intent == null || !intent.hasExtra("healthconnect_result")) return false;
        String result = intent.getStringExtra("healthconnect_result");
        String nonce = intent.getStringExtra(NativeHealthNonceRegistry.EXTRA_NONCE);
        intent.removeExtra("healthconnect_result");
        intent.removeExtra(NativeHealthNonceRegistry.EXTRA_NONCE);
        String active = healthQueue.current();
        if (active == null || web.getUrl() == null || !trustedUrl(web.getUrl())) return false;
        if (!("status".equals(active) || "authorize".equals(active)
                || "revoke".equals(active) || "revoke-auto".equals(active))) return false;
        if (!NativeHealthNonceRegistry.get().consume(active, nonce)) return false;
        if (result == null || !result.matches("authorized|partial|denied|error|unavailable")) {
            finishNativeHealth("permission");
            return false;
        }
        String js = "window.dispatchEvent(new CustomEvent('runnerpulse:health-permission-status',{detail:{status:"
            + JSONObject.quote(result) + "}}))";
        web.post(() -> {
            if (web != null && web.getUrl() != null && trustedUrl(web.getUrl())) {
                web.evaluateJavascript(js, null);
            }
        });
        return true;
    }

    private void emitHealthPayload(String event, String canonicalPayload) {
        String js = "window.dispatchEvent(new CustomEvent(" + JSONObject.quote(event)
                + ",{detail:" + canonicalPayload + "}))";
        web.post(() -> {
            if (web != null && web.getUrl() != null && trustedUrl(web.getUrl())) {
                web.evaluateJavascript(js, null);
            }
        });
    }

    private void receiveHealthCallback(Intent intent) {
        if (acceptHealthPermission(intent)) finishNativeHealth("permission");
    }

    private void receiveHealthSteps(Intent intent) {
        if (web == null || intent == null || !intent.hasExtra("healthconnect_steps")) return;
        String payload = acceptHealthPayload(intent, "healthconnect_steps", "steps");
        if (payload == null) return;
        emitHealthPayload("runnerpulse:health-steps", payload);
        finishNativeHealth("steps");
    }

    private void receiveHealthHome(Intent intent) {
        if (web == null || intent == null || !intent.hasExtra("healthconnect_home")) return;
        String payload = acceptHealthPayload(intent, "healthconnect_home", "home");
        if (payload == null) return;
        try {
            JSONObject parts = new JSONObject(payload);
            StringBuilder js = new StringBuilder();
            for (String part : new String[]{"steps", "sleep", "vitals"}) {
                JSONObject data = parts.optJSONObject(part);
                if (data == null) continue;
                String event = part.equals("steps") ? "runnerpulse:health-steps"
                        : part.equals("sleep") ? "runnerpulse:health-sleep"
                        : "runnerpulse:health-vitals";
                js.append("window.dispatchEvent(new CustomEvent(")
                        .append(JSONObject.quote(event)).append(",{detail:")
                        .append(data.toString()).append("}));");
            }
            if (js.length() > 0) {
                final String script = js.toString();
                web.post(() -> {
                    if (web != null && web.getUrl() != null && trustedUrl(web.getUrl())) {
                        web.evaluateJavascript(script, null);
                    }
                });
            }
        } catch (Exception ignored) {
            // acceptHealthPayload already proved this is a JSON object; a
            // malformed nested part simply produces no event.
        }
        finishNativeHealth("home");
    }

    private void receiveHealthSleep(Intent intent) {
        emitNativeResult(intent, "healthconnect_sleep", "runnerpulse:health-sleep", "sleep");
    }

    private void receiveHealthVitals(Intent intent) {
        emitNativeResult(intent, "healthconnect_vitals", "runnerpulse:health-vitals", "vitals");
    }

    private void emitNativeResult(Intent intent, String extra, String event, String resultType) {
        if (web == null || intent == null || !intent.hasExtra(extra)) return;
        String payload = acceptHealthPayload(intent, extra, resultType);
        if (payload == null) return;
        emitHealthPayload(event, payload);
        finishNativeHealth(resultType);
    }

    private void receiveHealthSync(Intent intent) {
        if (web == null || intent == null || !intent.hasExtra("healthconnect_sync")) return;
        String payload = acceptHealthPayload(intent, "healthconnect_sync", "sync");
        if (payload == null) return;
        emitHealthPayload("runnerpulse:health-sync", payload);
        finishNativeHealth("sync");
    }

    private void receiveCalendarCallback(Intent intent) {
        if (web == null || intent == null || intent.getData() == null) return;
        Uri uri=intent.getData();
        if (!"runnerpulsecalendar".equalsIgnoreCase(uri.getScheme()) ||
            !"callback".equalsIgnoreCase(uri.getHost())) return;
        String result=uri.getQueryParameter("result");
        // Non sono accettati codici OAuth o token nel deep link Android.
        if (result == null || !result.matches("connected|invalid_client|invalid_grant|callback_error|missing_refresh|token_missing|consent_denied|missing_code|expired_state|state_storage|invalid_state")) return;
        pendingCalendarResult=result;
        intent.setData(null);
        deliverCalendarResult();
    }
    private void deliverCalendarResult() {
        if (web==null || pendingCalendarResult==null) return;
        final String value=pendingCalendarResult;
        web.evaluateJavascript("Boolean(window.rpActivatePage && document.getElementById('rp-calendar-status'))", ready -> {
            if (!"true".equals(ready)) return; // onPageFinished consegnerà il risultato quando la pagina è pronta.
            if (!value.equals(pendingCalendarResult)) return;
            pendingCalendarResult=null;
            String js="window.rpActivatePage('plan');window.dispatchEvent(new CustomEvent('runnerpulse:calendar-callback',{detail:{result:"+JSONObject.quote(value)+"}}));";
            web.evaluateJavascript(js,null);
        });
    }
    private void receiveLoginCallback(Intent intent) {
        if (web == null || intent == null || intent.getData() == null) return;
        Uri uri=intent.getData();
        if (!"runnerpulseauth".equalsIgnoreCase(uri.getScheme()) || !"callback".equalsIgnoreCase(uri.getHost())) return;
        String state=uri.getQueryParameter("state"),code=uri.getQueryParameter("code");
        if (state==null || !state.equals(pendingState) || code==null || !code.matches("[A-Za-z0-9_-]{32,128}")) return;
        pendingState=null;
        intent.setData(null);
        String js="window.runnerPulseCompleteNativeLogin("+org.json.JSONObject.quote(state)+","+org.json.JSONObject.quote(code)+")";
        web.post(()->web.evaluateJavascript(js,null));
    }
    private void checkAppReady() {
        if (web == null || startupComplete || startupFailed || startupVisualPending || splash == null) return;
        final int generation = startupGeneration;
        // The Render cold-start page can return HTTP 200: only real app DOM counts.
        web.evaluateJavascript("Boolean(document.getElementById('home') && document.getElementById('rp-login-gate'))", ready -> {
            if (generation != startupGeneration || startupComplete || startupFailed || startupVisualPending || web == null) return;
            if ("true".equals(ready)) {
                // Wait for the real app DOM to be ready to draw, not just for HTTP 200.
                startupVisualPending = true;
                web.postVisualStateCallback(generation, new WebView.VisualStateCallback() {
                    @Override public void onComplete(long requestId) {
                        if (web == null || generation != startupGeneration || startupComplete || startupFailed) return;
                        startupVisualPending = false;
                        startupComplete = true;
                        handler.removeCallbacks(startupRetry);
                        dismissSplash();
                        deliverPendingNativeCall();
                        if (playUpdateCheck != null) playUpdateCheck.focus();
                    }
                });
                return;
            }
            if (++splashChecks < 7) handler.postDelayed(() -> { if (generation == startupGeneration) checkAppReady(); }, 1000L);
            else retryStartup();
        });
    }
    private void showError(String message) { dismissSplash(); progress.setVisibility(View.GONE); error.setText(message); error.setVisibility(View.VISIBLE); }
    @Override protected void onSaveInstanceState(Bundle out) { if(web!=null)web.saveState(out); out.putString("mobileLoginState",pendingState);out.putString("calendarResult",pendingCalendarResult); super.onSaveInstanceState(out); }
    private void navigateBack() {
        if (backPending || isFinishing() || isDestroyed()) return;
        if (web == null || web.getUrl() == null || !trustedUrl(web.getUrl())) {
            moveTaskToBack(true); return;
        }
        backPending = true;
        final WebView current = web;
        // Fallback supports the existing web version while the web patch deploys.
        String js = "(function(){if(typeof window.rpAndroidBack==='function')return window.rpAndroidBack();"
            + "var d=Array.from(document.querySelectorAll('dialog[open]')).pop();"
            + "if(d){if(d.dispatchEvent(new Event('cancel',{cancelable:true}))&&d.open)d.close();return true;}"
            + "var o=document.getElementById('detailOverlay');if(o&&!o.hidden){document.getElementById('closeDetail').click();return true;}"
            + "var p=document.querySelector('main > .page.active');if(p&&p.id!=='home'&&window.rpActivatePage){window.rpActivatePage('home');return true;}return false;})()";
        current.evaluateJavascript(js, result -> {
            backPending = false;
            if (web != current || isFinishing() || isDestroyed()) return;
            if (!"true".equals(result)) moveTaskToBack(true);
        });
    }
    @Override public void onBackPressed() { navigateBack(); }
    @Override protected void onDestroy() { finishCommunityAudio();finishChatMicRequest(false);stopConversationRecognition();finishWeatherLocation(false);stopCoachTts();coachTtsReady=false;if(coachTts!=null){coachTts.shutdown();coachTts=null;} if (appUpdateCheck != null) appUpdateCheck.destroy(); if (playUpdateCheck != null) playUpdateCheck.destroy(); handler.removeCallbacksAndMessages(null); if (fileChooserCallback != null) { fileChooserCallback.onReceiveValue(null); fileChooserCallback = null; } if (web != null) { web.destroy(); web = null; } super.onDestroy(); }
}
