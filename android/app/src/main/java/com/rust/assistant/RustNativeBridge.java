package com.rust.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.hardware.camera2.CameraManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationManager;
import android.media.AudioManager;
import android.media.MediaRecorder;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.StatFs;
import android.provider.CalendarContract;
import android.provider.CallLog;
import android.provider.ContactsContract;
import android.provider.MediaStore;
import android.provider.Settings;
import android.view.KeyEvent;
import androidx.annotation.NonNull;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import io.flutter.plugin.common.EventChannel;
import io.flutter.plugin.common.MethodCall;
import io.flutter.plugin.common.MethodChannel;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Complete Android Native Bridge for Rust – Ai Assistant (Flutter).
 * Handles Phone Calls, Fuzzy Contacts, Call Logs, Installed Apps, Exact Alarms,
 * Calendar CRUD, Hardware/System Controls, Voice Recorder (.m4a), Gmail,
 * Daily Briefing, Weather Alerts, Wake Word, Background Service & Vivo/OEM fixes.
 */
public class RustNativeBridge implements MethodChannel.MethodCallHandler {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService IO = Executors.newCachedThreadPool();
    private static volatile EventChannel.EventSink eventSink = null;

    private final Activity activity;
    private boolean flashOn = false;
    private MediaRecorder recorder = null;
    private boolean isRecording = false;
    private String lastRecordingPath = "";
    private Uri lastRecordingUri = null;

    public RustNativeBridge(Activity activity) {
        this.activity = activity;
    }

    public static void setEventSink(EventChannel.EventSink sink) {
        eventSink = sink;
    }

    public static void emitEvent(final String type, final String payload) {
        MAIN.post(() -> {
            if (eventSink != null) {
                Map<String, Object> m = new HashMap<>();
                m.put("type", type);
                m.put("payload", payload);
                try { eventSink.success(m); } catch (Exception ignored) {}
            }
        });
    }

