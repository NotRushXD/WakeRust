package com.rust.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires the 5 AM briefing and the periodic weather-change check, even when Rust is closed. */
public class RustBriefingReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) return;
        final String action = intent.getAction();
        final Context app = context.getApplicationContext();
        final PendingResult result = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    if (RustBriefing.ACTION_BRIEFING.equals(action)) RustBriefing.onBriefingAlarm(app);
                    else if (RustBriefing.ACTION_WEATHER.equals(action)) RustBriefing.onWeatherAlarm(app);
                } catch (Throwable ignored) {
                } finally {
                    result.finish();
                }
            }
        }).start();
    }
}
