package com.apex.assistant.engine

import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    private const val GROQ_URL = "https://api." + "://groq.com"

    fun ask(history: List<Pair<String, String>>, imageBase64: String?): String {
        val key = BuildConfig.GROQ_KEY
        if (key.isBlank()) return "Не задан секрет GROQ_KEY в GitHub Secrets."
        return try {
            val msgs = JSONArray()
            if (imageBase64 == null) {
                msgs.put(JSONObject().put("role", "system").put("content", "Ты Apex AI — быстрый, умный и строгий ассистент, созданный Derek Stealth. Отвечай по-русски, чётко, по делу и без смайликов."))
                history.takeLast(8).forEach { (role, text) ->
                    msgs.put(JSONObject().put("role", role).put("content", text))
                }
            } else {
                val q = history.lastOrNull()?.second?.ifBlank { "Подробно опиши, что изображено на этом фото, на русском языке." } ?: "Подробно опиши, что изображено на этом фото."
                val parts = JSONArray()
                    .put(JSONObject().put("type", "text").put("text", q))
                    .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")))
                msgs.put(JSONObject().put("role", "user").put("content", parts))
            }
            val mdl = if (imageBase64 != null) "meta-llama/llama-4-scout-17b-16e-instruct" else "llama-3.3-70b-versatile"
            val payload = JSONObject().put("model", mdl).put("messages", msgs)
            val c = URL(GROQ_URL).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.setRequestProperty("Authorization", "Bearer $key")
            c.setRequestProperty("Content-Type", "application/json")
            c.connectTimeout = 10000; c.readTimeout = 25000; c.doOutput = true
            OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
            val code = c.responseCode
            val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code in 200..299) {
                JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
            } else {
                val err = JSONObject(raw).optJSONObject("error")?.optString("message") ?: "Код $code"
                "Ошибка Groq: $err"
            }
        } catch (e: Exception) {
            "Ошибка связи: ${e.localizedMessage ?: "таймаут"}"
        }
    }
}