    @Override
    public void onMethodCall(@NonNull MethodCall call, @NonNull MethodChannel.Result result) {
        final Context ctx = activity.getApplicationContext();
        try {
            switch (call.method) {
                case "getSystemStatus":
                    result.success(getSystemStatus(ctx));
                    break;
                case "requestCorePermissions":
                    requestCorePermissions();
                    result.success(true);
                    break;
                case "allowUnrestrictedBattery":
                    result.success(openBatteryOptimization(ctx));
                    break;
                case "allowOverlay":
                    result.success(openOverlaySettings(ctx));
                    break;
                case "openBackgroundPopupSettings":
                    result.success(openVivoOemPopupSettings(ctx));
                    break;
                case "openExactAlarmSettings":
                    result.success(openExactAlarmSettings(ctx));
                    break;
                case "openAppSettings":
                    result.success(openAppInfoSettings(ctx));
                    break;

                // Location
                case "getCurrentLocation":
                    IO.execute(() -> {
                        Map<String, Object> loc = fetchLocation(ctx);
                        MAIN.post(() -> result.success(loc));
                    });
                    break;

                // Background & Wake Word
                case "setBackgroundServiceEnabled": {
                    boolean en = Boolean.TRUE.equals(call.argument("enabled"));
                    RustBackgroundService.setEnabled(ctx, en);
                    if (en) RustBackgroundService.startIfEnabled(ctx);
                    else ctx.stopService(new Intent(ctx, RustBackgroundService.class));
                    result.success(RustBackgroundService.isRunning());
                    break;
                }
                case "setWakeWordEnabled": {
                    boolean en = Boolean.TRUE.equals(call.argument("enabled"));
                    String persona = call.argument("persona");
                    String lang = call.argument("lang");
                    if (persona != null) PersonalityManager.INSTANCE.setActive(ctx, Personality.Companion.fromName(persona));
                    if (lang != null) PersonalityManager.INSTANCE.setLang(ctx, lang);
                    if (en) {
                        PersonalityManager.INSTANCE.setBackgroundEnabled(ctx, true);
                        AssistantService.start(ctx, null);
                    } else {
                        AssistantService.stop(ctx);
                    }
                    result.success(PersonalityManager.INSTANCE.isBackgroundEnabled(ctx));
                    break;
                }
                case "setWakePersona": {
                    String persona = call.argument("persona");
                    String lang = call.argument("lang");
                    if (lang != null) PersonalityManager.INSTANCE.setLang(ctx, lang);
                    if (persona != null) {
                        PersonalityManager.INSTANCE.setActive(ctx, Personality.Companion.fromName(persona));
                        AssistantService.onPersonalityChanged();
                    }
                    result.success(true);
                    break;
                }
                case "getAssistantConfig": {
                    Map<String, Object> m = new HashMap<>();
                    m.put("persona", PersonalityManager.INSTANCE.getActive(ctx).getDisplayName());
                    m.put("sensitivity", (double) PersonalityManager.INSTANCE.getSensitivity(ctx));
                    m.put("bubble", PersonalityManager.INSTANCE.isBubbleEnabled(ctx));
                    m.put("sleepDot", PersonalityManager.INSTANCE.isSleepDotEnabled(ctx));
                    m.put("background", PersonalityManager.INSTANCE.isBackgroundEnabled(ctx));
                    m.put("running", AssistantService.isRunning());
                    m.put("overlay", Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(ctx));
                    result.success(m);
                    break;
                }
                case "setWakeSensitivity": {
                    Double v = call.argument("value");
                    if (v != null) PersonalityManager.INSTANCE.setSensitivity(ctx, v.floatValue());
                    AssistantService.onWakeConfigChanged();
                    result.success(true);
                    break;
                }
                case "setBubbleEnabled": {
                    PersonalityManager.INSTANCE.setBubbleEnabled(ctx, Boolean.TRUE.equals(call.argument("enabled")));
                    AssistantService.onBubbleSettingsChanged();
                    result.success(true);
                    break;
                }
                case "setSleepDotEnabled": {
                    PersonalityManager.INSTANCE.setSleepDotEnabled(ctx, Boolean.TRUE.equals(call.argument("enabled")));
                    AssistantService.onBubbleSettingsChanged();
                    result.success(true);
                    break;
                }
                case "resetAssistantPrefs": {
                    AssistantService.stop(ctx);
                    PersonalityManager.INSTANCE.resetAll(ctx);
                    result.success(true);
                    break;
                }
                case "setAppMicBusy": {
                    Boolean busy = call.argument("busy");
                    AssistantService.setAppMicBusy(busy != null && busy);
                    result.success(true);
                    break;
                }
                case "testWakeWord":
                    AssistantService.testWakeWord(ctx);
                    result.success(true);
                    break;

                // Alarms & Reminders + Persona TTS prefs
                case "setPersonaTtsPrefs": {
                    SharedPreferences sp = ctx.getSharedPreferences(RustAlarmReceiver.PREFS_TTS, Context.MODE_PRIVATE);
                    SharedPreferences.Editor ed = sp.edit();
                    if (call.argument("persona_name") != null) ed.putString("persona_name", call.argument("persona_name"));
                    if (call.argument("user_title") != null) ed.putString("user_title", call.argument("user_title"));
                    if (call.argument("pitch") != null) ed.putFloat("pitch", ((Number) call.argument("pitch")).floatValue());
                    if (call.argument("rate") != null) ed.putFloat("rate", ((Number) call.argument("rate")).floatValue());
                    if (call.argument("lang") != null) ed.putString("lang", call.argument("lang"));
                    ed.apply();
                    result.success(true);
                    break;
                }
                case "scheduleAlarm": {
                    int id = ((Number) call.argument("id")).intValue();
                    long atMs = ((Number) call.argument("atMs")).longValue();
                    String title = call.argument("title");
                    String kind = call.argument("kind");
                    boolean ok = RustBackgroundService.scheduleAlarm(ctx, id, atMs, title != null ? title : "Voice Alarm", kind != null ? kind : "Alarm");
                    result.success(ok);
                    break;
                }
                case "cancelAlarm": {
                    int id = ((Number) call.argument("id")).intValue();
                    RustBackgroundService.cancelAlarm(ctx, id);
                    result.success(true);
                    break;
                }
                case "dismissAllAlarms": {
                    RustAlarmReceiver.stopActiveRingtone();
                    NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                    if (nm != null) nm.cancelAll();
                    result.success(true);
                    break;
                }
                case "listAlarms": {
                    result.success(RustBackgroundService.getStoredAlarms(ctx).toString());
                    break;
                }
                case "testNotificationSound": {
                    testNotificationSound(ctx);
                    result.success(true);
                    break;
                }

                // Phone Calls, Fuzzy Contacts & Call Logs
                case "callContact": {
                    String query = call.argument("name");
                    IO.execute(() -> {
                        Map<String, Object> res = callFuzzyContact(ctx, query);
                        MAIN.post(() -> result.success(res));
                    });
                    break;
                }
                case "callNumber": {
                    String num = call.argument("number");
                    result.success(dialOrCallNumber(ctx, num));
                    break;
                }
                case "getCallLogs": {
                    int limit = call.argument("limit") != null ? ((Number) call.argument("limit")).intValue() : 40;
                    String filter = call.argument("filter");
                    IO.execute(() -> {
                        List<Map<String, Object>> logs = readCallLogs(ctx, limit, filter);
                        MAIN.post(() -> result.success(logs));
                    });
                    break;
                }

                // Installed Apps
                case "listInstalledApps": {
                    IO.execute(() -> {
                        List<Map<String, Object>> apps = listInstalledApps(ctx);
                        MAIN.post(() -> result.success(apps));
                    });
                    break;
                }
                case "launchApp": {
                    String name = call.argument("name");
                    String pkg = call.argument("packageName");
                    result.success(launchApp(ctx, name, pkg));
                    break;
                }

                // Calendar CRUD
                case "listCalendarEvents": {
                    long startMs = ((Number) call.argument("startMs")).longValue();
                    long endMs = ((Number) call.argument("endMs")).longValue();
                    IO.execute(() -> {
                        List<Map<String, Object>> evs = listCalendarEvents(ctx, startMs, endMs);
                        MAIN.post(() -> result.success(evs));
                    });
                    break;
                }
                case "addCalendarEvent": {
                    String title = call.argument("title");
                    long startMs = ((Number) call.argument("startMs")).longValue();
                    long endMs = ((Number) call.argument("endMs")).longValue();
                    String desc = call.argument("description");
                    int reminderMin = call.argument("reminderMin") != null ? ((Number) call.argument("reminderMin")).intValue() : 15;
                    result.success(addCalendarEvent(ctx, title, startMs, endMs, desc, reminderMin));
                    break;
                }
                case "deleteCalendarEvent": {
                    long eventId = ((Number) call.argument("eventId")).longValue();
                    result.success(deleteCalendarEvent(ctx, eventId));
                    break;
                }

                // Device & Hardware Controls
                case "toggleFlashlight":
                    result.success(toggleFlashlight(ctx, call.argument("on")));
                    break;
                case "setVolume":
                    result.success(adjustVolume(ctx, call.argument("action")));
                    break;
                case "setRingerMode":
                    result.success(setRingerMode(ctx, call.argument("mode")));
                    break;
                case "mediaControl":
                    result.success(sendMediaKey(ctx, call.argument("action")));
                    break;
                case "isDeviceLocked": {
                    boolean locked = false;
                    try {
                        android.app.KeyguardManager km = (android.app.KeyguardManager) ctx.getSystemService(Context.KEYGUARD_SERVICE);
                        locked = km != null && (km.isKeyguardLocked() || km.isDeviceLocked());
                    } catch (Throwable ignored) {
                    }
                    result.success(locked);
                    break;
                }
                case "getDeviceStatus":
                    result.success(getDeviceStatus(ctx));
                    break;
                case "openSystemToggle":
                    result.success(openSystemToggle(ctx, call.argument("target")));
                    break;
                case "openWhatsApp":
                    result.success(openWhatsApp(ctx, call.argument("contact"), call.argument("message")));
                    break;
                case "openSms":
                    result.success(openSms(ctx, call.argument("contact"), call.argument("message")));
                    break;
                case "openUrl":
                    result.success(openUrl(ctx, call.argument("url")));
                    break;

                // Voice Recorder (.m4a in Music/Rust)
                case "startRecording":
                    result.success(startRecording(ctx));
                    break;
                case "stopRecording":
                    result.success(stopRecording());
                    break;
                case "deleteLastRecording":
                    result.success(deleteLastRecording(ctx));
                    break;

                // Daily Briefing & Weather Alerts
                case "configureBriefing": {
                    boolean brief = Boolean.TRUE.equals(call.argument("briefing"));
                    boolean alerts = Boolean.TRUE.equals(call.argument("alerts"));
                    Double lat = call.argument("lat") != null ? ((Number) call.argument("lat")).doubleValue() : null;
                    Double lon = call.argument("lon") != null ? ((Number) call.argument("lon")).doubleValue() : null;
                    String label = call.argument("label");
                    RustBriefing.configure(ctx, brief, alerts, lat, lon, label, false);
                    result.success(true);
                    break;
                }
                case "previewBriefing": {
                    IO.execute(() -> {
                        String text = RustBriefing.buildBriefing(ctx);
                        MAIN.post(() -> result.success(text));
                    });
                    break;
                }

                // Gmail
                case "gmailStatus":
                    result.success(RustGmail.status(ctx).toString());
                    break;
                case "gmailSaveConfig": {
                    String cid = call.argument("clientId");
                    String csec = call.argument("clientSecret");
                    String vip = call.argument("vip");
                    Integer interval = call.argument("interval");
                    RustGmail.saveConfig(ctx, cid, csec, vip, interval);
                    result.success(true);
                    break;
                }
                case "gmailSignIn": {
                    String cid = call.argument("clientId");
                    String csec = call.argument("clientSecret");
                    IO.execute(() -> {
                        JSONObject r = RustGmail.signIn(ctx, cid, csec);
                        MAIN.post(() -> result.success(r.toString()));
                    });
                    break;
                }
                case "gmailSignOut":
                    RustGmail.signOut(ctx);
                    result.success(true);
                    break;
                case "gmailSetWatching":
                    RustGmail.setWatching(ctx, Boolean.TRUE.equals(call.argument("watching")));
                    result.success(RustGmail.watching(ctx));
                    break;
                case "gmailPoll": {
                    boolean notify = Boolean.TRUE.equals(call.argument("notify"));
                    IO.execute(() -> {
                        JSONObject r = RustGmail.poll(ctx, notify);
                        MAIN.post(() -> result.success(r.toString()));
                    });
                    break;
                }
                case "gmailGetAlerts":
                    result.success(RustGmail.alerts(ctx).toString());
                    break;
                case "gmailRead": {
                    String id = call.argument("id");
                    IO.execute(() -> {
                        JSONObject r = RustGmail.read(ctx, id);
                        MAIN.post(() -> result.success(r.toString()));
                    });
                    break;
                }
                case "gmailSendNew": {
                    String to = call.argument("to");
                    String subject = call.argument("subject");
                    String body = call.argument("body");
                    boolean confirmed = Boolean.TRUE.equals(call.argument("confirmed"));
                    IO.execute(() -> {
                        JSONObject r = RustGmail.sendNew(ctx, to, subject, body, confirmed);
                        MAIN.post(() -> result.success(r.toString()));
                    });
                    break;
                }
                case "gmailSendReply": {
                    String alertId = call.argument("alertId");
                    String body = call.argument("body");
                    boolean confirmed = Boolean.TRUE.equals(call.argument("confirmed"));
                    IO.execute(() -> {
                        JSONObject r = RustGmail.sendReply(ctx, alertId, body, confirmed);
                        MAIN.post(() -> result.success(r.toString()));
                    });
                    break;
                }
                default:
                    result.notImplemented();
            }
        } catch (Exception e) {
            result.error("NATIVE_ERROR", e.getMessage(), null);
        }
    }

