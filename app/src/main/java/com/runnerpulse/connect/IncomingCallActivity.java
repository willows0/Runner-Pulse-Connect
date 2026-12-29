package com.runnerpulse.connect;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.lang.ref.WeakReference;

/** Lock-screen presentation for an actual incoming Community call notification.
 * Actions open the authenticated Community flow; this screen never accepts
 * a call without server-side validation and never captures the microphone.
 */
public final class IncomingCallActivity extends Activity {
    private static WeakReference<IncomingCallActivity> visible = new WeakReference<>(null);
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String callId = "";
    private String caller = "Un amico";
    private String groupId = "";
    private String invitedBy = "";
    private boolean videoCall=false;
    private final Runnable expire = () -> finish();

    public static void dismissIfShowing(String id) {
        IncomingCallActivity activity = visible.get();
        if (activity != null && id != null && id.equals(activity.callId)) {
            activity.runOnUiThread(() -> {
                activity.cancelNotification();
                activity.finish();
            });
        }
    }

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }
    private GradientDrawable circle(int color) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(999));
        return bg;
    }
    private TextView label(String text, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER);
        if (bold) view.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return view;
    }
    private void cancelNotification() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        if (manager != null) manager.cancel(callId.hashCode());
    }
    private void action(String value) {
        if (!callId.matches("[a-f0-9]{64}")) { finish(); return; }
        cancelNotification();
        if (!groupId.isEmpty() && "decline".equals(value)) { finish(); return; }
        Intent open = groupId.isEmpty()
            ? RunnerPulseMessagingService.callIntent(this, callId, value)
            : RunnerPulseMessagingService.groupCallIntent(this, callId, groupId, value);
        startActivity(open);
        finish();
    }
    private LinearLayout actionButton(String caption, boolean accept) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(Gravity.CENTER);
        wrap.setPadding(dp(6),dp(2),dp(6),dp(4));
        ImageView icon = new ImageView(this);
        icon.setImageResource(accept ? R.drawable.rp_call_answer : R.drawable.rp_call_decline);
        icon.setBackground(circle(accept ? 0xff16b966 : 0xffe33c4a));
        icon.setPadding(dp(19),dp(19),dp(19),dp(19));
        wrap.addView(icon, new LinearLayout.LayoutParams(dp(76),dp(76)));
        TextView name = label(caption, 15, Color.WHITE, true);
        LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(-1, dp(36));
        title.topMargin=dp(7);
        wrap.addView(name,title);
        wrap.setContentDescription(caption + " alla chiamata di " + caller);
        wrap.setFocusable(true);
        wrap.setOnClickListener(v -> action(accept ? "answer" : "decline"));
        return wrap;
    }
    private void render() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(24),dp(28),dp(24),dp(32));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xff22425d,0xff15283b,0xff0a1626});
        root.setBackground(bg);
        setContentView(root);

        LinearLayout brand = new LinearLayout(this);
        brand.setGravity(Gravity.CENTER);
        brand.setOrientation(LinearLayout.VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        logo.setContentDescription("Logo Runner Pulse");
        brand.addView(logo, new LinearLayout.LayoutParams(dp(58),dp(58)));
        TextView app = label("RUNNER PULSE", 15, 0xffffa45b, true);
        LinearLayout.LayoutParams brandText=new LinearLayout.LayoutParams(-1,dp(35));
        brand.addView(app,brandText);
        root.addView(brand,new LinearLayout.LayoutParams(-1,0,1));

        LinearLayout center = new LinearLayout(this);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER);
        ImageView portrait = new ImageView(this);
        portrait.setImageResource(R.drawable.rp_call_avatar);
        GradientDrawable avatarBg = circle(0xff365b78);
        avatarBg.setStroke(dp(4),0xffffa45b);
        portrait.setBackground(avatarBg);
        portrait.setPadding(dp(34),dp(34),dp(34),dp(34));
        portrait.setContentDescription("Avatar chiamante");
        center.addView(portrait,new LinearLayout.LayoutParams(dp(176),dp(176)));
        TextView name=label(caller,28,Color.WHITE,true);
        LinearLayout.LayoutParams nameLayout=new LinearLayout.LayoutParams(-1,-2);
        nameLayout.topMargin=dp(24);
        center.addView(name,nameLayout);
        String state=groupId.isEmpty()
            ? (videoCall?"Videochiamata in arrivo…":"Chiamata vocale in arrivo…")
            : (videoCall?"Videochiamata di gruppo in arrivo…":"Chiamata vocale di gruppo in arrivo…");
        if(!groupId.isEmpty()&&!invitedBy.isEmpty())state+="\\nInvito da "+invitedBy;
        TextView status=label(state,16,0xffcbd9e5,false);
        LinearLayout.LayoutParams statusLayout=new LinearLayout.LayoutParams(-1,dp(52));
        center.addView(status,statusLayout);
        root.addView(center,new LinearLayout.LayoutParams(-1,0,2));

        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.addView(actionButton("Rifiuta",false),new LinearLayout.LayoutParams(0,-2,1));
        actions.addView(actionButton("Rispondi",true),new LinearLayout.LayoutParams(0,-2,1));
        root.addView(actions,new LinearLayout.LayoutParams(-1,0,1));
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (android.os.Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_FULLSCREEN);
        // FCM only supplies an invitation ID; actual caller and consent are
        // checked again by the authenticated Community API before connecting.
        callId=getIntent().getStringExtra("rp_call_id");
        if (callId == null || !callId.matches("[a-f0-9]{64}")) { finish(); return; }
        videoCall="video".equals(getIntent().getStringExtra("rp_call_kind"));
        String suppliedGroup=getIntent().getStringExtra("rp_group_id");
        if(suppliedGroup!=null&&!suppliedGroup.isEmpty()){
            if(!suppliedGroup.matches("[a-f0-9]{64}")){finish();return;}
            groupId=suppliedGroup;
            String groupName=getIntent().getStringExtra("rp_group_name");
            if(groupName!=null&&!groupName.trim().isEmpty())caller=groupName.trim();
            String by=getIntent().getStringExtra("rp_caller_name");
            if(by!=null)invitedBy=by.replaceAll("[\\\\r\\\\n\\\\t]"," ").trim();
        }
        String supplied=groupId.isEmpty()?getIntent().getStringExtra("rp_caller_name"):null;
        if (supplied != null && !supplied.trim().isEmpty()) caller=supplied.replaceAll("[\\r\\n\\t]", " ").trim();
        if (caller.length()>55) caller=caller.substring(0,55);
        visible=new WeakReference<>(this);
        render();
        final long expiresAt=getIntent().getLongExtra("rp_call_expires_at",0L);
        if(expiresAt>0L&&expiresAt<=System.currentTimeMillis()){
            cancelNotification();finish();return;
        }
        final long remaining=expiresAt>0L?
            Math.max(1000L,Math.min(31000L,expiresAt-System.currentTimeMillis()+1000L)):31000L;
        handler.postDelayed(expire,remaining);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(expire);
        if (visible.get()==this) visible.clear();
        super.onDestroy();
    }
}
