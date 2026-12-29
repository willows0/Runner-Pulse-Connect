package com.runnerpulse.connect;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.app.NotificationManager;

/** Locally dismiss a group call invitation without opening the app or joining a room.
 * The authenticated server determines whether the call is still active.
 */
public final class GroupCallDeclineReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null || !"com.runnerpulse.connect.DECLINE_GROUP_CALL".equals(intent.getAction())) return;
        String id=intent.getStringExtra("rp_call_id");
        if (id==null || !id.matches("[a-f0-9]{64}")) return;
        NotificationManager manager=context.getSystemService(NotificationManager.class);
        if (manager!=null) manager.cancel(id.hashCode());
        IncomingCallActivity.dismissIfShowing(id);
    }
}
