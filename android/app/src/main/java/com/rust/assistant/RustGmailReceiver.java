package com.rust.assistant;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Wakes up every few minutes to look for new important mail, even when Rust is closed. */
public class RustGmailReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (context == null || intent == null || intent.getAction() == null) return;
        if (!RustGmail.ACTION_POLL.equals(intent.getAction())) return;
        final Context app = context.getApplicationContext();
        final PendingResult result = goAsync();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    RustGmail.onPollAlarm(app);
                } catch (Throwable ignored) {
                } finally {
                    result.finish();
                }
            }
        }).start();
    }
}
