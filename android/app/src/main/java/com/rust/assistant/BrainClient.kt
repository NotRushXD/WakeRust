package com.rust.assistant

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Optional online helper: answers questions the offline command parser doesn't know, using the user's own Gemini key from app Settings. */
class BrainClient(context: Context) {
    private val ctx = context.applicationContext

    private fun settings(): JSONObject? = try {
        val sp = ctx.getSharedPreferences("FlutterSharedPreferences", Context.MODE_PRIVATE)
        sp.getString("flutter.rust_app_settings_v4", null)?.let { JSONObject(it) }
    } catch (_: Exception) { null }

    fun hasKey(): Boolean = settings()?.optString("geminiApiKey", "")?.isNotBlank() == true

    /** Returns a short spoken answer, or null if no key / offline / error. Blocking: call off the main thread. */
    fun answer(question: String, p: Personality): String? {
        val st = settings() ?: return null
        val key = st.optString("geminiApiKey", "").trim()
        if (key.isEmpty()) return null
        val model = st.optString("geminiModel", "gemini-3.5-flash-lite").ifBlank { "gemini-3.5-flash-lite" }
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=" + URLEncoder.encode(key, "UTF-8"))
            val body = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", org.json.JSONArray().put(JSONObject().put("text",
                    "You are ${p.displayName}, a voice assistant. Reply in at most two short plain sentences, no markdown, no lists. " +
                        "Reply in the same language the user used (English, Hindi or Hinglish)."))))
                .put("contents", org.json.JSONArray().put(JSONObject().put("role", "user")
                    .put("parts", org.json.JSONArray().put(JSONObject().put("text", question)))))
                .put("generationConfig", JSONObject().put("temperature", 0.6).put("maxOutputTokens", 256))
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 8000
            c.readTimeout = 12000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode !in 200..299) return null
            val txt = c.inputStream.bufferedReader().use { it.readText() }
            val out = JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            out.replace(Regex("[*#`_]"), "").replace(Regex("\\s+"), " ").trim().ifEmpty { null }
        } catch (_: Exception) { null }
    }
}
