package com.runnerpulse.connect;

import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.net.Uri;
import android.content.pm.PackageManager;
import android.os.Build;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import androidx.core.app.Person;
import androidx.core.app.NotificationCompat;
import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import java.util.Map;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

public final class RunnerPulseMessagingService extends FirebaseMessagingService {
    static final String CHANNEL = "runnerpulse_coach";
    static final String CALL_CHANNEL = "runnerpulse_voice_calls_v1";
    static void createChannel(android.content.Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(CHANNEL, "Notifiche Coach", NotificationManager.IMPORTANCE_DEFAULT);
            channel.setDescription("Resoconti e analisi del Coach Runner Pulse");
            context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
    // Incoming calls have their own high-priority notification channel. It
    // uses an ordinary call-style notification; no restricted full-screen or
    // background microphone permissions are needed.
    static void createCallChannel(android.content.Context context) {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel=new NotificationChannel(CALL_CHANNEL,
                "Chiamate Runner Pulse",NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("Chiamate vocali e video in arrivo da amici e gruppi Runner Pulse");
            channel.enableVibration(true);
            channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE),
                new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build());
            context.getSystemService(NotificationManager.class).createNotificationChannel(channel);
        }
    }
    // The full-screen screen and notification actions share one authenticated
    // entry point. The opaque ID never authorizes a call by itself.
    static Intent callIntent(android.content.Context context,String id,String action) {
        String path="/index.html?community=1&social=chat&callId="+id+
            ("answer".equals(action)?"&callAction=answer":"decline".equals(action)?"&callAction=decline":"");
        Intent intent=new Intent(context,WebViewLauncherActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("runnerpulse://call/"+id+"/"+action));
        intent.putExtra("runnerpulse_notification_path",path);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }
    // Group call actions open the exact authenticated group room. The group ID
    // and call ID are hints only: the API verifies active membership and call ID.
    static Intent groupCallIntent(android.content.Context context,String id,String group,String action) {
        String path="/index.html?community=1&social=groups&group="+group+"&groupCallId="+id+
            ("answer".equals(action)?"&groupCallAction=answer":"");
        Intent intent=new Intent(context,WebViewLauncherActivity.class);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setData(Uri.parse("runnerpulse://group-call/"+id+"/"+action));
        intent.putExtra("runnerpulse_notification_path",path);
        intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return intent;
    }
    private PendingIntent groupCallIntent(String id,String group,String action) {
        return PendingIntent.getActivity(this,(id+":"+group+":"+action).hashCode(),
            groupCallIntent(this,id,group,action),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private PendingIntent groupCallDeclineIntent(String id) {
        Intent dismiss=new Intent(this,GroupCallDeclineReceiver.class);
        dismiss.setAction("com.runnerpulse.connect.DECLINE_GROUP_CALL");
        dismiss.setData(Uri.parse("runnerpulse://group-call-decline/"+id));
        dismiss.putExtra("rp_call_id",id);
        return PendingIntent.getBroadcast(this,(id+":decline").hashCode(),dismiss,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    private PendingIntent callIntent(String id,String action) {
        return PendingIntent.getActivity(this,(id+":"+action).hashCode(),callIntent(this,id,action),
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
    }
    // Called on FirebaseMessagingService's background delivery thread AFTER the
    // notification was posted. The 256-bit capability can only set the server's
    // ringingAt field for this one call; it never answers or reads messages.
    private Boolean acknowledgeNativeRinging(String id,String capability,long expiresAt){
        if(!id.matches("[a-f0-9]{64}")||capability==null||!capability.matches("[a-f0-9]{64}"))return null;
        if(expiresAt<=0||expiresAt<=System.currentTimeMillis())return Boolean.FALSE;
        final String[] hosts={
            "https://runner-pulse-avvio-production.up.railway.app",
            "https://runner-pulse-web.onrender.com"
        };
        for(String host:hosts){
            if(System.currentTimeMillis()>=expiresAt)return Boolean.FALSE;
            HttpURLConnection connection=null;
            try{
                JSONObject payload=new JSONObject();
                payload.put("callId",id);
                payload.put("ringAckToken",capability);
                byte[] body=payload.toString().getBytes(StandardCharsets.UTF_8);
                connection=(HttpURLConnection)new URL(host+"/api/community/native-ring-ack").openConnection();
                connection.setRequestMethod("POST");
                connection.setConnectTimeout(1800);
                connection.setReadTimeout(1800);
                connection.setInstanceFollowRedirects(false);
                connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type","application/json; charset=utf-8");
                connection.setFixedLengthStreamingMode(body.length);
                try(java.io.OutputStream stream=connection.getOutputStream()){stream.write(body);}
                if(connection.getResponseCode()==200){
                    try(java.io.InputStream input=connection.getInputStream()){
                        java.io.ByteArrayOutputStream buffer=new java.io.ByteArrayOutputStream();
                        byte[] chunk=new byte[128];
                        int n;
                        while(buffer.size()<512&&(n=input.read(chunk))!=-1)
                            buffer.write(chunk,0,Math.min(n,512-buffer.size()));
                        JSONObject response=new JSONObject(new String(buffer.toByteArray(),StandardCharsets.UTF_8));
                        if(response.optBoolean("success",false))return response.optBoolean("acknowledged",false);
                    }
                }
            }catch(Exception ignored){
                // FCM and WebView have independent fallbacks. Never log the
                // one-use capability, caller ID, or device-specific details.
            }finally{if(connection!=null)connection.disconnect();}
        }
        return null;
    }
    private void incomingCall(Map<String,String> data){
        String id=data.getOrDefault("callId","");
        if(!id.matches("[a-f0-9]{64}"))return;
        String caller=data.getOrDefault("callerName","Un amico")
            .replaceAll("[\\r\\n\\t\\p{Cntrl}]"," ").trim();
        if(caller.isEmpty())caller="Un amico";
        if(caller.length()>55)caller=caller.substring(0,55);
        boolean isVideo="video".equals(data.get("callKind"));
        long expiresAt=0L;
        try{expiresAt=Long.parseLong(data.getOrDefault("callExpiresAt","0"));}
        catch(NumberFormatException ignored){}
        if(expiresAt>0L&&expiresAt<=System.currentTimeMillis())return;
        final long remaining=expiresAt>0L?
            Math.max(1000L,Math.min(32000L,expiresAt-System.currentTimeMillis()+1000L)):32000L;
        createCallChannel(this);
        PendingIntent open=callIntent(id,"show"),answer=callIntent(id,"answer"),decline=callIntent(id,"decline");
        Person person=new Person.Builder().setName(caller).build();
        NotificationCompat.Builder call=new NotificationCompat.Builder(this,CALL_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(caller+(isVideo?" ti sta videochiamando":" ti sta chiamando"))
            .setContentText(isVideo?"Videochiamata su Runner Pulse":"Chiamata vocale su Runner Pulse")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setAutoCancel(false)
            .setTimeoutAfter(remaining)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person,decline,answer));
        // Real calls only: Android decides whether to show the lock-screen
        // activity or an expanded heads-up notification. On Android 14+ this
        // also depends on the system's full-screen notification permission.
        Intent screen=new Intent(this,IncomingCallActivity.class);
        screen.setAction("com.runnerpulse.connect.INCOMING_CALL");
        screen.setData(Uri.parse("runnerpulse://incoming/"+id));
        screen.putExtra("rp_call_id",id);
        screen.putExtra("rp_caller_name",caller);
        screen.putExtra("rp_call_kind",isVideo?"video":"audio");
        screen.putExtra("rp_call_expires_at",expiresAt);
        screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent fullScreen=PendingIntent.getActivity(this,(id+":screen").hashCode(),screen,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        call.setFullScreenIntent(fullScreen,true);
        NotificationManager manager=getSystemService(NotificationManager.class);
        if(manager==null||!manager.areNotificationsEnabled())return;
        NotificationChannel channel=manager.getNotificationChannel(CALL_CHANNEL);
        if(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        if(expiresAt>0&&expiresAt<=System.currentTimeMillis())return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED)return;
        manager.notify(id.hashCode(),call.build());
        // Draw the call screen immediately. A network acknowledgement must not
        // delay the visible incoming-call UI on a slow mobile connection.
        WebViewLauncherActivity.showIncomingCallIfForeground(id, caller, isVideo?"video":"audio");
        // The FCM capability only confirms display of an OS invitation; it
        // cannot answer the call or access any personal data.
        Boolean confirmed=acknowledgeNativeRinging(id,data.get("ringAckToken"),expiresAt);
        if(Boolean.FALSE.equals(confirmed)){
            manager.cancel(id.hashCode());
            IncomingCallActivity.dismissIfShowing(id);
        }
    }
    private void incomingGroupCall(Map<String,String> data) {
        String id=data.getOrDefault("callId","");
        String group=data.getOrDefault("groupId","");
        if(!id.matches("[a-f0-9]{64}")||!group.matches("[a-f0-9]{64}"))return;
        long expiresAt;
        try{expiresAt=Long.parseLong(data.getOrDefault("callExpiresAt","0"));}
        catch(NumberFormatException ignored){return;}
        long now=System.currentTimeMillis();
        if(expiresAt<=now||expiresAt>now+65000L)return;
        long remaining=Math.max(1000L,Math.min(31000L,expiresAt-now+1000L));
        boolean video="video".equals(data.get("callKind"));
        String groupName=data.getOrDefault("groupName","Gruppo")
            .replaceAll("[\\r\\n\\t\\p{Cntrl}]"," ").trim();
        if(groupName.isEmpty())groupName="Gruppo";
        if(groupName.length()>55)groupName=groupName.substring(0,55);
        String caller=data.getOrDefault("callerName","Un amico")
            .replaceAll("[\\r\\n\\t\\p{Cntrl}]"," ").trim();
        if(caller.isEmpty())caller="Un amico";
        if(caller.length()>55)caller=caller.substring(0,55);
        createCallChannel(this);
        NotificationManager manager=getSystemService(NotificationManager.class);
        if(manager==null||!manager.areNotificationsEnabled())return;
        NotificationChannel channel=manager.getNotificationChannel(CALL_CHANNEL);
        if(channel!=null&&channel.getImportance()==NotificationManager.IMPORTANCE_NONE)return;
        PendingIntent open=groupCallIntent(id,group,"show");
        PendingIntent answer=groupCallIntent(id,group,"answer");
        PendingIntent decline=groupCallDeclineIntent(id);
        Person person=new Person.Builder().setName(caller).build();
        NotificationCompat.Builder notification=new NotificationCompat.Builder(this,CALL_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(groupName+(video?" · Videochiamata":" · Chiamata vocale"))
            .setContentText(caller+" ti invita a rispondere")
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .setAutoCancel(false)
            .setTimeoutAfter(remaining)
            .setStyle(NotificationCompat.CallStyle.forIncomingCall(person,decline,answer));
        Intent screen=new Intent(this,IncomingCallActivity.class);
        screen.setAction("com.runnerpulse.connect.INCOMING_GROUP_CALL");
        screen.setData(Uri.parse("runnerpulse://incoming-group/"+id));
        screen.putExtra("rp_call_id",id);
        screen.putExtra("rp_group_id",group);
        screen.putExtra("rp_group_name",groupName);
        screen.putExtra("rp_caller_name",caller);
        screen.putExtra("rp_call_kind",video?"video":"audio");
        screen.putExtra("rp_call_expires_at",expiresAt);
        screen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);
        PendingIntent fullScreen=PendingIntent.getActivity(this,(id+":group-screen").hashCode(),screen,
            PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        notification.setFullScreenIntent(fullScreen,true);
        if(expiresAt<=System.currentTimeMillis())return;
        if(Build.VERSION.SDK_INT>=33&&checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=PackageManager.PERMISSION_GRANTED)return;
        manager.notify(id.hashCode(),notification.build());
        WebViewLauncherActivity.showIncomingGroupCallIfForeground(id,group,groupName,caller,video?"video":"audio",expiresAt);
    }
    @Override public void onNewToken(String token) {
        super.onNewToken(token);
        // Never register without authenticated user consent. JS requests token on opt-in.
    }
    @Override public void onMessageReceived(RemoteMessage message) {
        Map<String,String> data = message.getData();
        if (data == null || data.isEmpty()) return;
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != PackageManager.PERMISSION_GRANTED) return;
        if ("community_group_call".equals(data.get("type"))) {
            incomingGroupCall(data);
            return;
        }
        if ("community_call".equals(data.get("type"))) {
            incomingCall(data);
            return;
        }
        if ("community_call_cancel".equals(data.get("type"))) {
            String id=data.getOrDefault("callId","");
            if(id.matches("[a-f0-9]{64}")){
                NotificationManager manager=getSystemService(NotificationManager.class);
                if(manager!=null)manager.cancel(id.hashCode());
                IncomingCallActivity.dismissIfShowing(id);
            }
            return;
        }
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
            if (Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED)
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
        path = NativeBridgeSecurity.canonicalNotificationPath(path);
        if (path == null) path = "/index.html?weeklyCoach=1";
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
        if (Build.VERSION.SDK_INT < 33 || checkSelfPermission("android.permission.POST_NOTIFICATIONS") == PackageManager.PERMISSION_GRANTED)
            getSystemService(NotificationManager.class).notify(data.getOrDefault("tag", "runnerpulse-coach").hashCode(), n.build());
    }
}
