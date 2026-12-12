package com.rust.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/** What the assistant should say back, and whether it should go back to sleep. */
data class CommandResult(
    val reply: String,
    val ok: Boolean = true,
    val sleep: Boolean = false,
    val needsMore: Boolean = false,
    val info: Boolean = false
)

/**
 * Turns a spoken sentence into an action.
 * Supports: open <app>, call <name>, sleep/stop, flashlight, volume, time/date,
 * web search, "play/search <x> on youtube", wifi/bluetooth/settings screens.
 */
class CommandHandler(context: Context) {
    private val ctx: Context = context.applicationContext

    private val knownApps = mapOf(
        "youtube" to "com.google.android.youtube",
        "you tube" to "com.google.android.youtube",
        "whatsapp" to "com.whatsapp",
        "whats app" to "com.whatsapp",
        "playstore" to "com.android.vending",
        "play store" to "com.android.vending",
        "google play" to "com.android.vending",
        "chrome" to "com.android.chrome",
        "gmail" to "com.google.android.gm",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "instagram" to "com.instagram.android",
        "facebook" to "com.facebook.katana",
        "telegram" to "org.telegram.messenger",
        "spotify" to "com.spotify.music",
        "camera" to "",
        "settings" to "",
        "phonepe" to "com.phonepe.app",
        "paytm" to "net.one97.paytm",
        "google pay" to "com.google.android.apps.nbu.paisa.user",
        "gpay" to "com.google.android.apps.nbu.paisa.user"
    )

    private var torchOn = false

    private val brain = BrainClient(context)

    private val defaultAliases = mapOf(
        "yt" to "youtube", "insta" to "instagram", "ig" to "instagram", "fb" to "facebook", "wa" to "whatsapp",
        "whatsap" to "whatsapp", "watsapp" to "whatsapp", "tg" to "telegram", "gpay" to "google pay",
        "gmaps" to "google maps", "maps" to "google maps", "playstore" to "play store", "torch" to "flashlight"
    )

    /** Short names taught in the app chat ("yt = youtube"), shared through Flutter's SharedPreferences. */
    private fun applyAliases(text: String): String {
        val map = HashMap<String, String>(defaultAliases)
        try {
            val sp = ctx.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
            sp.getString("flutter.rust_aliases_v1", null)?.let { raw ->
                val o = org.json.JSONObject(raw)
                o.keys().forEach { k -> map[k.lowercase()] = o.getString(k).lowercase() }
            }
        } catch (_: Exception) {}
        var out = text
        for (k in map.keys.sortedByDescending { it.length }) {
            val v = map[k]!!
            if (v.split(" ").contains(k)) continue
            out = out.replace(Regex("\\b" + Regex.escape(k) + "\\b", RegexOption.IGNORE_CASE), v)
        }
        return out
    }

    /** Entry point: plans multi-part sentences, runs each step in order, and joins the replies. */
    fun handle(raw: String, p: Personality): CommandResult {
        var cleaned = raw.trim().replace(Regex("^(?:hey|hi|ok|okay)\\s+(?:rust|kite|rio)[,.!]?\\s*", RegexOption.IGNORE_CASE), "")
        cleaned = cleaned.replace(Regex("[,.!?]+\\s*$"), "")
        if (cleaned.isBlank()) return CommandResult("I didn't catch that.", ok = false)
        cleaned = applyAliases(cleaned)
        val steps = CommandPlanner.plan(cleaned)
        if (steps.size <= 1) return handleOrAsk(steps.firstOrNull() ?: cleaned, p)
        val replies = ArrayList<String>()
        var anyOk = false
        var sleep = false
        for ((i, step) in steps.withIndex()) {
            val r = handleOne(step, p)
            if (r.ok) { anyOk = true; replies.add(r.reply) } else replies.add("I could not do $step")
            if (r.sleep) { sleep = true; break }
            if (i < steps.size - 1) try { Thread.sleep(1000) } catch (_: InterruptedException) {}
        }
        return CommandResult(replies.joinToString(". "), ok = anyOk, sleep = sleep)
    }

