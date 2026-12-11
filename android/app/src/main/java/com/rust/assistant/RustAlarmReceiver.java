package com.rust.assistant;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.media.AudioAttributes;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.speech.tts.TextToSpeech;
import androidx.core.app.NotificationCompat;
import java.util.Locale;

/**
 * Fires exact alarms and voice reminders even when the app is closed or screen is off.
 * Rings loudly on the ALARM stream AND speaks the reminder aloud in the active persona's voice.
 */
public class RustAlarmReceiver extends BroadcastReceiver {
    public static final String EXTRA_ID = "rust_alarm_id";
    public static final String EXTRA_TITLE = "rust_alarm_title";
    public static final String EXTRA_KIND = "rust_alarm_kind";
    public static final String PREFS_TTS = "rust_persona_tts_v1";

    private static volatile Ringtone activeRingtone = null;
    private static volatile TextToSpeech activeTts = null;

    public static void stopActiveRingtone() {
        try {
            if (activeRingtone != null && activeRingtone.isPlaying()) {
                activeRingtone.stop();
            }
            activeRingtone = null;
        } catch (Exception ignored) {}
        try {
            if (activeTts != null) {
                activeTts.stop();
                activeTts.shutdown();
                activeTts = null;
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        final Context app = context.getApplicationContext();
        PowerManager.WakeLock wakeLock = null;
        try {
            PowerManager pm = (PowerManager) app.getSystemService(Context.POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rust:alarm_wake");
                wakeLock.acquire(18000L);
            }
        } catch (Exception ignored) {}

        try {
            int id = intent.getIntExtra(EXTRA_ID, (int) (System.currentTimeMillis() % Integer.MAX_VALUE));
            String title = intent.getStringExtra(EXTRA_TITLE);
            if (title == null || title.trim().isEmpty()) title = "Voice Alarm";
            String kind = intent.getStringExtra(EXTRA_KIND);
            boolean isAlarm = true; // All reminders & alarms ring loudly as real alarms per spec

            RustChannels.ensure(app);
            RustBackgroundService.removeStoredAlarm(app, id);

            SharedPreferences ttsPrefs = app.getSharedPreferences(PREFS_TTS, Context.MODE_PRIVATE);
            String personaName = ttsPrefs.getString("persona_name", "Rust");
            String userTitle = ttsPrefs.getString("user_title", "Sir");
            float pitch = ttsPrefs.getFloat("pitch", 0.90f);
            float rate = ttsPrefs.getFloat("rate", 1.00f);
            String langTag = ttsPrefs.getString("lang", "en-IN");

            String spokenText = buildSpokenAlert(userTitle, title, kind);

            // 1. Show high-priority full-screen alarm notification with Dismiss button
            NotificationManager nm = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                    : PendingIntent.FLAG_UPDATE_CURRENT;

                Intent launch = app.getPackageManager().getLaunchIntentForPackage(app.getPackageName());
                if (launch != null) {
                    launch.putExtra("rust_alarm_fired_title", title);
                    launch.putExtra("rust_alarm_fired_spoken", spokenText);
                }
                PendingIntent contentIntent = launch != null
                    ? PendingIntent.getActivity(app, id, launch, piFlags)
                    : null;

                Intent dismissIntent = new Intent(app, RustAlarmActionReceiver.class);
                dismissIntent.setAction(RustAlarmActionReceiver.ACTION_DISMISS);
                dismissIntent.putExtra(EXTRA_ID, id);
                PendingIntent dismissPi = PendingIntent.getBroadcast(app, id + 100000, dismissIntent, piFlags);

                NotificationCompat.Builder builder = new NotificationCompat.Builder(
                    app,
                    isAlarm ? RustChannels.ALARMS : RustChannels.REMINDERS
                )
                    .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                    .setContentTitle(personaName.toUpperCase(Locale.US) + " ALARM")
                    .setContentText(spokenText)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(spokenText))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setDefaults(NotificationCompat.DEFAULT_VIBRATE)
                    .setAutoCancel(true)
                    .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", dismissPi);

                if (contentIntent != null) {
                    builder.setContentIntent(contentIntent);
                    builder.setFullScreenIntent(contentIntent, true);
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                    builder.setSound(RustChannels.alarmSound(app));
                }

                nm.notify(id, builder.build());
            }

            // 2. Ring loud alarm sound briefly, then speak the reminder aloud via Android TTS
            playLoudAlarmThenSpeak(app, spokenText, pitch, rate, langTag);
        } finally {
            if (wakeLock != null && wakeLock.isHeld()) {
                try { wakeLock.release(); } catch (Exception ignored) {}
            }
        }
    }

    private String buildSpokenAlert(String userTitle, String rawTitle, String kind) {
        String clean = rawTitle == null ? "" : rawTitle.trim();
        String lower = clean.toLowerCase(Locale.US);
        if (lower.startsWith("sir,") || lower.startsWith("boss,") || lower.startsWith("bhai,") || lower.startsWith("friend,")) {
            return clean;
        }
        if ("Timer".equalsIgnoreCase(kind)) {
            return userTitle + ", your timer for " + clean + " is complete.";
        }
        if (lower.startsWith("to ")) {
            return userTitle + ", time " + clean + ".";
        }
        return userTitle + ", time to " + clean + ".";
    }

    private void playLoudAlarmThenSpeak(final Context app, final String text, final float pitch, final float rate, final String langTag) {
        final Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> {
            try {
                stopActiveRingtone();
                Uri uri = RustChannels.alarmSound(app);
                if (uri == null) uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
                Ringtone rt = RingtoneManager.getRingtone(app, uri);
                if (rt != null) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                        rt.setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build());
                    }
                    activeRingtone = rt;
                    rt.play();
                }
            } catch (Exception ignored) {}

            // Speak aloud after 2.2s of loud ring so both ring + voice are crystal clear
            main.postDelayed(() -> speakAlert(app, text, pitch, rate, langTag), 2200L);
            // Auto-stop ringtone after 10s so it doesn't loop forever
            main.postDelayed(() -> {
                try {
                    if (activeRingtone != null && activeRingtone.isPlaying()) {
                        activeRingtone.stop();
                    }
                } catch (Exception ignored) {}
            }, 10000L);
        });
    }

    private void speakAlert(final Context app, final String text, final float pitch, final float rate, final String langTag) {
        try {
            final TextToSpeech[] holder = new TextToSpeech[1];
            holder[0] = new TextToSpeech(app, status -> {
                if (status == TextToSpeech.SUCCESS && holder[0] != null) {
                    try {
                        activeTts = holder[0];
                        Locale locale = Locale.forLanguageTag(langTag != null ? langTag : "en-IN");
                        holder[0].setLanguage(locale);
                        holder[0].setPitch(pitch);
                        holder[0].setSpeechRate(rate);
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            holder[0].setAudioAttributes(new AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build());
                            holder[0].speak(text, TextToSpeech.QUEUE_FLUSH, null, "rust_alarm_tts");
                        } else {
                            holder[0].speak(text, TextToSpeech.QUEUE_FLUSH, null);
                        }
                    } catch (Exception ignored) {}
                }
            });
        } catch (Exception ignored) {}
    }
}
