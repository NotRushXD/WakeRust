package com.rust.assistant;

import android.Manifest;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.telephony.PhoneStateListener;
import android.telephony.TelephonyManager;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Foreground service that keeps exact alarms, missed-call monitoring, AND
 * disconnected/unanswered outgoing call alerts alive even when the app is closed.
 */
public class RustBackgroundService extends Service {
    public static final String ACTION_CALL_ALERT = "com.rust.assistant.CALL_ALERT";
    public static final String PREFS = "rust_bg_prefs_v1";
    public static final String KEY_SERVICE_ENABLED = "service_enabled";
    public static final String KEY_ALARMS = "stored_alarms_v1";
    private static final int FOREGROUND_ID = 90421;

    private static volatile boolean running = false;

    private TelephonyManager telephonyManager;
    private PhoneStateListener callListener;
    private boolean wasRinging = false;
    private boolean answeredCall = false;
    private boolean outgoingCall = false;
    private long offhookStartedAt = 0L;
    private String lastIncomingNumber = "";

    public static boolean isRunning() {
        return running;
    }

    public static boolean isEnabled(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_SERVICE_ENABLED, true);
    }

    public static void setEnabled(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_SERVICE_ENABLED, enabled).apply();
    }

    public static void startIfEnabled(Context ctx) {
        if (!isEnabled(ctx)) return;
        try {
            Intent intent = new Intent(ctx, RustBackgroundService.class);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent);
            } else {
                ctx.startService(intent);
            }
        } catch (Exception ignored) {}
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = true;
        RustChannels.ensure(this);
        startForegroundCompat();
        startCallListener();
        rescheduleAllAlarms(this);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        running = true;
        startForegroundCompat();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = false;
        stopCallListener();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void startForegroundCompat() {
        Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
        int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
            : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent contentPi = launch != null ? PendingIntent.getActivity(this, 1, launch, piFlags) : null;

        Notification notif = new NotificationCompat.Builder(this, RustChannels.SERVICE)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Rust AI Core Active")
            .setContentText("Exact alarms, missed calls & call alerts running in background")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(contentPi)
            .build();

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(FOREGROUND_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            } else {
                startForeground(FOREGROUND_ID, notif);
            }
        } catch (Exception e) {
            try { startForeground(FOREGROUND_ID, notif); } catch (Exception ignored) {}
        }
    }

    @SuppressWarnings("deprecation")
    private void startCallListener() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_PHONE_STATE)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        try {
            telephonyManager = (TelephonyManager) getSystemService(Context.TELEPHONY_SERVICE);
            if (telephonyManager == null) return;
            callListener = new PhoneStateListener() {
                @Override
                public void onCallStateChanged(int state, String phoneNumber) {
                    handleCallState(state, phoneNumber);
                }
            };
            telephonyManager.listen(callListener, PhoneStateListener.LISTEN_CALL_STATE);
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("deprecation")
    private void stopCallListener() {
        try {
            if (telephonyManager != null && callListener != null) {
                telephonyManager.listen(callListener, PhoneStateListener.LISTEN_NONE);
            }
        } catch (Exception ignored) {}
    }

    private void handleCallState(int state, String incomingNumber) {
        if (state == TelephonyManager.CALL_STATE_RINGING) {
            wasRinging = true;
            answeredCall = false;
            outgoingCall = false;
            if (incomingNumber != null && !incomingNumber.trim().isEmpty()) {
                lastIncomingNumber = incomingNumber.trim();
            }
        } else if (state == TelephonyManager.CALL_STATE_OFFHOOK) {
            offhookStartedAt = System.currentTimeMillis();
            if (wasRinging) {
                answeredCall = true;
            } else {
                outgoingCall = true;
            }
        } else if (state == TelephonyManager.CALL_STATE_IDLE) {
            final boolean wasMissed = wasRinging && !answeredCall;
            final boolean wasOutgoing = outgoingCall;
            final boolean wasAnswered = answeredCall;
            final String capturedNum = lastIncomingNumber;
            final long elapsedMs = offhookStartedAt > 0 ? (System.currentTimeMillis() - offhookStartedAt) : 0L;

            wasRinging = false;
            answeredCall = false;
            outgoingCall = false;
            offhookStartedAt = 0L;
            lastIncomingNumber = "";

            if (wasMissed || wasOutgoing || wasAnswered) {
                // Wait 1.6s so Android writes the finalized entry to CallLog
                new Handler(Looper.getMainLooper()).postDelayed(
                    () -> inspectLatestCallLog(wasMissed, wasOutgoing, wasAnswered, capturedNum, elapsedMs),
                    1600L
                );
            }
        }
    }

    private void inspectLatestCallLog(boolean wasMissed, boolean wasOutgoing, boolean wasAnswered, String fallbackNumber, long elapsedMs) {
        String name = "";
        String number = fallbackNumber != null ? fallbackNumber : "";
        int type = -1;
        long durationSec = -1;

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CALL_LOG)
                == PackageManager.PERMISSION_GRANTED) {
            Cursor c = null;
            try {
                c = getContentResolver().query(
                    CallLog.Calls.CONTENT_URI,
                    new String[]{
                        CallLog.Calls.NUMBER,
                        CallLog.Calls.CACHED_NAME,
                        CallLog.Calls.TYPE,
                        CallLog.Calls.DURATION,
                        CallLog.Calls.DATE
                    },
                    null,
                    null,
                    CallLog.Calls.DATE + " DESC"
                );
                if (c != null && c.moveToFirst()) {
                    long dateMs = c.getLong(4);
                    if (System.currentTimeMillis() - dateMs < 30000L) {
                        number = c.getString(0) != null ? c.getString(0) : number;
                        name = c.getString(1) != null ? c.getString(1) : "";
                        type = c.getInt(2);
                        durationSec = c.getLong(3);
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.close();
            }
        }

        if (name.isEmpty() && !number.isEmpty()) {
            name = resolveContactName(number);
        }
        String who = !name.isEmpty() ? name : (!number.isEmpty() ? number : "Unknown Caller");

        // Case 1: Missed incoming call
        if (wasMissed || type == CallLog.Calls.MISSED_TYPE || type == CallLog.Calls.REJECTED_TYPE) {
            String msg = "You missed a call from " + who;
            notifyCallAlert("Missed Call Alert", msg, who, number, "missed");
            return;
        }

        // Connected call ended: "Call Disconnected" + summary
        if (durationSec > 0 || (wasAnswered && durationSec < 0)) {
            long secs = durationSec > 0 ? durationSec : elapsedMs / 1000L;
            String msg = (wasOutgoing ? "Outgoing" : "Incoming") + " call with " + who
                + ", " + (secs / 60) + "m " + (secs % 60) + "s, ended "
                + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(new java.util.Date());
            notifyCallAlert("Call Disconnected", msg, who, number, "ended");
            return;
        }

        // Case 2: Outgoing call did not connect or disconnected immediately (duration == 0)
        if (wasOutgoing && (type == CallLog.Calls.OUTGOING_TYPE && durationSec == 0)) {
            String msg = "Call to " + who + " did not connect";
            notifyCallAlert("Call Not Connected", msg, who, number, "not_connected");
        }
    }

    private void notifyCallAlert(String title, String body, String who, String number, String kind) {
        try {
            RustChannels.ensure(this);
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;

            int piFlags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
            Intent launch = getPackageManager().getLaunchIntentForPackage(getPackageName());
            if (launch != null) {
                launch.putExtra("rust_call_alert_kind", kind);
                launch.putExtra("rust_call_alert_who", who);
                launch.putExtra("rust_call_alert_number", number);
            }
            PendingIntent pi = launch != null
                ? PendingIntent.getActivity(this, (int) (System.currentTimeMillis() % 100000), launch, piFlags)
                : null;

            NotificationCompat.Builder b = new NotificationCompat.Builder(this, RustChannels.CALLS)
                .setSmallIcon(android.R.drawable.sym_call_missed)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setAutoCancel(true)
                .setContentIntent(pi);

            int id = (int) (System.currentTimeMillis() % 90000) + 2000;
            boolean summaryOn = getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
                .getBoolean("flutter.call_summary", true);
            if ("ended".equals(kind) && summaryOn && launch != null) {
                b.setStyle(new NotificationCompat.BigTextStyle().bigText(body));
                Intent save = new Intent(launch);
                save.removeExtra("rust_call_alert_who");
                save.setAction("rust.SAVE_SUMMARY");
                save.putExtra("rust_save_summary", body);
                save.putExtra("rust_notif_id", id);
                b.addAction(0, "Save", PendingIntent.getActivity(this, id, save, piFlags));
            }
            nm.notify(id, b.build());

            // Also broadcast to Flutter EventChannel if app is open
            RustNativeBridge.emitEvent("call_alert", "{\"kind\":\"" + escape(kind)
                + "\",\"who\":\"" + escape(who)
                + "\",\"number\":\"" + escape(number)
                + "\",\"message\":\"" + escape(body) + "\"}");
        } catch (Exception ignored) {}
    }

    private String escape(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String resolveContactName(String number) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS)
                != PackageManager.PERMISSION_GRANTED) {
            return "";
        }
        Cursor c = null;
        try {
            Uri uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number));
            c = getContentResolver().query(uri, new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                return c.getString(0) != null ? c.getString(0) : "";
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return "";
    }

    /* ---------------- Persisted exact alarms ---------------- */

    public static boolean scheduleAlarm(Context ctx, int id, long triggerAtMs, String title, String kind) {
        try {
            saveStoredAlarm(ctx, id, triggerAtMs, title, kind);
            scheduleAlarmInternal(ctx, id, triggerAtMs, title, kind);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void scheduleAlarmInternal(Context ctx, int id, long triggerAtMs, String title, String kind) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;

        Intent i = new Intent(ctx, RustAlarmReceiver.class);
        i.putExtra(RustAlarmReceiver.EXTRA_ID, id);
        i.putExtra(RustAlarmReceiver.EXTRA_TITLE, title);
        i.putExtra(RustAlarmReceiver.EXTRA_KIND, kind);

        int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
            : PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent pi = PendingIntent.getBroadcast(ctx, id, i, flags);

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            Intent show = ctx.getPackageManager().getLaunchIntentForPackage(ctx.getPackageName());
            PendingIntent showPi = show != null ? PendingIntent.getActivity(ctx, id + 50000, show, flags) : pi;
            try {
                am.setAlarmClock(new AlarmManager.AlarmClockInfo(triggerAtMs, showPi), pi);
                return;
            } catch (SecurityException ignored) {}
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMs, pi);
                return;
            } catch (SecurityException ignored) {}
        }
        am.set(AlarmManager.RTC_WAKEUP, triggerAtMs, pi);
    }

    public static void cancelAlarm(Context ctx, int id) {
        removeStoredAlarm(ctx, id);
        try {
            AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            Intent i = new Intent(ctx, RustAlarmReceiver.class);
            int flags = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                : PendingIntent.FLAG_UPDATE_CURRENT;
            PendingIntent pi = PendingIntent.getBroadcast(ctx, id, i, flags);
            am.cancel(pi);
        } catch (Exception ignored) {}
    }

    public static void cancelAllAlarms(Context ctx) {
        JSONArray arr = getStoredAlarms(ctx);
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o != null) cancelAlarm(ctx, o.optInt("id"));
        }
        RustAlarmReceiver.stopActiveRingtone();
    }

    public static JSONArray getStoredAlarms(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String raw = sp.getString(KEY_ALARMS, "[]");
        try {
            return new JSONArray(raw);
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static void saveStoredAlarm(Context ctx, int id, long triggerAtMs, String title, String kind) {
        JSONArray existing = getStoredAlarms(ctx);
        JSONArray next = new JSONArray();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject o = existing.optJSONObject(i);
            if (o != null && o.optInt("id") != id) next.put(o);
        }
        try {
            JSONObject item = new JSONObject();
            item.put("id", id);
            item.put("at", triggerAtMs);
            item.put("title", title);
            item.put("kind", kind);
            next.put(item);
        } catch (Exception ignored) {}
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ALARMS, next.toString()).apply();
    }

    public static void removeStoredAlarm(Context ctx, int id) {
        JSONArray existing = getStoredAlarms(ctx);
        JSONArray next = new JSONArray();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject o = existing.optJSONObject(i);
            if (o != null && o.optInt("id") != id) next.put(o);
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ALARMS, next.toString()).apply();
    }

    public static void rescheduleAllAlarms(Context ctx) {
        JSONArray arr = getStoredAlarms(ctx);
        long now = System.currentTimeMillis();
        JSONArray kept = new JSONArray();
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            long at = o.optLong("at", 0L);
            if (at > now) {
                scheduleAlarmInternal(ctx, o.optInt("id"), at, o.optString("title", "Voice Alarm"), o.optString("kind", "Alarm"));
                kept.put(o);
            }
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ALARMS, kept.toString()).apply();
    }
}
