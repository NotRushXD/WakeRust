package com.rust.assistant;

import android.Manifest;
import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.provider.CalendarContract;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.DateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Daily briefing (default 5:00 AM) and weather-change alerts.
 * Runs from AlarmManager broadcasts, so it works while Rust is closed.
 * Weather comes from Open-Meteo (free, no key) for the location the app last synced.
 */
public final class RustBriefing {
    public static final String PREFS = "rust_briefing_v1";
    public static final String ACTION_BRIEFING = "com.rust.assistant.DAILY_BRIEFING";
    public static final String ACTION_WEATHER = "com.rust.assistant.WEATHER_CHECK";
    public static final String EXTRA_TEXT = "rust_briefing_text";

    private static final int REQ_BRIEFING = 7001;
    private static final int REQ_WEATHER = 7002;
    private static final int NOTIF_BRIEFING = 90431;
    private static final int NOTIF_WEATHER = 90432;
    private static final long WEATHER_INTERVAL_MS = 2L * 60L * 60L * 1000L;

    private RustBriefing() {}

    /* ---------------- settings ---------------- */

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean briefingEnabled(Context c) { return prefs(c).getBoolean("briefing", false); }
    public static boolean alertsEnabled(Context c) { return prefs(c).getBoolean("alerts", false); }
    public static boolean hasLocation(Context c) { return prefs(c).contains("lat") && prefs(c).contains("lon"); }

    public static void configure(Context c, boolean briefing, boolean alerts, Double lat, Double lon, String label, boolean useF) {
        SharedPreferences.Editor e = prefs(c).edit();
        e.putBoolean("briefing", briefing);
        e.putBoolean("alerts", alerts);
        e.putBoolean("useF", useF);
        if (lat != null && lon != null) {
            e.putString("lat", String.valueOf(lat));
            e.putString("lon", String.valueOf(lon));
        }
        if (label != null && !label.isEmpty()) e.putString("label", label);
        e.apply();
        restore(c);
    }

    /** (Re)creates or cancels the alarms from the saved settings. Safe to call anytime. */
    public static void restore(Context c) {
        if (briefingEnabled(c)) scheduleBriefing(c); else cancel(c, REQ_BRIEFING, ACTION_BRIEFING);
        if (alertsEnabled(c)) scheduleWeatherCheck(c, 20L * 60L * 1000L); else cancel(c, REQ_WEATHER, ACTION_WEATHER);
    }

    /* ---------------- scheduling ---------------- */

    private static PendingIntent pending(Context c, int req, String action, int extraFlags) {
        Intent i = new Intent(c, RustBriefingReceiver.class);
        i.setAction(action);
        int flags = extraFlags | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(c, req, i, flags);
    }

