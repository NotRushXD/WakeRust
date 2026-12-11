package com.rust.assistant;

import android.content.Intent;
import android.os.Bundle;
import androidx.annotation.NonNull;
import io.flutter.embedding.android.FlutterActivity;
import io.flutter.embedding.engine.FlutterEngine;
import io.flutter.plugin.common.EventChannel;
import io.flutter.plugin.common.MethodChannel;

public class MainActivity extends FlutterActivity {
    private static final String METHOD_CHANNEL = "com.rust.assistant/native";
    private static final String EVENT_CHANNEL = "com.rust.assistant/events";

    private RustNativeBridge bridge;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        RustChannels.ensure(this);
        RustBackgroundService.startIfEnabled(this);
        AssistantService.startIfEnabled(this);
        RustBriefing.restore(this);
        RustGmail.restore(this);
    }

    @Override
    public void configureFlutterEngine(@NonNull FlutterEngine flutterEngine) {
        super.configureFlutterEngine(flutterEngine);
        bridge = new RustNativeBridge(this);

        new MethodChannel(flutterEngine.getDartExecutor().getBinaryMessenger(), METHOD_CHANNEL)
            .setMethodCallHandler(bridge);

        new EventChannel(flutterEngine.getDartExecutor().getBinaryMessenger(), EVENT_CHANNEL)
            .setStreamHandler(new EventChannel.StreamHandler() {
                @Override
                public void onListen(Object arguments, EventChannel.EventSink events) {
                    RustNativeBridge.setEventSink(events);
                    handleLaunchIntent(getIntent());
                }

                @Override
                public void onCancel(Object arguments) {
                    RustNativeBridge.setEventSink(null);
                }
            });
    }

    @Override
    protected void onNewIntent(@NonNull Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleLaunchIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        AssistantService.setAppForeground(true);
    }

    @Override
    protected void onPause() {
        super.onPause();
        AssistantService.setAppForeground(false);
    }

    private void handleLaunchIntent(Intent intent) {
        if (intent == null) return;
        String briefingText = intent.getStringExtra(RustBriefing.EXTRA_TEXT);
        if (briefingText != null && !briefingText.isEmpty()) {
            intent.removeExtra(RustBriefing.EXTRA_TEXT);
            RustNativeBridge.emitEvent("briefing_opened", briefingText);
        }
        if (intent.getBooleanExtra(RustGmail.EXTRA_OPEN, false)) {
            String alertId = intent.getStringExtra(RustGmail.EXTRA_ALERT_ID);
            intent.removeExtra(RustGmail.EXTRA_OPEN);
            intent.removeExtra(RustGmail.EXTRA_ALERT_ID);
            RustNativeBridge.emitEvent("gmail_opened", alertId != null ? alertId : "");
        }
        String summary = intent.getStringExtra("rust_save_summary");
        if (summary != null) {
            intent.removeExtra("rust_save_summary");
            android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(intent.getIntExtra("rust_notif_id", 0));
            RustNativeBridge.emitEvent("save_summary", summary);
        }
        String callWho = intent.getStringExtra("rust_call_alert_who");
        if (callWho != null && !callWho.isEmpty()) {
            String kind = intent.getStringExtra("rust_call_alert_kind");
            String num = intent.getStringExtra("rust_call_alert_number");
            intent.removeExtra("rust_call_alert_who");
            RustNativeBridge.emitEvent("call_alert", "{\"kind\":\"" + escape(kind)
                + "\",\"who\":\"" + escape(callWho) + "\",\"number\":\"" + escape(num) + "\"}");
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 9010) {
            // Re-initialize background service now that READ_PHONE_STATE / POST_NOTIFICATIONS may be granted
            RustBackgroundService.startIfEnabled(this);
            RustNativeBridge.emitEvent("permissions_updated", "true");
        }
    }

    private String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