    private Map<String, Object> getSystemStatus(Context ctx) {
        Map<String, Object> m = new HashMap<>();
        m.put("mic", ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED);
        m.put("tts", true);
        m.put("ctrl", ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
            && ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED);
        m.put("bgCore", RustBackgroundService.isRunning() || RustBackgroundService.isEnabled(ctx));
        m.put("wake", PersonalityManager.INSTANCE.isBackgroundEnabled(ctx));
        m.put("gmail", RustGmail.connected(ctx));
        m.put("gmailWatching", RustGmail.watching(ctx));
        m.put("gmailUnread", RustGmail.unreadCount(ctx));
        m.put("locSynced", RustBriefing.hasLocation(ctx));
        m.put("briefing", RustBriefing.briefingEnabled(ctx));
        m.put("weatherAlerts", RustBriefing.alertsEnabled(ctx));
        m.put("overlay", Build.VERSION.SDK_INT < Build.VERSION_CODES.M || Settings.canDrawOverlays(ctx));
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        m.put("batteryUnrestricted", Build.VERSION.SDK_INT < Build.VERSION_CODES.M
            || (pm != null && pm.isIgnoringBatteryOptimizations(ctx.getPackageName())));
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        m.put("exactAlarm", Build.VERSION.SDK_INT < Build.VERSION_CODES.S || (am != null && am.canScheduleExactAlarms()));
        return m;
    }

