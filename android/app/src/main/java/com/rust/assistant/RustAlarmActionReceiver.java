package com.rust.assistant;

import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Dismisses a Rust alarm/reminder notification and stops loud ringtone + TTS immediately. */
public class RustAlarmActionReceiver extends BroadcastReceiver {
    public static final String ACTION_DISMISS = "com.rust.assistant.ACTION_DISMISS_ALARM";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_DISMISS.equals(intent.getAction())) return;
        RustAlarmReceiver.stopActiveRingtone();
        int id = intent.getIntExtra(RustAlarmReceiver.EXTRA_ID, -1);
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && id != -1) {
            nm.cancel(id);
        }
    }
}