    private static void cancel(Context c, int req, String action) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = pending(c, req, action, PendingIntent.FLAG_NO_CREATE);
            if (am != null && pi != null) { am.cancel(pi); pi.cancel(); }
        } catch (Exception ignored) {
        }
    }

    public static void scheduleBriefing(Context c) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        Calendar t = Calendar.getInstance();
        t.set(Calendar.HOUR_OF_DAY, prefs(c).getInt("hour", 5));
        t.set(Calendar.MINUTE, prefs(c).getInt("minute", 0));
        t.set(Calendar.SECOND, 0);
        t.set(Calendar.MILLISECOND, 0);
        if (t.getTimeInMillis() <= System.currentTimeMillis() + 1000L) t.add(Calendar.DAY_OF_YEAR, 1);
        PendingIntent pi = pending(c, REQ_BRIEFING, ACTION_BRIEFING, PendingIntent.FLAG_UPDATE_CURRENT);
        long at = t.getTimeInMillis();
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (SecurityException e) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.set(AlarmManager.RTC_WAKEUP, at, pi);
        }
    }

    public static void scheduleWeatherCheck(Context c, long delayMs) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = pending(c, REQ_WEATHER, ACTION_WEATHER, PendingIntent.FLAG_UPDATE_CURRENT);
        long at = System.currentTimeMillis() + delayMs;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
        else am.set(AlarmManager.RTC_WAKEUP, at, pi);
    }

    public static void onWeatherAlarm(Context c) {
        if (!alertsEnabled(c)) return;
        scheduleWeatherCheck(c, WEATHER_INTERVAL_MS);
        try { checkWeatherChange(c); } catch (Throwable ignored) { }
    }

    public static void onBriefingAlarm(Context c) {
        if (!briefingEnabled(c)) return;
        scheduleBriefing(c); // next day first, so a failure never breaks the chain
        try { String text = buildBriefing(c); if (text != null) notifyBriefing(c, text); } catch (Throwable ignored) { }
    }

    /* ---------------- weather ---------------- */

    private static String httpGet(String url) {
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(7000);
            con.setReadTimeout(7000);
            con.setRequestMethod("GET");
            if (con.getResponseCode() != 200) return null;
            BufferedReader r = new BufferedReader(new InputStreamReader(con.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            r.close();
            return sb.toString();
        } catch (Exception e) {
            return null;
        } finally {
            if (con != null) con.disconnect();
        }
    }

    private static JSONObject fetchForecast(Context c) {
        SharedPreferences p = prefs(c);
        if (!hasLocation(c)) return null;
        String url = "https://api.open-meteo.com/v1/forecast?latitude=" + p.getString("lat", "0") + "&longitude=" + p.getString("lon", "0")
            + "&current=temperature_2m,weather_code&hourly=weather_code,precipitation_probability,temperature_2m"
            + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&timezone=auto&forecast_days=2"
            + (p.getBoolean("useF", false) ? "&temperature_unit=fahrenheit" : "");
        String body = httpGet(url);
        if (body == null) return null;
        try { return new JSONObject(body); } catch (Exception e) { return null; }
    }

    static String describe(int code) {
        switch (code) {
            case 0: return "clear sky";
            case 1: return "mostly clear";
            case 2: return "partly cloudy";
            case 3: return "overcast";
            case 45: case 48: return "foggy";
            case 51: case 53: case 55: case 56: case 57: return "drizzle";
            case 61: return "light rain";
            case 63: return "rain";
            case 65: return "heavy rain";
            case 66: case 67: return "freezing rain";
            case 71: case 73: case 75: case 77: return "snow";
            case 80: case 81: return "rain showers";
            case 82: return "heavy rain showers";
            case 85: case 86: return "snow showers";
            case 95: return "thunderstorms";
            case 96: case 99: return "thunderstorms with hail";
            default: return "unsettled weather";
        }
    }

    private static boolean isRain(int c) { return (c >= 51 && c <= 67) || (c >= 80 && c <= 82); }
    private static boolean isSnow(int c) { return (c >= 71 && c <= 77) || c == 85 || c == 86; }
    private static boolean isStorm(int c) { return c >= 95; }

    private static int currentHourIndex(JSONObject w) throws Exception {
        String now = w.getJSONObject("current").getString("time");
        String prefix = now.length() >= 13 ? now.substring(0, 13) : now;
        JSONArray times = w.getJSONObject("hourly").getJSONArray("time");
        for (int i = 0; i < times.length(); i++) if (times.getString(i).startsWith(prefix)) return i;
        return 0;
    }

    private static String weatherSentence(Context c, JSONObject w) {
        try {
            SharedPreferences p = prefs(c);
            String unit = p.getBoolean("useF", false) ? "\u00B0F" : "\u00B0C";
            String label = p.getString("label", "");
            int place = label.indexOf(" (");
            if (place > 0) label = label.substring(0, place);
            JSONObject cur = w.getJSONObject("current");
            JSONObject d = w.getJSONObject("daily");
            StringBuilder sb = new StringBuilder("Weather");
            if (!label.isEmpty()) sb.append(" in ").append(label);
            sb.append(": ").append(describe(d.getJSONArray("weather_code").getInt(0)));
            sb.append(", now ").append(Math.round(cur.getDouble("temperature_2m"))).append(unit);
            sb.append(", high ").append(Math.round(d.getJSONArray("temperature_2m_max").getDouble(0))).append(unit);
            sb.append(", low ").append(Math.round(d.getJSONArray("temperature_2m_min").getDouble(0))).append(unit);
            if (!d.getJSONArray("precipitation_probability_max").isNull(0)) {
                sb.append(". ").append(Math.round(d.getJSONArray("precipitation_probability_max").getDouble(0))).append("% chance of rain");
            }
            return sb.append(".").toString();
        } catch (Exception e) {
            return "Weather: I couldn't read today's forecast.";
        }
    }

    private static void checkWeatherChange(Context c) throws Exception {
        JSONObject w = fetchForecast(c);
        if (w == null) return;
        SharedPreferences p = prefs(c);
        boolean useF = p.getBoolean("useF", false);
        String unit = useF ? "\u00B0F" : "\u00B0C";
        JSONObject cur = w.getJSONObject("current");
        int curCode = cur.getInt("weather_code");
        double curTemp = cur.getDouble("temperature_2m");
        int idx = currentHourIndex(w);
        JSONArray codes = w.getJSONObject("hourly").getJSONArray("weather_code");
        JSONArray probs = w.getJSONObject("hourly").getJSONArray("precipitation_probability");

        String type = null;
        String message = null;
        for (int k = 1; k <= 3 && idx + k < codes.length(); k++) {
            int code = codes.getInt(idx + k);
            int prob = probs.isNull(idx + k) ? 0 : probs.getInt(idx + k);
            String when = k == 1 ? "within the hour" : "in about " + k + " hours";
            if (isStorm(code) && !isStorm(curCode)) { type = "storm"; message = "Thunderstorms are expected " + when + ". Stay safe."; break; }
            if (isSnow(code) && prob >= 50 && !isSnow(curCode)) { type = "snow"; message = "Snow is expected " + when + ". Dress warm."; break; }
            if (isRain(code) && prob >= 60 && !isRain(curCode)) { type = "rain"; message = "Rain is expected " + when + " (" + prob + "% chance). Take an umbrella."; break; }
        }

        long now = System.currentTimeMillis();
        double baseTemp = Double.longBitsToDouble(p.getLong("baseTemp", Double.doubleToLongBits(curTemp)));
        long baseAt = p.getLong("baseTempAt", 0L);
        if (baseAt == 0L || now - baseAt > 8L * 3600000L) {
            p.edit().putLong("baseTemp", Double.doubleToLongBits(curTemp)).putLong("baseTempAt", now).apply();
        } else if (type == null && Math.abs(curTemp - baseTemp) >= (useF ? 14.0 : 8.0)) {
            type = "temp";
            message = "Temperature has " + (curTemp > baseTemp ? "risen" : "dropped") + " from " + Math.round(baseTemp) + unit + " to " + Math.round(curTemp) + unit + " in the last few hours.";
            p.edit().putLong("baseTemp", Double.doubleToLongBits(curTemp)).putLong("baseTempAt", now).apply();
        }

        if (type == null) return;
        // Do not repeat the same kind of alert within 6 hours.
        if (type.equals(p.getString("lastAlertType", "")) && now - p.getLong("lastAlertAt", 0L) < 6L * 3600000L) return;
        p.edit().putString("lastAlertType", type).putLong("lastAlertAt", now).apply();
        postNotification(c, RustChannels.WEATHER, NOTIF_WEATHER, "Rust weather alert", message, message);
    }

    /* ---------------- briefing text ---------------- */

    public static String buildBriefing(Context c) {
        StringBuilder sb = new StringBuilder("Good morning! ");
        JSONObject w = fetchForecast(c);
        if (w != null) sb.append(weatherSentence(c, w));
        else sb.append(hasLocation(c) ? "I couldn't reach the weather service this morning." : "Open Rust once and sync your location so I can include the weather.");

        sb.append(" ").append(calendarSentence(c));
        sb.append(" ").append(reminderSentence(c));
        return sb.toString().replaceAll("\\s+", " ").trim();
    }

    private static String calendarSentence(Context c) {
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return "Allow calendar access in Rust to include your events.";
        }
        Cursor cur = null;
        try {
            Calendar s = Calendar.getInstance();
            s.set(Calendar.HOUR_OF_DAY, 0); s.set(Calendar.MINUTE, 0); s.set(Calendar.SECOND, 0); s.set(Calendar.MILLISECOND, 0);
            long start = s.getTimeInMillis();
            long end = start + 24L * 3600000L;
            Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
            ContentUris.appendId(b, start);
            ContentUris.appendId(b, end);
            cur = c.getContentResolver().query(b.build(),
                new String[] { CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY },
                null, null, CalendarContract.Instances.BEGIN + " ASC");
            DateFormat tf = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault());
            StringBuilder sb = new StringBuilder();
            int n = 0;
            while (cur != null && cur.moveToNext()) {
                n++;
                if (n > 6) continue;
                String title = cur.getString(0);
                if (title == null || title.trim().isEmpty()) title = "Event";
                boolean allDay = cur.getInt(2) == 1;
                sb.append(n > 1 ? "; " : "").append(allDay ? "all day" : tf.format(new Date(cur.getLong(1)))).append(" ").append(title.trim());
            }
            if (n == 0) return "No calendar events today.";
            return "Calendar (" + n + "): " + sb + (n > 6 ? "; and " + (n - 6) + " more." : ".");
        } catch (Exception e) {
            return "I couldn't read your calendar.";
        } finally {
            if (cur != null) cur.close();
        }
    }

    private static String reminderSentence(Context c) {
        try {
            SharedPreferences sp = c.getSharedPreferences(RustBackgroundService.PREFS, Context.MODE_PRIVATE);
            JSONArray arr = new JSONArray(sp.getString(RustBackgroundService.KEY_ALARMS, "[]"));
            Calendar e = Calendar.getInstance();
            e.set(Calendar.HOUR_OF_DAY, 23); e.set(Calendar.MINUTE, 59); e.set(Calendar.SECOND, 59);
            long end = e.getTimeInMillis();
            long now = System.currentTimeMillis();
            DateFormat tf = DateFormat.getTimeInstance(DateFormat.SHORT, Locale.getDefault());
            StringBuilder sb = new StringBuilder();
            int n = 0;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                long at = o.optLong("triggerAt", 0L);
                String kind = o.optString("kind", "Reminder");
                if ("Timer".equalsIgnoreCase(kind) || at < now || at > end) continue;
                n++;
                if (n > 6) continue;
                sb.append(n > 1 ? "; " : "").append(tf.format(new Date(at))).append(" ").append(o.optString("title", kind));
            }
            if (n == 0) return "No reminders or alarms left today.";
            return "Reminders (" + n + "): " + sb + ".";
        } catch (Exception ex) {
            return "";
        }
    }

    /* ---------------- notifications ---------------- */

    private static void notifyBriefing(Context c, String text) {
        postNotification(c, RustChannels.BRIEFING, NOTIF_BRIEFING, "Good morning from Rust", text, text);
    }

    private static void postNotification(Context c, String channel, int id, String title, String text, String openText) {
        try {
            RustChannels.ensure(c);
            Intent open = new Intent(c, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            open.putExtra(EXTRA_TEXT, openText);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
            PendingIntent pi = PendingIntent.getActivity(c, id, open, flags);
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, channel)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setAutoCancel(true)
                .setContentIntent(pi);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.notify(id, b.build());
        } catch (Exception ignored) {
        }
    }
}
