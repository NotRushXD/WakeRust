package com.rust.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Restores exact alarms and restarts RustBackgroundService after device reboot or app update. */
public class RustBootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            RustBackgroundService.rescheduleAllAlarms(context);
            RustBackgroundService.startIfEnabled(context);
            AssistantService.startIfEnabledFromBoot(context);
            RustBriefing.restore(context);
            RustGmail.restore(context);
        }
    }
}
