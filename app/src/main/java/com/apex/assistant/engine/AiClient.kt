package com.apex.assistant.engine

import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    private const val AI_URL = "https://text." + "pollinations.ai/openai"

    fun ask(history: List<Pair<String, String>>, imageBase64: String?): String {
        val models = if (imageBase64 != null) listOf("openai") else listOf("openai", "mistral", "llama")
        var lastErr = ""
        for (mdl in models) {
            try {
                val msgs = JSONArray()
                msgs.put(JSONObject().put("role", "system").put("content", "Ты Apex AI — быстрый, умный и строгий ассистент, созданный Derek Stealth. Отвечай по-русски, чётко, по делу и без смайликов."))
                val slice = if (imageBase64 != null) history.takeLast(1) else history.takeLast(6)
                slice.forEach { (role, text) -> msgs.put(JSONObject().put("role", role).put("content", text)) }
                if (imageBase64 != null) {
                    val lastIdx = msgs.length() - 1
                    val lastText = msgs.getJSONObject(lastIdx).getString("content")
                    val parts = JSONArray()
                        .put(JSONObject().put("type", "text").put("text", lastText.ifBlank { "Подробно опиши, что изображено на этом фото." }))
                        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64")))
                    msgs.getJSONObject(lastIdx).put("content", parts)
                }
                val payload = JSONObject().put("model", mdl).put("messages", msgs)
                val c = URL(AI_URL).openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.setRequestProperty("Content-Type", "application/json")
                c.connectTimeout = 10000; c.readTimeout = 25000; c.doOutput = true
                OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                val code = c.responseCode
                val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code in 200..299 && raw.trim().startsWith("{")) {
                    return JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
                }
                lastErr = "Код $code"
            } catch (e: Exception) {
                lastErr = e.localizedMessage ?: "таймаут"
            }
        }
        return "Сервер временно недоступен ($lastErr). Попробуйте ещё раз."
    }
}
