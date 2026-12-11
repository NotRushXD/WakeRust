package com.rust.assistant;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.ContentResolver;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;

/**
 * Creates the notification channels WITH a sound (and a silent low-priority channel for the background service).
 * Android never lets an existing channel change its sound, so these keep the "v2" ids.
 * If the custom sound files (res/raw/rust_notify.wav, rust_alarm.wav) are missing, the phone's default
 * notification / alarm sound is used instead, so a notification is never silent.
 */
public final class RustChannels {
    public static final String REMINDERS = "rust_reminders_v2";
    public static final String ALARMS = "rust_alarm_v2";
    public static final String CALLS = "rust_calls_v2";
    public static final String SERVICE = "rust_service_v1";
    public static final String WAKE = "rust_wake_v1";
    public static final String BRIEFING = "rust_briefing_v1";
    public static final String WEATHER = "rust_weather_alert_v1";
    public static final String EMAIL = "rust_email_v1";
    public static final String EMAIL_URGENT = "rust_email_urgent_v1";

    private RustChannels() {}

    private static Uri soundUri(Context ctx, String rawName, int fallbackType) {
        try {
            int id = ctx.getResources().getIdentifier(rawName, "raw", ctx.getPackageName());
            if (id != 0) {
                return Uri.parse(ContentResolver.SCHEME_ANDROID_RESOURCE + "://" + ctx.getPackageName() + "/raw/" + rawName);
            }
        } catch (Exception ignored) {
        }
        return RingtoneManager.getDefaultUri(fallbackType);
    }

    public static Uri notifySound(Context ctx) {
        return soundUri(ctx, "rust_notify", RingtoneManager.TYPE_NOTIFICATION);
    }

    public static Uri alarmSound(Context ctx) {
        return soundUri(ctx, "rust_alarm", RingtoneManager.TYPE_ALARM);
    }

    public static void ensure(Context ctx) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return;
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;

        AudioAttributes notifyAttrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();
        AudioAttributes alarmAttrs = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build();

        Uri notify = notifySound(ctx);
        Uri alarm = alarmSound(ctx);

        make(nm, REMINDERS, "Rust Reminders", "Reminder alerts with sound", notify, notifyAttrs);
        make(nm, CALLS, "Rust Call Alerts", "Missed and unconnected call alerts with sound", notify, notifyAttrs);
        make(nm, BRIEFING, "Rust Daily Briefing", "Morning weather, calendar and reminders", notify, notifyAttrs);
        make(nm, WEATHER, "Rust Weather Alerts", "Alerts when the weather changes", notify, notifyAttrs);
        make(nm, EMAIL, "Rust Important Email", "Important emails found in your Gmail inbox", notify, notifyAttrs);
        make(nm, EMAIL_URGENT, "Rust Urgent Email", "Urgent emails that need attention now", notify, notifyAttrs);
        make(nm, ALARMS, "Rust Alarms", "Alarm alerts with sound", alarm, alarmAttrs);

        try {
            NotificationChannel wake = new NotificationChannel(WAKE, "Hey Rust", NotificationManager.IMPORTANCE_HIGH);
            wake.setDescription("Lets you tap to open Rust after you say Hey Rust");
            wake.setSound(null, null);
            wake.enableVibration(false);
            wake.setShowBadge(false);
            nm.createNotificationChannel(wake);
        } catch (Exception ignored) {
        }

        try {
            NotificationChannel svc = new NotificationChannel(SERVICE, "Rust Background Core", NotificationManager.IMPORTANCE_LOW);
            svc.setDescription("Keeps Rust alarms and missed-call alerts active when the app is closed");
            svc.setSound(null, null);
            svc.enableVibration(false);
            svc.setShowBadge(false);
            nm.createNotificationChannel(svc);
        } catch (Exception ignored) {
        }
    }

    private static void make(NotificationManager nm, String id, String name, String desc, Uri sound, AudioAttributes attrs) {
        try {
            NotificationChannel ch = new NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH);
            ch.setDescription(desc);
            ch.setSound(sound, attrs);
            ch.enableVibration(true);
            ch.setVibrationPattern(new long[] { 0, 300, 150, 300 });
            ch.enableLights(true);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            nm.createNotificationChannel(ch);
        } catch (Exception ignored) {
        }
    }
}
