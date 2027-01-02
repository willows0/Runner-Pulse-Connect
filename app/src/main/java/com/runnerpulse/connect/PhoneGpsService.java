package com.runnerpulse.connect;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.location.*;
import android.os.*;
import android.util.AtomicFile;
import androidx.core.content.ContextCompat;
import org.json.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;

/** User-started foreground location service; all state changes on the main looper. */
public final class PhoneGpsService extends Service implements LocationListener {
    private static final String CHANNEL="rp_phone_gps", START="rp.gps.start", FINISH="rp.gps.finish";
    private static final int NOTIFICATION=8244;
    private static Draft active;
    private static String loadedOwner;
    private static Draft loaded;
    private static PhoneGpsService live;
    private LocationManager manager;
    private PowerManager.WakeLock wake;
    private final Handler handler=new Handler(Looper.getMainLooper());
    private Draft recording;
    private long lastCheckpoint, acquiringAt;
    private static final class Draft {
        final String owner,sport,id;
        final PhoneGpsTrack track;
        long date, total, started=-1;
        String phase="paused", status="In pausa.";
        Draft(String owner,String sport,String id){this.owner=owner;this.sport=sport;this.id=id;track=new PhoneGpsTrack("bike".equals(sport));}
        long elapsed(){return total+(started<0?0:Math.max(0,SystemClock.elapsedRealtime()-started));}
        void freeze(){total=elapsed();started=-1;track.gap();}
        JSONObject json() throws JSONException {
            JSONArray pts=new JSONArray();
            for(PhoneGpsTrack.Point p:track.points){
                JSONArray row=new JSONArray().put(p.lat).put(p.lon).put(p.seconds).put(p.meters).put(p.segment).put(p.speed==null?JSONObject.NULL:p.speed);
                if(track.bike)row.put(p.altitude==null?JSONObject.NULL:p.altitude).put(p.accuracy==null?JSONObject.NULL:p.accuracy).put(p.verticalAccuracy==null?JSONObject.NULL:p.verticalAccuracy);
                pts.put(row);
            }
            return new JSONObject().put("id",id).put("sport",sport).put("phase",phase).put("status",status).put("date",date).put("seconds",elapsed()/1000d).put("meters",track.meters).put("speed",track.speed==null?JSONObject.NULL:track.speed).put("points",pts);
        }
    }
    private static Double optionalNumber(JSONArray p,int i){double value=p.optDouble(i,Double.NaN);return Double.isFinite(value)?value:null;}
    static boolean validOwner(String owner){return owner!=null&&owner.matches("runnerPulseActivitiesV1:uid:[A-Za-z0-9._:@-]{1,128}");}
    private static AtomicFile file(Context c,String owner) throws Exception {
        byte[] digest=MessageDigest.getInstance("SHA-256").digest(owner.getBytes(StandardCharsets.UTF_8));
        StringBuilder s=new StringBuilder();for(byte b:digest)s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));
        return new AtomicFile(new File(c.getNoBackupFilesDir(),"rp-gps-"+s+".json"));
    }
    private static void checkpoint(Context c,Draft d){
        if(d==null)return;AtomicFile f=null;FileOutputStream stream=null;
        try{f=file(c,d.owner);stream=f.startWrite();stream.write(d.json().toString().getBytes(StandardCharsets.UTF_8));f.finishWrite(stream);}
        catch(Exception e){if(f!=null&&stream!=null)f.failWrite(stream);d.status="Memoria non disponibile: salva appena possibile.";}
    }
    private static Draft get(Context c,String owner){
        if(!validOwner(owner))return null;
        if(active!=null&&owner.equals(active.owner))return active;
        if(owner.equals(loadedOwner))return loaded;
        loadedOwner=owner;loaded=null;
        try{
            AtomicFile f=file(c,owner);if(!f.getBaseFile().exists())return null;
            JSONObject o=new JSONObject(new String(f.readFully(),StandardCharsets.UTF_8));
            Draft d=new Draft(owner,o.getString("sport"),o.getString("id"));
            d.date=o.optLong("date");d.total=Math.max(0,Math.round(o.optDouble("seconds",0)*1000));
            JSONArray arr=o.getJSONArray("points");if(arr.length()>PhoneGpsTrack.LIMIT)return null;
            for(int i=0;i<arr.length();i++){JSONArray p=arr.getJSONArray(i);d.track.points.add(new PhoneGpsTrack.Point(p.getDouble(0),p.getDouble(1),p.getDouble(2),p.getDouble(3),p.getInt(4),p.isNull(5)?null:p.getDouble(5),optionalNumber(p,6),optionalNumber(p,7),optionalNumber(p,8)));}
            if(!d.track.points.isEmpty()){PhoneGpsTrack.Point p=d.track.points.get(d.track.points.size()-1);d.track.meters=p.meters;d.track.segment=p.segment+1;}
            d.phase="finished".equals(o.optString("phase"))?"finished":"paused";
            d.status=d.phase.equals("finished")?"Attività terminata. Salva o scarta.":"Registrazione recuperata. Riprendi o termina.";
            loaded=d;
        }catch(Exception ignored){}
        return loaded;
    }
    static JSONObject command(Context c,String owner,String action,String sport,String id,boolean foreground) throws Exception {
        if("owner".equals(action)){
            if(active!=null&&!active.owner.equals(owner)){if(live!=null)live.end("Cambio account: registrazione terminata.");else finishDraft(c,active,"Cambio account: registrazione terminata.");}
            return new JSONObject();
        }
        if(!validOwner(owner))throw new IllegalArgumentException("Accedi per registrare.");
        Draft d=get(c,owner);
        if("start".equals(action)){
            if(!foreground)throw new IllegalStateException("Apri Runner Pulse per avviare il GPS.");
            if(ContextCompat.checkSelfPermission(c,android.Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED)throw new IllegalStateException("Autorizza la posizione precisa.");
            if(active!=null&&!owner.equals(active.owner))throw new IllegalStateException("Termina la registrazione precedente.");
            if(d!=null&&(!"paused".equals(d.phase)))return d.json();
            if(d==null){d=new Draft(owner,"bike".equals(sport)?"bike":"run",UUID.randomUUID().toString());loadedOwner=owner;loaded=d;}
            d.phase="acquiring";d.status="Ricerca GPS…";active=d;checkpoint(c,d);
            try{ContextCompat.startForegroundService(c,new Intent(c,PhoneGpsService.class).setAction(START).putExtra("id",d.id));}
            catch(Exception e){finishDraft(c,d,"Impossibile avviare il GPS in background.");}
        }else if(d!=null&&"pause".equals(action)&&d==active){if(live!=null)live.pause("In pausa.");else{d.freeze();d.phase="paused";d.status="In pausa.";checkpoint(c,d);active=null;}}
        else if(d!=null&&"finish".equals(action)){if(d==active&&live!=null)live.end("Attività terminata. Salva o scarta.");else finishDraft(c,d,"Attività terminata. Salva o scarta.");}
        else if(d!=null&&("discard".equals(action)||"saved".equals(action))&&d.id.equals(id)){
            if("saved".equals(action)&&!"finished".equals(d.phase))throw new IllegalStateException("Termina prima l’attività.");
            if(d==active&&live!=null)live.end("Attività terminata.");else if(d==active)active=null;
            file(c,owner).delete();if(owner.equals(loadedOwner))loaded=null;return new JSONObject();
        }
        return d==null?new JSONObject():d.json();
    }
    private static void finishDraft(Context c,Draft d,String status){d.freeze();d.phase="finished";d.status=status;checkpoint(c,d);if(d==active)active=null;loadedOwner=d.owner;loaded=d;}
    @Override public void onCreate(){super.onCreate();live=this;manager=(LocationManager)getSystemService(LOCATION_SERVICE);NotificationManager n=getSystemService(NotificationManager.class);n.createNotificationChannel(new NotificationChannel(CHANNEL,"Registrazione GPS",NotificationManager.IMPORTANCE_LOW));}
    private Notification notification(){
        Intent open=new Intent(this,WebViewLauncherActivity.class).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent tap=PendingIntent.getActivity(this,0,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        Intent end=new Intent(this,PhoneGpsService.class).setAction(FINISH).putExtra("id",recording==null?"":recording.id);
        PendingIntent stop=PendingIntent.getService(this,1,end,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,CHANNEL).setSmallIcon(android.R.drawable.ic_menu_mylocation).setContentTitle("Runner Pulse · GPS").setContentText(recording!=null&&"paused".equals(recording.phase)?"Attività in pausa":"Registrazione attività in corso").setContentIntent(tap).setOngoing(true).setOnlyAlertOnce(true).addAction(new Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,"Termina",stop).build()).build();
    }
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(intent==null){stopSelf();return START_NOT_STICKY;}
        if(FINISH.equals(intent.getAction())){if(recording!=null&&recording.id.equals(intent.getStringExtra("id")))end("Attività terminata dalla notifica. Salva o scarta.");else if(recording==null)stopSelf();return START_NOT_STICKY;}
        if(!START.equals(intent.getAction())||active==null||!active.id.equals(intent.getStringExtra("id"))){stopSelf();return START_NOT_STICKY;}
        recording=active;
        try{
            if(Build.VERSION.SDK_INT>=29)startForeground(NOTIFICATION,notification(),android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);else startForeground(NOTIFICATION,notification());
            removeUpdates();
            if(ContextCompat.checkSelfPermission(this,android.Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){pause("Autorizza la posizione precisa e riprova.");return START_NOT_STICKY;}
            if(!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)){pause("Attiva il GPS e riprova.");return START_NOT_STICKY;}
            PowerManager pm=(PowerManager)getSystemService(POWER_SERVICE);wake=pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"RunnerPulse:PhoneGps");wake.setReferenceCounted(false);wake.acquire(PhoneGpsTrack.MAX_ACTIVE_MS+60000);
            acquiringAt=SystemClock.elapsedRealtime();lastCheckpoint=acquiringAt;
            try{manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,1000L,0f,this,Looper.getMainLooper());}
            catch(SecurityException e){pause("Permesso GPS non disponibile. Autorizza la posizione precisa e riprova.");return START_NOT_STICKY;}
            handler.postDelayed(tick,1000);
        }catch(Exception e){end("GPS non disponibile. Controlla le autorizzazioni.");}
        return START_NOT_STICKY;
    }
    private final Runnable tick=new Runnable(){public void run(){
        if(recording==null||recording!=active)return;long now=SystemClock.elapsedRealtime();
        if(ContextCompat.checkSelfPermission(PhoneGpsService.this,android.Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED){end("Permesso GPS revocato.");return;}
        if("acquiring".equals(recording.phase)&&now-acquiringAt>30000){pause("Segnale GPS assente. Riprendi all’aperto.");return;}
        if(recording.elapsed()>=PhoneGpsTrack.MAX_ACTIVE_MS){end("Limite di 8 ore raggiunto. Salva l’attività.");return;}
        if("running".equals(recording.phase)&&recording.track.lastFix>=0&&now-recording.track.lastFix>35000)recording.status="Segnale GPS debole.";
        if(now-lastCheckpoint>=15000){checkpoint(PhoneGpsService.this,recording);lastCheckpoint=now;}
        handler.postDelayed(this,1000);
    }};
    @Override public void onLocationChanged(Location l){
        Draft d=recording;if(d==null||d!=active||!("running".equals(d.phase)||"acquiring".equals(d.phase)))return;
        long now=SystemClock.elapsedRealtime(),fix=l.getElapsedRealtimeNanos()/1000000;
        String result=d.track.add(l.getLatitude(),l.getLongitude(),l.hasAccuracy()?l.getAccuracy():Double.NaN,fix,now,d.elapsed()/1000d,l.hasAltitude()?l.getAltitude():null,l.hasVerticalAccuracy()?(double)l.getVerticalAccuracyMeters():null);
        if("full".equals(result)){end("Limite dei punti raggiunto. Salva l’attività.");return;}
        if("acquiring".equals(d.phase)&&"ok".equals(result)){d.started=now;if(d.date==0)d.date=System.currentTimeMillis();d.phase="running";checkpoint(this,d);}
        if("ok".equals(result)||"still".equals(result))d.status="GPS attivo · anche a schermo spento";else if("weak".equals(result))d.status="Segnale GPS debole.";
    }
    @Override public void onProviderDisabled(String provider){pause("GPS disattivato. Riprendi dopo averlo attivato.");}
    @Override public void onProviderEnabled(String provider){}
    @Override public void onStatusChanged(String provider,int status,Bundle extras){}
    private void removeUpdates(){handler.removeCallbacks(tick);try{if(manager!=null)manager.removeUpdates(this);}catch(Exception ignored){}if(wake!=null){if(wake.isHeld())wake.release();wake=null;}}
    private void pause(String status){if(recording==null)return;removeUpdates();recording.freeze();recording.phase="paused";recording.status=status;checkpoint(this,recording);NotificationManager n=getSystemService(NotificationManager.class);if(n!=null&&(Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(this,android.Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED))n.notify(NOTIFICATION,notification());}
    private void end(String status){removeUpdates();if(recording!=null)finishDraft(this,recording,status);recording=null;stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public void onDestroy(){removeUpdates();if(recording!=null&&recording==active){finishDraft(this,recording,"Registrazione interrotta. Salva i dati disponibili.");}recording=null;if(live==this)live=null;super.onDestroy();}
    @Override public IBinder onBind(Intent i){return null;}
}