    /** Single step; if the offline parser doesn't know it, ask Gemini (user's own key) for a short answer. */
    private fun handleOrAsk(step: String, p: Personality): CommandResult {
        val r = handleOne(step, p)
        if (r.ok || r.sleep) return r
        val ans = brain.answer(step, p)
        return if (ans != null) CommandResult(ans, ok = true, info = true) else r
    }

    private fun handleOne(raw: String, p: Personality): CommandResult {
        val text = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9\\s']"), " ").replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty()) return CommandResult("I didn't catch that.", ok = false)

        // --- sleep / stop ---
        if (Regex("^(go to )?(sleep|stop|cancel|never ?mind|quit|exit|that'?s all|bye|good ?bye)( .*)?$").matches(text) ||
            text.contains("go to sleep") || text.contains("stop listening")
        ) {
            return CommandResult(p.sleepLine, sleep = true)
        }

        // --- call ---
        Regex("^(?:please )?(?:call|phone|dial|ring)(?: up)? (.+)$").find(text)?.let {
            return callContact(it.groupValues[1].trim(), p)
        }

        // --- youtube search ---
        Regex("^(?:play|search|find|watch) (.+) on youtube$").find(text)?.let {
            return openUri("https://www.youtube.com/results?search_query=" + Uri.encode(it.groupValues[1]),
                p, "Searching YouTube")
        }

        // --- flashlight ---
        if (text.contains("flashlight") || text.contains("torch")) {
            val on = !(text.contains(" off") || text.contains("turn off") || text.contains("band"))
            return setTorch(on, p)
        }

        // --- volume ---
        if (text.contains("volume")) {
            return volume(text, p)
        }

        // --- time / date ---
        if (Regex("\\b(what'?s the time|what time|current time|time now|tell me the time)\\b").containsMatchIn(text)) {
            val t = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
            return CommandResult("It's $t.", info = true)
        }
        if (Regex("\\b(what'?s the date|today'?s date|what day|which day)\\b").containsMatchIn(text)) {
            val d = DateFormat.getDateInstance(DateFormat.FULL).format(Date())
            return CommandResult("Today is $d.", info = true)
        }

        // --- spotify ---
        Regex("^(?:play|search) (.+) on spotify$").find(text)?.let {
            return openUri("https://open.spotify.com/search/" + Uri.encode(it.groupValues[1]), p, "Playing ${it.groupValues[1]} on Spotify")
        }

        // --- timer / alarm ---
        Regex("^(?:set |start )?(?:a )?timer (?:for )?(\\d+) ?(second|seconds|sec|minute|minutes|min|hour|hours)$").find(text)?.let {
            val n = it.groupValues[1].toInt()
            val secs = when { it.groupValues[2].startsWith("h") -> n * 3600; it.groupValues[2].startsWith("m") -> n * 60; else -> n }
            return startActivitySafe(Intent(android.provider.AlarmClock.ACTION_SET_TIMER)
                .putExtra(android.provider.AlarmClock.EXTRA_LENGTH, secs)
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true), p, "Timer set for ${it.groupValues[1]} ${it.groupValues[2]}")
        }
        Regex("^(?:set )?(?:an )?alarm (?:for |at )?(\\d{1,2})(?: ?(?:[: ]) ?(\\d{2}))? ?(am|pm)?$").find(text)?.let {
            var h = it.groupValues[1].toInt()
            val m = it.groupValues[2].ifEmpty { "0" }.toInt()
            val ap = it.groupValues[3]
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h > 23 || m > 59) return CommandResult("That time doesn't look right.", ok = false)
            return startActivitySafe(Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, h)
                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, m)
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true), p, "Alarm set for %d:%02d".format(h, m))
        }

        // --- battery ---
        if (Regex("\\b(battery)\\b").containsMatchIn(text) && Regex("\\b(how much|what|level|percent|status|kitni)\\b").containsMatchIn(text)) {
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
            val lvl = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            return CommandResult("Battery is at $lvl percent.", info = true)
        }

        // --- settings screens ---
        if (text.contains("wifi") || text.contains("wi fi")) {
            return openSettings(Settings.ACTION_WIFI_SETTINGS, p, "Opening Wi-Fi settings")
        }
        if (text.contains("bluetooth")) {
            return openSettings(Settings.ACTION_BLUETOOTH_SETTINGS, p, "Opening Bluetooth settings")
        }

        // --- open app ---
        Regex("^(?:please )?(?:open|launch|start|run|kholo|khol)(?: up)? (?:the )?(.+?)(?: app)?$").find(text)?.let {
            return openApp(it.groupValues[1].trim(), p)
        }

        // --- web search ---
        Regex("^(?:search|google|look up|search for|find)(?: for)? (.+)$").find(text)?.let {
            return openUri("https://www.google.com/search?q=" + Uri.encode(it.groupValues[1]),
                p, "Searching for ${it.groupValues[1]}")
        }

        // Bare app name ("youtube", "whatsapp")
        findPackage(text)?.let { return launchPackage(it, text, p) }

        return CommandResult("Sorry, I can't do that yet.", ok = false)
    }

    // ---------------------------------------------------------------- apps

    private fun openApp(name: String, p: Personality): CommandResult {
        if (name == "camera") {
            return startActivitySafe(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), p, "Opening camera")
        }
        if (name == "settings" || name == "setting") {
            return openSettings(Settings.ACTION_SETTINGS, p, "Opening settings")
        }
        val pkg = findPackage(name)
            ?: return CommandResult("I couldn't find an app called $name.", ok = false)
        return launchPackage(pkg, name, p)
    }

    private fun launchPackage(pkg: String, spoken: String, p: Personality): CommandResult {
        val intent = ctx.packageManager.getLaunchIntentForPackage(pkg)
            ?: return CommandResult("I couldn't open $spoken.", ok = false)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            CommandResult("Opening ${labelOf(pkg) ?: spoken}.")
        } catch (e: Exception) {
            CommandResult("I couldn't open $spoken.", ok = false)
        }
    }

    private fun labelOf(pkg: String): String? = try {
        val pm = ctx.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { null }

    /** Known shortcuts first, then fuzzy match over every launchable app on the phone. */
    private fun findPackage(spoken: String): String? {
        val key = spoken.trim()
        knownApps[key]?.let { if (it.isNotEmpty() && isInstalled(it)) return it }

        val pm = ctx.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(main, 0)
        var best: String? = null
        var bestScore = 0.0
        for (ri in apps) {
            val label = ri.loadLabel(pm).toString().lowercase(Locale.US)
            val score = similarity(key, label)
            if (score > bestScore) {
                bestScore = score
                best = ri.activityInfo.packageName
            }
        }
        return if (bestScore >= 0.62) best else null
    }

    private fun isInstalled(pkg: String): Boolean =
        ctx.packageManager.getLaunchIntentForPackage(pkg) != null

    // ---------------------------------------------------------------- calls

    private fun callContact(name: String, p: Personality): CommandResult {
        // "call 9876543210"
        val digits = name.replace(" ", "")
        if (digits.matches(Regex("\\+?[0-9]{5,15}"))) return dial(digits, digits, p)

        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return CommandResult("I need contacts permission to call $name.", ok = false)
        }
        val cursor = try {
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER
                ), null, null, null
            )
        } catch (_: Exception) { null }

        var bestName: String? = null
        var bestNumber: String? = null
        var bestScore = 0.0
        cursor?.use {
            while (it.moveToNext()) {
                val n = it.getString(0) ?: continue
                val num = it.getString(1) ?: continue
                val score = similarity(name, n.lowercase(Locale.US))
                if (score > bestScore) { bestScore = score; bestName = n; bestNumber = num }
            }
        }
        if (bestName == null || bestNumber == null || bestScore < 0.62) {
            return CommandResult("I couldn't find $name in your contacts.", ok = false)
        }
        return dial(bestNumber!!, bestName!!, p)
    }

    private fun dial(number: String, label: String, p: Personality): CommandResult {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        val hasCall = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        val intent = Intent(if (hasCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent)
            CommandResult("Calling $label.")
        } catch (e: Exception) {
            CommandResult("I couldn't place the call.", ok = false)
        }
    }

    // ---------------------------------------------------------------- device controls

    private fun setTorch(on: Boolean, p: Personality): CommandResult {
        return try {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val id = cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return CommandResult("This phone has no flashlight.", ok = false)
            cm.setTorchMode(id, on)
            torchOn = on
            CommandResult(if (on) "Flashlight on." else "Flashlight off.")
        } catch (e: Exception) {
            CommandResult("I couldn't control the flashlight.", ok = false)
        }
    }

    private fun volume(text: String, p: Personality): CommandResult {
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return try {
            when {
                text.contains("max") || text.contains("full") -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, max, 0); CommandResult("Volume at maximum.")
                }
                text.contains("mute") || text.contains("zero") -> {
                    am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0); CommandResult("Muted.")
                }
                text.contains("up") || text.contains("increase") || text.contains("raise") || text.contains("louder") -> {
                    repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, 0) }
                    CommandResult("Volume up.")
                }
                text.contains("down") || text.contains("decrease") || text.contains("lower") || text.contains("reduce") -> {
                    repeat(3) { am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, 0) }
                    CommandResult("Volume down.")
                }
                else -> {
                    Regex("(\\d{1,3})").find(text)?.let {
                        val pct = it.groupValues[1].toInt().coerceIn(0, 100)
                        am.setStreamVolume(AudioManager.STREAM_MUSIC, max * pct / 100, 0)
                        CommandResult("Volume set to $pct percent.")
                    } ?: CommandResult("Say volume up, volume down, or a number.", ok = false)
                }
            }
        } catch (e: Exception) {
            CommandResult("I couldn't change the volume.", ok = false)
        }
    }

    private fun openSettings(action: String, p: Personality, say: String): CommandResult =
        startActivitySafe(Intent(action), p, say)

    private fun openUri(url: String, p: Personality, say: String): CommandResult =
        startActivitySafe(Intent(Intent.ACTION_VIEW, Uri.parse(url)), p, say)

    private fun startActivitySafe(intent: Intent, p: Personality, say: String): CommandResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent); CommandResult("$say.")
        } catch (e: Exception) {
            CommandResult("I couldn't do that.", ok = false)
        }
    }

    // ---------------------------------------------------------------- fuzzy matching

    /** 0..1 similarity: exact/contains win, otherwise Levenshtein on the normalised text. */
    private fun similarity(spoken: String, candidate: String): Double {
        val a = spoken.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]"), "").trim()
        val b = candidate.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]"), "").trim()
        if (a.isEmpty() || b.isEmpty()) return 0.0
        if (a == b) return 1.0
        val aw = a.replace(" ", ""); val bw = b.replace(" ", "")
        if (aw == bw) return 0.98
        if (a.length >= 3 && (b.startsWith(a) || b.split(" ").any { it == a })) return 0.9
        if (a.length >= 4 && b.contains(a)) return 0.8
        return 1.0 - levenshtein(aw, bw).toDouble() / maxOf(aw.length, bw.length)
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) dp[i][0] = i
        for (j in 0..b.length) dp[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            dp[i][j] = minOf(dp[i - 1][j] + 1, dp[i][j - 1] + 1, dp[i - 1][j - 1] + cost)
        }
        return dp[a.length][b.length]
    }
}
