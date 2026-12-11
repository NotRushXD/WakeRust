package com.rust.assistant;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import androidx.core.app.NotificationCompat;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Gmail for Rust: sign-in (Google OAuth, PKCE, loopback redirect), inbox watching with
 * important / urgent detection, notifications, and sending mail.
 *
 * Rust never sends anything on its own: send() refuses to run unless the caller passes
 * confirmed = true, and the app only does that after you say yes to a drafted message.
 *
 * Needs a Google "Desktop app" OAuth client (client id + secret) that you create once in
 * Google Cloud Console (see README). Scopes: gmail.readonly and gmail.send only.
 * Tokens are encrypted with an Android Keystore key.
 */
public final class RustGmail {
    public static final String PREFS = "rust_gmail_v1";
    public static final String ACTION_POLL = "com.rust.assistant.GMAIL_POLL";
    public static final String EXTRA_OPEN = "rust_open_mail";
    public static final String EXTRA_ALERT_ID = "rust_open_mail_id";

    private static final int REQ_POLL = 7101;
    private static final int NOTIF_BASE = 91000;
    private static final int NOTIF_SUMMARY = 91999;
    private static final String SCOPE = "https://www.googleapis.com/auth/gmail.readonly https://www.googleapis.com/auth/gmail.send";
    private static final String KEY_ALIAS = "rust_gmail_key_v1";
    private static final String API = "https://gmail.googleapis.com/gmail/v1/users/me";
    private static final int MAX_ALERTS = 60;
    private static final int MAX_SEEN = 500;

    private static final Object POLL_LOCK = new Object();
    private static final Object TOKEN_LOCK = new Object();

    private RustGmail() {}

    /* ---------------- tiny helpers ---------------- */