    private void requestCorePermissions() {
        List<String> perms = new ArrayList<>();
        perms.add(Manifest.permission.RECORD_AUDIO);
        perms.add(Manifest.permission.ACCESS_FINE_LOCATION);
        perms.add(Manifest.permission.ACCESS_COARSE_LOCATION);
        perms.add(Manifest.permission.CALL_PHONE);
        perms.add(Manifest.permission.READ_CONTACTS);
        perms.add(Manifest.permission.READ_CALL_LOG);
        perms.add(Manifest.permission.READ_PHONE_STATE);
        perms.add(Manifest.permission.READ_CALENDAR);
        perms.add(Manifest.permission.WRITE_CALENDAR);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.POST_NOTIFICATIONS);
        }
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        }
        List<String> missing = new ArrayList<>();
        for (String p : perms) {
            if (ContextCompat.checkSelfPermission(activity, p) != PackageManager.PERMISSION_GRANTED) {
                missing.add(p);
            }
        }
        if (!missing.isEmpty()) {
            ActivityCompat.requestPermissions(activity, missing.toArray(new String[0]), 9010);
        }
    }

    private boolean openBatteryOptimization(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
                i.setData(Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return true;
            }
        } catch (Exception e) {
            return openAppInfoSettings(ctx);
        }
        return false;
    }

    private boolean openOverlaySettings(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent i = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return true;
            }
        } catch (Exception e) {
            return openAppInfoSettings(ctx);
        }
        return false;
    }

    private boolean openExactAlarmSettings(Context ctx) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:" + ctx.getPackageName()));
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return true;
            }
        } catch (Exception e) {
            return openAppInfoSettings(ctx);
        }
        return true;
    }

    private boolean openVivoOemPopupSettings(Context ctx) {
        // Try Vivo / iQOO, Xiaomi / MIUI, Oppo / ColorOS permission managers first, fallback to App Info
        String[][] candidates = {
            {"com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.SoftPermissionDetailActivity"},
            {"com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.FloatWindowManager"},
            {"com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity"},
            {"com.coloros.safecenter", "com.coloros.safecenter.permission.floatwindow.FloatWindowListActivity"},
        };
        for (String[] pair : candidates) {
            try {
                Intent i = new Intent();
                i.setComponent(new ComponentName(pair[0], pair[1]));
                i.putExtra("packagename", ctx.getPackageName());
                i.putExtra("extra_pkgname", ctx.getPackageName());
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return true;
            } catch (Exception ignored) {}
        }
        return openAppInfoSettings(ctx);
    }

    private boolean openAppInfoSettings(Context ctx) {
        try {
            Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.getPackageName()));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, Object> fetchLocation(Context ctx) {
        Map<String, Object> out = new HashMap<>();
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
                && ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            out.put("ok", false);
            out.put("error", "Location permission not granted");
            return out;
        }
        try {
            LocationManager lm = (LocationManager) ctx.getSystemService(Context.LOCATION_SERVICE);
            Location best = null;
            if (lm != null) {
                for (String p : lm.getProviders(true)) {
                    try {
                        Location l = lm.getLastKnownLocation(p);
                        if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
                    } catch (SecurityException ignored) {}
                }
            }
            if (best == null) {
                out.put("ok", false);
                out.put("error", "GPS fix not available yet. Enable Location and try again.");
                return out;
            }
            double lat = best.getLatitude();
            double lon = best.getLongitude();
            String city = String.format(Locale.US, "%.2f, %.2f", lat, lon);
            try {
                Geocoder geo = new Geocoder(ctx, Locale.getDefault());
                List<Address> addrs = geo.getFromLocation(lat, lon, 1);
                if (addrs != null && !addrs.isEmpty()) {
                    Address a = addrs.get(0);
                    String loc = a.getLocality() != null ? a.getLocality() : a.getSubAdminArea();
                    if (loc != null && !loc.isEmpty()) city = loc;
                }
            } catch (Exception ignored) {}

            RustBriefing.configure(ctx, RustBriefing.briefingEnabled(ctx), RustBriefing.alertsEnabled(ctx), lat, lon, city, false);
            out.put("ok", true);
            out.put("lat", lat);
            out.put("lon", lon);
            out.put("city", city);
        } catch (Exception e) {
            out.put("ok", false);
            out.put("error", e.getMessage());
        }
        return out;
    }

    private void testNotificationSound(Context ctx) {
        try {
            RustChannels.ensure(ctx);
            androidx.core.app.NotificationCompat.Builder b =
                new androidx.core.app.NotificationCompat.Builder(ctx, RustChannels.REMINDERS)
                    .setSmallIcon(ctx.getApplicationInfo().icon)
                    .setContentTitle("Rust")
                    .setContentText("Test notification - sound and alert are working.")
                    .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
                    .setAutoCancel(true);
            android.app.NotificationManager nm =
                (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(7777, b.build());
        } catch (Exception ignored) {}
    }

    /* ---------------- Fuzzy Contact Lookup & Calling ---------------- */

    private Map<String, Object> callFuzzyContact(Context ctx, String query) {
        Map<String, Object> res = new HashMap<>();
        if (query == null || query.trim().isEmpty()) {
            res.put("ok", false);
            res.put("error", "No contact name given");
            return res;
        }
        String digitsOnly = query.replaceAll("[^0-9+]", "");
        if (digitsOnly.length() >= 7) {
            boolean dialed = dialOrCallNumber(ctx, digitsOnly);
            res.put("ok", dialed);
            res.put("name", digitsOnly);
            res.put("number", digitsOnly);
            return res;
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            res.put("ok", false);
            res.put("error", "Contacts permission not granted");
            return res;
        }
        String bestName = null;
        String bestNumber = null;
        double bestScore = 0.0;
        String qClean = query.trim().toLowerCase(Locale.US);

        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                },
                null, null, null
            );
            while (c != null && c.moveToNext()) {
                String n = c.getString(0);
                String num = c.getString(1);
                if (n == null || num == null) continue;
                double score = fuzzyNameScore(qClean, n.toLowerCase(Locale.US));
                if (score > bestScore) {
                    bestScore = score;
                    bestName = n;
                    bestNumber = num;
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }

        if (bestName != null && bestNumber != null && bestScore >= 0.72) {
            boolean ok = dialOrCallNumber(ctx, bestNumber);
            res.put("ok", ok);
            res.put("name", bestName);
            res.put("number", bestNumber);
            res.put("score", bestScore);
        } else {
            res.put("ok", false);
            res.put("error", "Could not find contact matching \"" + query + "\"");
        }
        return res;
    }

    private boolean dialOrCallNumber(Context ctx, String number) {
        if (number == null || number.trim().isEmpty()) return false;
        try {
            boolean hasCallPerm = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
            Intent i = new Intent(hasCallPerm ? Intent.ACTION_CALL : Intent.ACTION_DIAL);
            i.setData(Uri.parse("tel:" + Uri.encode(number.trim())));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private List<Map<String, Object>> readCallLogs(Context ctx, int limit, String filter) {
        List<Map<String, Object>> list = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return list;
        }
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                CallLog.Calls.CONTENT_URI,
                new String[]{
                    CallLog.Calls.CACHED_NAME,
                    CallLog.Calls.NUMBER,
                    CallLog.Calls.TYPE,
                    CallLog.Calls.DATE,
                    CallLog.Calls.DURATION
                },
                null, null, CallLog.Calls.DATE + " DESC"
            );
            while (c != null && c.moveToNext() && list.size() < limit) {
                String name = c.getString(0);
                String num = c.getString(1);
                int type = c.getInt(2);
                long date = c.getLong(3);
                long dur = c.getLong(4);
                String typeLabel = "incoming";
                if (type == CallLog.Calls.OUTGOING_TYPE) typeLabel = dur == 0 ? "not_connected" : "outgoing";
                else if (type == CallLog.Calls.MISSED_TYPE) typeLabel = "missed";
                else if (type == CallLog.Calls.REJECTED_TYPE) typeLabel = "rejected";

                if (filter != null && !filter.isEmpty() && !"all".equalsIgnoreCase(filter)) {
                    if ("missed".equalsIgnoreCase(filter) && !("missed".equals(typeLabel) || "rejected".equals(typeLabel))) continue;
                    else if (!"missed".equalsIgnoreCase(filter) && !filter.equalsIgnoreCase(typeLabel)) continue;
                }
                Map<String, Object> row = new HashMap<>();
                row.put("name", (name != null && !name.isEmpty()) ? name : (num != null ? num : "Unknown"));
                row.put("number", num != null ? num : "");
                row.put("type", typeLabel);
                row.put("dateMs", date);
                row.put("durationSec", dur);
                list.add(row);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return list;
    }

    /* ---------------- Installed Apps (Play Protect Safe LAUNCHER query) ---------------- */

    private List<Map<String, Object>> listInstalledApps(Context ctx) {
        List<Map<String, Object>> out = new ArrayList<>();
        PackageManager pm = ctx.getPackageManager();
        Intent mainIntent = new Intent(Intent.ACTION_MAIN, null);
        mainIntent.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> infos = pm.queryIntentActivities(mainIntent, 0);
        Set<String> seen = new HashSet<>();
        for (ResolveInfo ri : infos) {
            String pkg = ri.activityInfo.packageName;
            if (seen.contains(pkg) || pkg.equals(ctx.getPackageName())) continue;
            seen.add(pkg);
            String label = ri.loadLabel(pm).toString();
            Map<String, Object> m = new HashMap<>();
            m.put("name", label);
            m.put("packageName", pkg);
            out.add(m);
        }
        Collections.sort(out, (a, b) -> String.valueOf(a.get("name")).compareToIgnoreCase(String.valueOf(b.get("name"))));
        return out;
    }

    private Map<String, Object> launchApp(Context ctx, String name, String packageName) {
        Map<String, Object> res = new HashMap<>();
        PackageManager pm = ctx.getPackageManager();
        String targetPkg = packageName;
        String matchedName = name;

        if (targetPkg == null || targetPkg.isEmpty()) {
            List<Map<String, Object>> apps = listInstalledApps(ctx);
            double best = 0.0;
            String q = name != null ? name.toLowerCase(Locale.US).trim() : "";
            for (Map<String, Object> app : apps) {
                String label = String.valueOf(app.get("name"));
                double score = fuzzyNameScore(q, label.toLowerCase(Locale.US));
                if (score > best) {
                    best = score;
                    targetPkg = String.valueOf(app.get("packageName"));
                    matchedName = label;
                }
            }
            if (best < 0.72) targetPkg = null;
        }

        if (targetPkg != null) {
            Intent launch = pm.getLaunchIntentForPackage(targetPkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(launch);
                res.put("ok", true);
                res.put("name", matchedName != null ? matchedName : targetPkg);
                res.put("packageName", targetPkg);
                return res;
            }
        }
        res.put("ok", false);
        res.put("error", "App not found: " + name);
        return res;
    }

    /* ---------------- Calendar CRUD ---------------- */

    private List<Map<String, Object>> listCalendarEvents(Context ctx, long startMs, long endMs) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return out;
        }
        Cursor c = null;
        try {
            Uri.Builder builder = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(builder, startMs);
            ContentUris.appendId(builder, endMs);
            c = ctx.getContentResolver().query(
                builder.build(),
                new String[]{
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.EVENT_LOCATION
                },
                null, null, CalendarContract.Instances.BEGIN + " ASC"
            );
            while (c != null && c.moveToNext()) {
                Map<String, Object> ev = new HashMap<>();
                ev.put("id", c.getLong(0));
                ev.put("title", c.getString(1) != null ? c.getString(1) : "(No title)");
                ev.put("startMs", c.getLong(2));
                ev.put("endMs", c.getLong(3));
                ev.put("location", c.getString(4) != null ? c.getString(4) : "");
                out.add(ev);
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return out;
    }

    private Map<String, Object> addCalendarEvent(Context ctx, String title, long startMs, long endMs, String desc, int reminderMin) {
        Map<String, Object> res = new HashMap<>();
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            res.put("ok", false);
            res.put("error", "Calendar write permission not granted");
            return res;
        }
        long calId = findPrimaryCalendarId(ctx);
        if (calId < 0) {
            res.put("ok", false);
            res.put("error", "No writable device calendar found");
            return res;
        }
        try {
            ContentValues cv = new ContentValues();
            cv.put(CalendarContract.Events.CALENDAR_ID, calId);
            cv.put(CalendarContract.Events.TITLE, title);
            cv.put(CalendarContract.Events.DESCRIPTION, desc != null ? desc : "");
            cv.put(CalendarContract.Events.DTSTART, startMs);
            cv.put(CalendarContract.Events.DTEND, endMs > startMs ? endMs : startMs + 3600000L);
            cv.put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().getID());
            Uri uri = ctx.getContentResolver().insert(CalendarContract.Events.CONTENT_URI, cv);
            long eventId = uri != null ? Long.parseLong(uri.getLastPathSegment()) : -1;
            if (eventId > 0 && reminderMin > 0) {
                ContentValues rem = new ContentValues();
                rem.put(CalendarContract.Reminders.EVENT_ID, eventId);
                rem.put(CalendarContract.Reminders.MINUTES, reminderMin);
                rem.put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT);
                ctx.getContentResolver().insert(CalendarContract.Reminders.CONTENT_URI, rem);
            }
            res.put("ok", eventId > 0);
            res.put("eventId", eventId);
        } catch (Exception e) {
            res.put("ok", false);
            res.put("error", e.getMessage());
        }
        return res;
    }

    private boolean deleteCalendarEvent(Context ctx, long eventId) {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return false;
        }
        try {
            Uri deleteUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId);
            return ctx.getContentResolver().delete(deleteUri, null, null) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private long findPrimaryCalendarId(Context ctx) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                CalendarContract.Calendars.CONTENT_URI,
                new String[]{CalendarContract.Calendars._ID, CalendarContract.Calendars.IS_PRIMARY},
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL + " >= " + CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                null, null
            );
            long fallback = -1;
            while (c != null && c.moveToNext()) {
                long id = c.getLong(0);
                if (fallback < 0) fallback = id;
                if (c.getInt(1) == 1) return id;
            }
            return fallback;
        } catch (Exception ignored) {
            return -1;
        } finally {
            if (c != null) c.close();
        }
    }

    /* ---------------- Hardware & Device Controls ---------------- */

    private boolean toggleFlashlight(Context ctx, Object explicitOn) {
        try {
            CameraManager cm = (CameraManager) ctx.getSystemService(Context.CAMERA_SERVICE);
            if (cm != null && cm.getCameraIdList().length > 0) {
                String camId = cm.getCameraIdList()[0];
                flashOn = explicitOn instanceof Boolean ? (Boolean) explicitOn : !flashOn;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    cm.setTorchMode(camId, flashOn);
                }
                return flashOn;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private boolean adjustVolume(Context ctx, String action) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || action == null) return false;
        switch (action.toLowerCase(Locale.US)) {
            case "up": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI); return true;
            case "down": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI); return true;
            case "mute": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI); return true;
            case "unmute": am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI); return true;
            case "max":
                am.setStreamVolume(AudioManager.STREAM_MUSIC, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), AudioManager.FLAG_SHOW_UI);
                return true;
            default: return false;
        }
    }

    private boolean setRingerMode(Context ctx, String mode) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || mode == null) return false;
        try {
            NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
            if ("silent".equalsIgnoreCase(mode) && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                    && nm != null && !nm.isNotificationPolicyAccessGranted()) {
                Intent i = new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return false;
            }
            if ("silent".equalsIgnoreCase(mode)) am.setRingerMode(AudioManager.RINGER_MODE_SILENT);
            else if ("vibrate".equalsIgnoreCase(mode)) am.setRingerMode(AudioManager.RINGER_MODE_VIBRATE);
            else am.setRingerMode(AudioManager.RINGER_MODE_NORMAL);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean sendMediaKey(Context ctx, String action) {
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (am == null || action == null) return false;
        int code = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE;
        if ("next".equalsIgnoreCase(action)) code = KeyEvent.KEYCODE_MEDIA_NEXT;
        else if ("previous".equalsIgnoreCase(action) || "prev".equalsIgnoreCase(action)) code = KeyEvent.KEYCODE_MEDIA_PREVIOUS;
        else if ("pause".equalsIgnoreCase(action)) code = KeyEvent.KEYCODE_MEDIA_PAUSE;
        else if ("play".equalsIgnoreCase(action)) code = KeyEvent.KEYCODE_MEDIA_PLAY;
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
        am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        return true;
    }

    private Map<String, Object> getDeviceStatus(Context ctx) {
        Map<String, Object> out = new HashMap<>();
        Intent bat = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (bat != null) {
            int level = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
            int status = bat.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
            out.put("batteryPct", scale > 0 ? (level * 100 / scale) : level);
            out.put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL);
        }
        StatFs sf = new StatFs(Environment.getDataDirectory().getPath());
        long freeGb = sf.getAvailableBytes() / (1024L * 1024L * 1024L);
        long totalGb = sf.getTotalBytes() / (1024L * 1024L * 1024L);
        out.put("freeStorageGb", freeGb);
        out.put("totalStorageGb", totalGb);

        ConnectivityManager cm = (ConnectivityManager) ctx.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo ni = cm != null ? cm.getActiveNetworkInfo() : null;
        out.put("online", ni != null && ni.isConnected());
        out.put("networkType", ni != null ? ni.getTypeName() : "Offline");
        return out;
    }

    private boolean openSystemToggle(Context ctx, String target) {
        if (target == null) return false;
        String t = target.toLowerCase(Locale.US);
        String action = Settings.ACTION_SETTINGS;
        if (t.contains("wifi") || t.contains("wi-fi")) action = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ? Settings.Panel.ACTION_WIFI : Settings.ACTION_WIFI_SETTINGS;
        else if (t.contains("bluetooth")) action = Settings.ACTION_BLUETOOTH_SETTINGS;
        else if (t.contains("airplane") || t.contains("flight")) action = Settings.ACTION_AIRPLANE_MODE_SETTINGS;
        else if (t.contains("data") || t.contains("mobile")) action = Settings.ACTION_DATA_ROAMING_SETTINGS;
        else if (t.contains("location") || t.contains("gps")) action = Settings.ACTION_LOCATION_SOURCE_SETTINGS;
        else if (t.contains("battery")) action = Settings.ACTION_BATTERY_SAVER_SETTINGS;
        else if (t.contains("nfc")) action = Settings.ACTION_NFC_SETTINGS;
        else if (t.contains("display") || t.contains("dark") || t.contains("brightness")) action = Settings.ACTION_DISPLAY_SETTINGS;
        try {
            Intent i = new Intent(action);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean openWhatsApp(Context ctx, String contact, String message) {
        try {
            String url = "https://wa.me/?text=" + Uri.encode(message != null ? message : "");
            if (contact != null && !contact.isEmpty()) {
                String num = lookupPhoneByFuzzyName(ctx, contact);
                if (num != null) {
                    String digits = num.replaceAll("[^0-9]", "");
                    if (digits.length() == 10) digits = "91" + digits;
                    url = "https://wa.me/" + digits + "?text=" + Uri.encode(message != null ? message : "");
                }
            }
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean openSms(Context ctx, String contact, String message) {
        try {
            String num = contact != null ? lookupPhoneByFuzzyName(ctx, contact) : "";
            Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(num != null ? num : "")));
            i.putExtra("sms_body", message != null ? message : "");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private boolean openUrl(Context ctx, String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            ctx.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private String lookupPhoneByFuzzyName(Context ctx, String query) {
        if (query == null) return null;
        String digits = query.replaceAll("[^0-9+]", "");
        if (digits.length() >= 7) return digits;
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null;
        double best = 0.0;
        String bestNum = null;
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, null
            );
            while (c != null && c.moveToNext()) {
                double sc = fuzzyNameScore(query.toLowerCase(Locale.US), String.valueOf(c.getString(0)).toLowerCase(Locale.US));
                if (sc > best) { best = sc; bestNum = c.getString(1); }
            }
        } catch (Exception ignored) {
        } finally {
            if (c != null) c.close();
        }
        return best >= 0.72 ? bestNum : null;
    }

    /* ---------------- Voice Recorder (.m4a -> Music/Rust) ---------------- */

    private Map<String, Object> startRecording(Context ctx) {
        Map<String, Object> out = new HashMap<>();
        if (isRecording) {
            out.put("ok", false);
            out.put("error", "Already recording");
            return out;
        }
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            out.put("ok", false);
            out.put("error", "Microphone permission required");
            return out;
        }
        try {
            String filename = "Rust_Rec_" + System.currentTimeMillis() + ".m4a";
            recorder = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ? new MediaRecorder(ctx) : new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setAudioSamplingRate(44100);

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Audio.Media.DISPLAY_NAME, filename);
                cv.put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4");
                cv.put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Rust");
                ContentResolver cr = ctx.getContentResolver();
                lastRecordingUri = cr.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv);
                lastRecordingPath = "Music/Rust/" + filename;
                recorder.setOutputFile(cr.openFileDescriptor(lastRecordingUri, "w").getFileDescriptor());
            } else {
                File dir = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), "Rust");
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, filename);
                lastRecordingPath = f.getAbsolutePath();
                lastRecordingUri = Uri.fromFile(f);
                recorder.setOutputFile(lastRecordingPath);
            }
            recorder.prepare();
            recorder.start();
            isRecording = true;
            out.put("ok", true);
            out.put("path", lastRecordingPath);
        } catch (Exception e) {
            isRecording = false;
            out.put("ok", false);
            out.put("error", e.getMessage());
        }
        return out;
    }

    private Map<String, Object> stopRecording() {
        Map<String, Object> out = new HashMap<>();
        if (!isRecording || recorder == null) {
            out.put("ok", false);
            out.put("error", "Not currently recording");
            return out;
        }
        try {
            recorder.stop();
            recorder.release();
            recorder = null;
            isRecording = false;
            out.put("ok", true);
            out.put("path", lastRecordingPath);
        } catch (Exception e) {
            isRecording = false;
            out.put("ok", false);
            out.put("error", e.getMessage());
        }
        return out;
    }

    private boolean deleteLastRecording(Context ctx) {
        try {
            if (lastRecordingUri != null) {
                if ("content".equals(lastRecordingUri.getScheme())) {
                    return ctx.getContentResolver().delete(lastRecordingUri, null, null) > 0;
                } else {
                    File f = new File(lastRecordingPath);
                    return f.exists() && f.delete();
                }
            }
        } catch (Exception ignored) {}
        return false;
    }

    /* ---------------- Phonetic + Levenshtein Fuzzy Matching ---------------- */

    private static double fuzzyNameScore(String query, String target) {
        if (query.isEmpty() || target.isEmpty()) return 0.0;
        if (target.equals(query)) return 1.0;
        if (target.startsWith(query) || target.contains(query)) return 0.90;
        String[] tokens = target.split("\\s+");
        double best = similarity(query, target);
        for (String tok : tokens) {
            double s = similarity(query, tok);
            if (s > best) best = s;
        }
        return best;
    }

    private static double similarity(String a, String b) {
        double lev = 1.0 - ((double) levenshtein(a, b) / Math.max(1, Math.max(a.length(), b.length())));
        String pa = phonetic(a), pb = phonetic(b);
        double pLev = 1.0 - ((double) levenshtein(pa, pb) / Math.max(1, Math.max(pa.length(), pb.length())));
        return Math.max(lev, pLev * 0.94);
    }

    private static String phonetic(String s) {
        return s.toLowerCase(Locale.US)
            .replaceAll("ph", "f").replaceAll("sh", "s").replaceAll("th", "t")
            .replaceAll("ck|q|c", "k").replaceAll("w", "v").replaceAll("z", "s")
            .replaceAll("[aeiouy]+", "a").replaceAll("(.)\\1+", "$1");
    }

    private static int levenshtein(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= b.length(); j++) dp[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                dp[i][j] = Math.min(Math.min(dp[i - 1][j] + 1, dp[i][j - 1] + 1), dp[i - 1][j - 1] + cost);
            }
        }
        return dp[a.length()][b.length()];
    }
}