    public static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String b64(byte[] b) { return Base64.encodeToString(b, Base64.NO_WRAP); }
    private static byte[] unb64(String s) { return Base64.decode(s, Base64.NO_WRAP); }
    private static String b64url(byte[] b) { return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_WRAP | Base64.NO_PADDING); }

    private static String enc(String v) { return URLEncoder.encode(v == null ? "" : v).replace("+", "%20"); }

    /* ---------------- encrypted storage for tokens ---------------- */

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (!ks.containsAlias(KEY_ALIAS)) {
            KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            kg.init(new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
            return kg.generateKey();
        }
        return (SecretKey) ks.getKey(KEY_ALIAS, null);
    }

    private static String seal(String plain) {
        if (plain == null) return "";
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key());
            byte[] ct = c.doFinal(plain.getBytes("UTF-8"));
            return "e1:" + b64(c.getIV()) + ":" + b64(ct);
        } catch (Exception e) {
            return "p0:" + plain; // Keystore unavailable: still private to the app
        }
    }

    private static String unseal(String s) {
        if (s == null || s.isEmpty()) return "";
        try {
            if (s.startsWith("p0:")) return s.substring(3);
            if (!s.startsWith("e1:")) return s;
            String[] parts = s.split(":");
            if (parts.length != 3) return "";
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, unb64(parts[1])));
            return new String(c.doFinal(unb64(parts[2])), "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    private static void putSecret(Context c, String k, String v) { prefs(c).edit().putString(k, seal(v)).apply(); }
    private static String getSecret(Context c, String k) { return unseal(prefs(c).getString(k, "")); }

    /* ---------------- settings ---------------- */

    public static boolean connected(Context c) { return !getSecret(c, "refresh").isEmpty(); }
    public static boolean watching(Context c) { return prefs(c).getBoolean("watching", false); }
    public static int intervalMin(Context c) { return Math.max(5, prefs(c).getInt("interval", 10)); }
    public static String accountEmail(Context c) { return prefs(c).getString("account", ""); }

    public static void saveConfig(Context c, String clientId, String clientSecret, String vip, Integer interval) {
        SharedPreferences.Editor e = prefs(c).edit();
        if (clientId != null) e.putString("clientId", clientId.trim());
        if (vip != null) e.putString("vip", vip.trim());
        if (interval != null) e.putInt("interval", Math.max(5, interval));
        e.apply();
        if (clientSecret != null && !clientSecret.trim().isEmpty()) putSecret(c, "clientSecret", clientSecret.trim());
        restore(c);
    }

    public static JSONObject status(Context c) {
        JSONObject o = new JSONObject();
        try {
            SharedPreferences p = prefs(c);
            o.put("connected", connected(c));
            o.put("account", accountEmail(c));
            o.put("watching", watching(c));
            o.put("interval", intervalMin(c));
            o.put("clientId", p.getString("clientId", ""));
            o.put("hasSecret", !getSecret(c, "clientSecret").isEmpty());
            o.put("vip", p.getString("vip", ""));
            o.put("lastSync", p.getLong("lastSync", 0L));
            o.put("lastError", p.getString("lastError", ""));
            o.put("needsReconnect", p.getBoolean("needsReconnect", false));
            o.put("unread", unreadCount(c));
        } catch (Exception ignored) {
        }
        return o;
    }

    public static void setWatching(Context c, boolean on) {
        prefs(c).edit().putBoolean("watching", on).apply();
        restore(c);
    }

    /* ---------------- HTTP ---------------- */

    private static final class Resp {
        int code;
        String body = "";
    }

    private static Resp http(String method, String url, String body, String contentType, String bearer) {
        Resp r = new Resp();
        HttpURLConnection con = null;
        try {
            con = (HttpURLConnection) new URL(url).openConnection();
            con.setConnectTimeout(8000);
            con.setReadTimeout(9000);
            con.setRequestMethod(method);
            if (bearer != null) con.setRequestProperty("Authorization", "Bearer " + bearer);
            con.setRequestProperty("Accept", "application/json");
            if (body != null) {
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", contentType == null ? "application/json" : contentType);
                OutputStream os = con.getOutputStream();
                os.write(body.getBytes("UTF-8"));
                os.close();
            }
            r.code = con.getResponseCode();
            InputStream is = r.code >= 400 ? con.getErrorStream() : con.getInputStream();
            if (is != null) {
                BufferedReader br = new BufferedReader(new InputStreamReader(is, "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line).append('\n');
                br.close();
                r.body = sb.toString();
            }
        } catch (Exception e) {
            r.code = -1;
            r.body = String.valueOf(e.getMessage());
        } finally {
            if (con != null) con.disconnect();
        }
        return r;
    }

    private static JSONObject json(String s) {
        try { return new JSONObject(s); } catch (Exception e) { return new JSONObject(); }
    }

    /* ---------------- sign-in (OAuth 2.0, PKCE, loopback redirect) ---------------- */

    /** Blocks up to 3 minutes while the user signs in in the browser. Call from a background thread. */
    public static JSONObject signIn(Context c, String clientId, String clientSecret) {
        JSONObject out = new JSONObject();
        ServerSocket server = null;
        try {
            if (clientId == null || clientId.trim().isEmpty() || clientSecret == null || clientSecret.trim().isEmpty()) {
                return fail(out, "missing_client");
            }
            clientId = clientId.trim();
            clientSecret = clientSecret.trim();
            SecureRandom rnd = new SecureRandom();
            byte[] vb = new byte[48];
            rnd.nextBytes(vb);
            String verifier = b64url(vb);
            String challenge = b64url(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes("US-ASCII")));
            byte[] sb = new byte[16];
            rnd.nextBytes(sb);
            String state = b64url(sb);

            server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
            String redirect = "http://127.0.0.1:" + server.getLocalPort();
            String authUrl = "https://accounts.google.com/o/oauth2/v2/auth"
                + "?client_id=" + enc(clientId)
                + "&redirect_uri=" + enc(redirect)
                + "&response_type=code"
                + "&scope=" + enc(SCOPE)
                + "&code_challenge=" + challenge
                + "&code_challenge_method=S256"
                + "&access_type=offline&prompt=consent"
                + "&state=" + state;

            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(authUrl));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);

            String code = null;
            String error = null;
            long deadline = System.currentTimeMillis() + 180000L;
            while (code == null && error == null) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) return fail(out, "timeout");
                server.setSoTimeout((int) Math.min(left, 30000L));
                Socket s;
                try {
                    s = server.accept();
                } catch (java.net.SocketTimeoutException te) {
                    continue;
                }
                try {
                    s.setSoTimeout(5000);
                    BufferedReader br = new BufferedReader(new InputStreamReader(s.getInputStream(), "UTF-8"));
                    String line = br.readLine();
                    String page;
                    if (line != null && line.startsWith("GET /?")) {
                        String q = line.substring(6);
                        int sp = q.indexOf(' ');
                        if (sp > 0) q = q.substring(0, sp);
                        String gotState = null;
                        for (String kv : q.split("&")) {
                            int eq = kv.indexOf('=');
                            if (eq < 0) continue;
                            String k = kv.substring(0, eq);
                            String v = URLDecoder.decode(kv.substring(eq + 1), "UTF-8");
                            if (k.equals("code")) code = v;
                            else if (k.equals("error")) error = v;
                            else if (k.equals("state")) gotState = v;
                        }
                        if (code != null && !state.equals(gotState)) { code = null; error = "state_mismatch"; }
                        page = error == null
                            ? "Rust is now connected to Gmail. You can go back to the Rust app."
                            : "Rust could not connect to Gmail (" + error + "). Go back to Rust and try again.";
                    } else {
                        page = "Waiting for Google sign-in...";
                    }
                    byte[] pb = ("<html><head><meta name='viewport' content='width=device-width,initial-scale=1'></head>"
                        + "<body style='font-family:sans-serif;background:#070b12;color:#fff;text-align:center;padding:48px 20px'>"
                        + "<h2 style='color:#ff4666'>RUST</h2><p>" + page + "</p></body></html>").getBytes("UTF-8");
                    OutputStream os = s.getOutputStream();
                    os.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + pb.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
                    os.write(pb);
                    os.flush();
                } catch (Exception ignored) {
                } finally {
                    try { s.close(); } catch (Exception ignored) { }
                }
            }
            if (error != null) return fail(out, error.equals("access_denied") ? "denied" : error);

            Resp t = http("POST", "https://oauth2.googleapis.com/token",
                "code=" + enc(code) + "&client_id=" + enc(clientId) + "&client_secret=" + enc(clientSecret)
                    + "&code_verifier=" + enc(verifier) + "&redirect_uri=" + enc(redirect) + "&grant_type=authorization_code",
                "application/x-www-form-urlencoded", null);
            JSONObject tj = json(t.body);
            if (t.code != 200 || tj.optString("access_token").isEmpty()) {
                return fail(out, "token_" + t.code + ":" + tj.optString("error_description", tj.optString("error", "")));
            }
            if (tj.optString("refresh_token").isEmpty()) return fail(out, "no_refresh");
            String granted = tj.optString("scope", "");
            if (!granted.contains("gmail.send") || !granted.contains("gmail.readonly")) return fail(out, "scope_missing");

            prefs(c).edit().putString("clientId", clientId).putBoolean("needsReconnect", false).putString("lastError", "").apply();
            putSecret(c, "clientSecret", clientSecret);
            putSecret(c, "refresh", tj.getString("refresh_token"));
            putSecret(c, "access", tj.getString("access_token"));
            prefs(c).edit().putLong("expiry", System.currentTimeMillis() + tj.optLong("expires_in", 3600L) * 1000L).apply();

            Resp pr = http("GET", API + "/profile", null, null, tj.getString("access_token"));
            String mail = json(pr.body).optString("emailAddress", "");
            prefs(c).edit().putString("account", mail).putBoolean("baselined", false).putString("seen", "[]").apply();
            out.put("ok", true);
            out.put("account", mail);
            bringToFront(c);
            return out;
        } catch (Exception e) {
            return fail(out, "error:" + e.getMessage());
        } finally {
            try { if (server != null) server.close(); } catch (Exception ignored) { }
        }
    }

    private static JSONObject fail(JSONObject o, String reason) {
        try { o.put("ok", false); o.put("reason", reason); } catch (Exception ignored) { }
        return o;
    }

    private static void bringToFront(Context c) {
        try {
            Intent i = new Intent(c, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            c.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    public static void signOut(Context c) {
        try {
            String tok = getSecret(c, "refresh");
            if (!tok.isEmpty()) http("POST", "https://oauth2.googleapis.com/revoke", "token=" + enc(tok), "application/x-www-form-urlencoded", null);
        } catch (Exception ignored) {
        }
        prefs(c).edit().remove("refresh").remove("access").remove("expiry").remove("account")
            .putBoolean("watching", false).putBoolean("baselined", false).putString("seen", "[]").putString("alerts", "[]")
            .putBoolean("needsReconnect", false).apply();
        cancel(c);
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancelAll();
        } catch (Exception ignored) {
        }
    }

    /** Returns a valid access token, refreshing it when needed. Null when signed out or the grant is gone. */
    private static String accessToken(Context c) {
        synchronized (TOKEN_LOCK) {
            SharedPreferences p = prefs(c);
            String refresh = getSecret(c, "refresh");
            if (refresh.isEmpty()) return null;
            String access = getSecret(c, "access");
            if (!access.isEmpty() && p.getLong("expiry", 0L) > System.currentTimeMillis() + 60000L) return access;
            Resp r = http("POST", "https://oauth2.googleapis.com/token",
                "client_id=" + enc(p.getString("clientId", "")) + "&client_secret=" + enc(getSecret(c, "clientSecret"))
                    + "&refresh_token=" + enc(refresh) + "&grant_type=refresh_token",
                "application/x-www-form-urlencoded", null);
            JSONObject j = json(r.body);
            if (r.code == 200 && !j.optString("access_token").isEmpty()) {
                putSecret(c, "access", j.optString("access_token"));
                p.edit().putLong("expiry", System.currentTimeMillis() + j.optLong("expires_in", 3600L) * 1000L).putBoolean("needsReconnect", false).apply();
                return j.optString("access_token");
            }
            if (r.code == 400 || r.code == 401) {
                // Google revoked or expired the grant (Testing-mode projects expire after 7 days).
                prefs(c).edit().remove("refresh").remove("access").putBoolean("needsReconnect", true)
                    .putString("lastError", "Google sign-in expired. Reconnect Gmail.").apply();
                notifyReconnect(c);
            } else {
                prefs(c).edit().putString("lastError", "Network problem (" + r.code + ")").apply();
            }
            return null;
        }
    }

    /* ---------------- alerts store ---------------- */

    private static JSONArray loadArr(Context c, String key) {
        try { return new JSONArray(prefs(c).getString(key, "[]")); } catch (Exception e) { return new JSONArray(); }
    }

    public static synchronized JSONArray alerts(Context c) { return loadArr(c, "alerts"); }

    public static int unreadCount(Context c) {
        JSONArray a = loadArr(c, "alerts");
        int n = 0;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && !o.optBoolean("read", false)) n++;
        }
        return n;
    }

    public static synchronized void updateAlerts(Context c, Set<String> ids, boolean all, String field, boolean value, boolean remove) {
        JSONArray a = loadArr(c, "alerts");
        JSONArray out = new JSONArray();
        try {
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                boolean hit = all || (ids != null && ids.contains(o.optString("id")));
                if (hit && remove) continue;
                if (hit) o.put(field, value);
                out.put(o);
            }
        } catch (Exception ignored) {
        }
        prefs(c).edit().putString("alerts", out.toString()).apply();
    }

    public static synchronized JSONObject findAlert(Context c, String id) {
        JSONArray a = loadArr(c, "alerts");
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null && o.optString("id").equals(id)) return o;
        }
        return null;
    }

    private static synchronized void addAlerts(Context c, List<JSONObject> fresh) {
        JSONArray a = loadArr(c, "alerts");
        List<JSONObject> all = new ArrayList<JSONObject>();
        for (JSONObject f : fresh) all.add(f);
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) all.add(o);
        }
        JSONArray out = new JSONArray();
        for (int i = 0; i < all.size() && i < MAX_ALERTS; i++) out.put(all.get(i));
        prefs(c).edit().putString("alerts", out.toString()).apply();
    }

    /* ---------------- classification ---------------- */

    private static final String[] CRITICAL = {
        "urgent", "asap", "immediately", "action required", "action needed", "final notice", "security alert",
        "suspicious", "unauthorized", "unusual sign-in", "unusual activity", "new sign-in", "payment failed", "payment declined",
        "overdue", "past due", "account suspended", "account locked", "emergency", "time-sensitive", "time sensitive",
        "respond by", "response required", "reply needed", "need your response", "need your reply", "due today", "due tomorrow",
        "deadline", "interview", "offer letter"
    };
    private static final String[] IMPORTANT = {
        "invoice", "payment", "bank", "appointment", "meeting", "schedule", "confirm", "approval", "approve", "contract",
        "application", "booking", "ticket", "please review", "can you", "could you", "reminder", "your account", "verification",
        "verify", "otp", "password", "statement", "tax", "salary", "certificate", "result", "documents"
    };
    private static final String[] PROMO = {
        "unsubscribe", "% off", "sale ends", "limited time", "newsletter", "deal of the day", "coupon", "discount",
        "special offer", "flash sale", "exclusive offer", "shop now", "buy now", "cashback", "free trial", "webinar"
    };
    private static final String[] BULK_SENDER = {
        "noreply", "no-reply", "donotreply", "do-not-reply", "newsletter", "marketing", "mailer", "promo", "offers@", "deals@"
    };

    private static boolean hasAny(String text, String[] words) {
        for (String w : words) if (text.contains(w)) return true;
        return false;
    }

    /** Returns "urgent", "important" or null (not worth interrupting you for). */
    static String classify(Context c, String from, String subject, String snippet, JSONArray labels) {
        String text = (subject + " " + snippet).toLowerCase(Locale.ROOT);
        String f = from.toLowerCase(Locale.ROOT);
        boolean critical = hasAny(text, CRITICAL);
        boolean promo = hasAny(text, PROMO);
        boolean bulk = hasAny(f, BULK_SENDER);
        boolean gmailImportant = false;
        for (int i = 0; labels != null && i < labels.length(); i++) {
            if ("IMPORTANT".equals(labels.optString(i))) gmailImportant = true;
        }
        boolean vip = false;
        String vipList = prefs(c).getString("vip", "");
        for (String v : vipList.split(",")) {
            v = v.trim().toLowerCase(Locale.ROOT);
            if (v.length() >= 3 && (f.contains(v) || text.contains(v))) vip = true;
        }
        if (vip) return critical ? "urgent" : "important";
        if (promo && !critical) return null;
        if (critical && !(bulk && promo)) return "urgent";
        boolean kw = hasAny(text, IMPORTANT);
        if (bulk && !kw) return null;
        if (gmailImportant || kw) return "important";
        return null;
    }

    /* ---------------- parsing helpers ---------------- */

    static String decodeEntities(String s) {
        if (s == null) return "";
        return s.replace("&#39;", "'").replace("&quot;", "\"").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">");
    }

    private static String header(JSONObject payload, String name) {
        JSONArray h = payload == null ? null : payload.optJSONArray("headers");
        for (int i = 0; h != null && i < h.length(); i++) {
            JSONObject o = h.optJSONObject(i);
            if (o != null && name.equalsIgnoreCase(o.optString("name"))) return o.optString("value", "");
        }
        return "";
    }

    static String addressOf(String header) {
        if (header == null) return "";
        int lt = header.lastIndexOf('<');
        int gt = header.lastIndexOf('>');
        if (lt >= 0 && gt > lt) return header.substring(lt + 1, gt).trim();
        return header.trim();
    }

    static String nameOf(String header) {
        if (header == null) return "";
        int lt = header.lastIndexOf('<');
        String n = lt > 0 ? header.substring(0, lt) : header;
        n = n.replace("\"", "").trim();
        if (n.isEmpty()) n = addressOf(header);
        int at = n.indexOf('@');
        if (n.equals(addressOf(header)) && at > 0) n = n.substring(0, at);
        return n;
    }

    private static JSONObject fetchMeta(String token, String id) {
        Resp r = http("GET", API + "/messages/" + id + "?format=metadata&metadataHeaders=From&metadataHeaders=Subject"
            + "&metadataHeaders=Message-ID&metadataHeaders=Reply-To&metadataHeaders=References", null, null, token);
        return r.code == 200 ? json(r.body) : null;
    }

    private static JSONObject toAlert(Context c, JSONObject m, String level) throws Exception {
        JSONObject payload = m.optJSONObject("payload");
        String from = header(payload, "From");
        String reply = header(payload, "Reply-To");
        JSONObject a = new JSONObject();
        a.put("id", m.optString("id"));
        a.put("threadId", m.optString("threadId"));
        a.put("from", nameOf(from));
        a.put("fromEmail", addressOf(from));
        a.put("replyTo", addressOf(reply.isEmpty() ? from : reply));
        a.put("subject", header(payload, "Subject").isEmpty() ? "(no subject)" : header(payload, "Subject"));
        a.put("snippet", decodeEntities(m.optString("snippet")));
        a.put("date", Long.parseLong(m.optString("internalDate", "0").isEmpty() ? "0" : m.optString("internalDate", "0")));
        a.put("level", level);
        a.put("at", System.currentTimeMillis());
        a.put("read", false);
        a.put("announced", false);
        a.put("msgId", header(payload, "Message-ID"));
        a.put("refs", header(payload, "References"));
        return a;
    }

    /* ---------------- polling ---------------- */

    /** Looks for new important mail. When notify is true, new alerts also post notifications. */
    public static JSONObject poll(Context c, boolean notify) {
        synchronized (POLL_LOCK) {
            JSONObject out = new JSONObject();
            JSONArray fresh = new JSONArray();
            try {
                out.put("ok", false);
                out.put("newAlerts", fresh);
                if (!connected(c)) { out.put("reason", "not_connected"); return out; }
                String token = accessToken(c);
                if (token == null) { out.put("reason", "auth"); return out; }

                Resp list = http("GET", API + "/messages?maxResults=25&q="
                    + enc("in:inbox is:unread newer_than:3d -category:promotions -category:social -category:forums"), null, null, token);
                if (list.code != 200) {
                    prefs(c).edit().putString("lastError", "Gmail error " + list.code).apply();
                    out.put("reason", "http_" + list.code);
                    return out;
                }
                JSONArray msgs = json(list.body).optJSONArray("messages");
                SharedPreferences p = prefs(c);
                boolean baselined = p.getBoolean("baselined", false);
                JSONArray seenArr = loadArr(c, "seen");
                Set<String> seen = new HashSet<String>();
                for (int i = 0; i < seenArr.length(); i++) seen.add(seenArr.optString(i));

                List<JSONObject> found = new ArrayList<JSONObject>();
                List<String> newIds = new ArrayList<String>();
                for (int i = 0; msgs != null && i < msgs.length(); i++) {
                    String id = msgs.getJSONObject(i).optString("id");
                    if (id.isEmpty() || seen.contains(id)) continue;
                    newIds.add(id);
                    if (!baselined) continue; // first sync only learns what is already there
                    JSONObject m = fetchMeta(token, id);
                    if (m == null) { newIds.remove(id); continue; } // try again next time
                    JSONObject payload = m.optJSONObject("payload");
                    String level = classify(c, header(payload, "From"), header(payload, "Subject"),
                        decodeEntities(m.optString("snippet")), m.optJSONArray("labelIds"));
                    if (level != null) found.add(toAlert(c, m, level));
                }

                for (String id : newIds) seenArr.put(id);
                JSONArray trimmed = new JSONArray();
                int start = Math.max(0, seenArr.length() - MAX_SEEN);
                for (int i = start; i < seenArr.length(); i++) trimmed.put(seenArr.optString(i));
                p.edit().putString("seen", trimmed.toString()).putBoolean("baselined", true)
                    .putLong("lastSync", System.currentTimeMillis()).putString("lastError", "").apply();

                if (!found.isEmpty()) {
                    addAlerts(c, found);
                    for (JSONObject a : found) fresh.put(a);
                    if (notify) notifyAlerts(c, found);
                }
                out.put("ok", true);
                return out;
            } catch (Exception e) {
                try { out.put("reason", "error:" + e.getMessage()); } catch (Exception ignored) { }
                return out;
            }
        }
    }

    /* ---------------- notifications ---------------- */

    private static PendingIntent openIntent(Context c, int req, String alertId) {
        Intent open = new Intent(c, MainActivity.class);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        open.putExtra(EXTRA_OPEN, true);
        if (alertId != null) open.putExtra(EXTRA_ALERT_ID, alertId);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getActivity(c, req, open, flags);
    }

    private static void notifyAlerts(Context c, List<JSONObject> list) {
        try {
            RustChannels.ensure(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            int shown = 0;
            for (JSONObject a : list) {
                if (shown >= 4) break;
                boolean urgent = "urgent".equals(a.optString("level"));
                String who = a.optString("from", "someone");
                String title = (urgent ? "Urgent email from " : "Important email from ") + who;
                String text = a.optString("subject") + (a.optString("snippet").isEmpty() ? "" : " - " + a.optString("snippet"));
                int id = NOTIF_BASE + (Math.abs(a.optString("id").hashCode()) % 900);
                NotificationCompat.Builder pub = new NotificationCompat.Builder(c, urgent ? RustChannels.EMAIL_URGENT : RustChannels.EMAIL)
                    .setSmallIcon(android.R.drawable.ic_dialog_email)
                    .setContentTitle(urgent ? "Urgent email" : "Important email")
                    .setContentText("Open Rust to read it");
                NotificationCompat.Builder b = new NotificationCompat.Builder(c, urgent ? RustChannels.EMAIL_URGENT : RustChannels.EMAIL)
                    .setSmallIcon(android.R.drawable.ic_dialog_email)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(new NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(urgent ? NotificationCompat.PRIORITY_MAX : NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_EMAIL)
                    .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                    .setPublicVersion(pub.build())
                    .setAutoCancel(true)
                    .setContentIntent(openIntent(c, id, a.optString("id")));
                nm.notify(id, b.build());
                shown++;
            }
            if (list.size() > shown) {
                String t = (list.size() - shown) + " more important emails";
                NotificationCompat.Builder b = new NotificationCompat.Builder(c, RustChannels.EMAIL)
                    .setSmallIcon(android.R.drawable.ic_dialog_email)
                    .setContentTitle("Rust: " + t)
                    .setContentText("Open Rust to see them")
                    .setAutoCancel(true)
                    .setContentIntent(openIntent(c, NOTIF_SUMMARY, null));
                nm.notify(NOTIF_SUMMARY, b.build());
            }
        } catch (Exception ignored) {
        }
    }

    private static void notifyReconnect(Context c) {
        try {
            RustChannels.ensure(c);
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm == null) return;
            NotificationCompat.Builder b = new NotificationCompat.Builder(c, RustChannels.EMAIL)
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle("Rust lost its Gmail sign-in")
                .setContentText("Open Rust and reconnect Gmail so I can keep watching your inbox.")
                .setAutoCancel(true)
                .setContentIntent(openIntent(c, NOTIF_SUMMARY - 1, null));
            nm.notify(NOTIF_SUMMARY - 1, b.build());
        } catch (Exception ignored) {
        }
    }

    /* ---------------- scheduling ---------------- */

    private static PendingIntent pending(Context c, int flags) {
        Intent i = new Intent(c, RustGmailReceiver.class);
        i.setAction(ACTION_POLL);
        int f = flags | (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M ? PendingIntent.FLAG_IMMUTABLE : 0);
        return PendingIntent.getBroadcast(c, REQ_POLL, i, f);
    }

    public static void cancel(Context c) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            PendingIntent pi = pending(c, PendingIntent.FLAG_NO_CREATE);
            if (am != null && pi != null) { am.cancel(pi); pi.cancel(); }
        } catch (Exception ignored) {
        }
    }

    public static void schedule(Context c, long delayMs) {
        try {
            AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = pending(c, PendingIntent.FLAG_UPDATE_CURRENT);
            long at = System.currentTimeMillis() + delayMs;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi);
            else am.set(AlarmManager.RTC_WAKEUP, at, pi);
        } catch (Exception ignored) {
        }
    }

    /** Starts the polling chain when watching is on (and not already scheduled), stops it otherwise. */
    public static void restore(Context c) {
        try {
            if (watching(c) && connected(c)) {
                if (pending(c, PendingIntent.FLAG_NO_CREATE) == null) schedule(c, 60000L);
            } else {
                cancel(c);
            }
        } catch (Exception ignored) {
        }
    }

    public static void onPollAlarm(Context c) {
        if (!watching(c) || !connected(c)) return;
        schedule(c, intervalMin(c) * 60000L); // next one first, so a failure never breaks the chain
        poll(c, true);
    }

    /* ---------------- reading ---------------- */

    private static String textOf(JSONObject part, boolean wantHtml) {
        if (part == null) return "";
        String mime = part.optString("mimeType");
        JSONObject body = part.optJSONObject("body");
        if (body != null && !body.optString("data").isEmpty() && (wantHtml ? mime.equals("text/html") : mime.equals("text/plain"))) {
            try { return new String(Base64.decode(body.optString("data"), Base64.URL_SAFE), "UTF-8"); } catch (Exception ignored) { }
        }
        JSONArray parts = part.optJSONArray("parts");
        for (int i = 0; parts != null && i < parts.length(); i++) {
            String t = textOf(parts.optJSONObject(i), wantHtml);
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    /** The readable text of one email (for reading aloud). */
    public static JSONObject read(Context c, String id) {
        JSONObject out = new JSONObject();
        try {
            String token = accessToken(c);
            if (token == null) return fail(out, "auth");
            Resp r = http("GET", API + "/messages/" + enc(id) + "?format=full", null, null, token);
            if (r.code != 200) return fail(out, "http_" + r.code);
            JSONObject m = json(r.body);
            JSONObject payload = m.optJSONObject("payload");
            String body = textOf(payload, false);
            if (body.isEmpty()) {
                body = textOf(payload, true).replaceAll("(?is)<(script|style).*?</\\1>", " ").replaceAll("(?s)<[^>]+>", " ");
                body = decodeEntities(body).replace("&nbsp;", " ");
            }
            // Drop quoted earlier messages and long signatures.
            int cut = body.indexOf("\nOn ");
            if (cut > 40 && body.indexOf(" wrote:", cut) > 0) body = body.substring(0, cut);
            body = body.replaceAll("(?m)^>.*$", " ").replaceAll("\\s+", " ").trim();
            if (body.length() > 1400) body = body.substring(0, 1400) + "...";
            out.put("ok", true);
            out.put("from", nameOf(header(payload, "From")));
            out.put("subject", header(payload, "Subject"));
            out.put("body", body.isEmpty() ? decodeEntities(m.optString("snippet")) : body);
            return out;
        } catch (Exception e) {
            return fail(out, "error:" + e.getMessage());
        }
    }

    /* ---------------- sending ---------------- */

    private static String clean(String s) {
        return s == null ? "" : s.replaceAll("[\\r\\n]+", " ").trim();
    }

    private static boolean validEmail(String s) {
        return s != null && s.matches("^[A-Za-z0-9._%+'\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}$");
    }

    private static String encodeHeader(String s) throws Exception {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) > 126) return "=?UTF-8?B?" + b64(s.getBytes("UTF-8")) + "?=";
        }
        return s;
    }

    private static JSONObject sendRaw(Context c, String to, String subject, String body, String threadId, String inReplyTo, String refs) {
        JSONObject out = new JSONObject();
        try {
            to = clean(to);
            if (!validEmail(to)) return fail(out, "bad_address");
            if (body == null || body.trim().isEmpty()) return fail(out, "empty");
            String token = accessToken(c);
            if (token == null) return fail(out, "auth");
            StringBuilder m = new StringBuilder();
            m.append("To: ").append(to).append("\r\n");
            m.append("Subject: ").append(encodeHeader(clean(subject))).append("\r\n");
            if (inReplyTo != null && !clean(inReplyTo).isEmpty()) {
                m.append("In-Reply-To: ").append(clean(inReplyTo)).append("\r\n");
                String r = clean(refs);
                m.append("References: ").append(r.isEmpty() ? clean(inReplyTo) : r + " " + clean(inReplyTo)).append("\r\n");
            }
            m.append("MIME-Version: 1.0\r\n");
            m.append("Content-Type: text/plain; charset=UTF-8\r\n");
            m.append("Content-Transfer-Encoding: base64\r\n\r\n");
            m.append(Base64.encodeToString(body.getBytes("UTF-8"), Base64.CRLF));
            JSONObject req = new JSONObject();
            req.put("raw", b64url(m.toString().getBytes("UTF-8")));
            if (threadId != null && !threadId.isEmpty()) req.put("threadId", threadId);
            Resp r = http("POST", API + "/messages/send", req.toString(), "application/json", token);
            if (r.code == 200) {
                out.put("ok", true);
                out.put("id", json(r.body).optString("id"));
                return out;
            }
            if (r.code == 403) return fail(out, "forbidden");
            return fail(out, "http_" + r.code);
        } catch (Exception e) {
            return fail(out, "error:" + e.getMessage());
        }
    }

    /** Replies on the same thread. Refuses to run unless the user confirmed the draft. */
    public static JSONObject sendReply(Context c, String alertId, String body, boolean confirmed) {
        if (!confirmed) return fail(new JSONObject(), "not_confirmed");
        JSONObject a = findAlert(c, alertId);
        if (a == null) return fail(new JSONObject(), "unknown_mail");
        String subject = a.optString("subject", "");
        if (!subject.toLowerCase(Locale.ROOT).startsWith("re:")) subject = "Re: " + subject;
        return sendRaw(c, a.optString("replyTo", a.optString("fromEmail")), subject, body,
            a.optString("threadId"), a.optString("msgId"), a.optString("refs"));
    }

    /** Sends a new email. Refuses to run unless the user confirmed the draft. */
    public static JSONObject sendNew(Context c, String to, String subject, String body, boolean confirmed) {
        if (!confirmed) return fail(new JSONObject(), "not_confirmed");
        return sendRaw(c, to, subject == null || subject.trim().isEmpty() ? "Message" : subject, body, null, null, null);
    }
}
