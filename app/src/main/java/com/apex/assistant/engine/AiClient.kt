package com.apex.assistant.engine

import android.util.Base64
import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    private fun groqUrl() = String(Base64.decode("aHR0cHM6Ly9hcGkuZ3JvcS5jb20vb3BlbmFpL3YxL2NoYXQvY29tcGxldGlvbnM=", Base64.DEFAULT))

    fun ask(history: List<Pair<String, String>>, imageBase64: String?): String {
        val key = BuildConfig.GROQ_KEY.trim()
        if (key.isBlank()) return "Не задан секрет GROQ_KEY в GitHub Secrets."

        val models = if (imageBase64 != null) {
            listOf("meta-llama/llama-4-scout-17b-16e-instruct", "meta-llama/llama-4-maverick-17b-128e-instruct")
        } else {
            listOf("llama-3.1-8b-instant", "openai/gpt-oss-120b", "qwen/qwen3-32b")
        }

        var lastErr = "Сервер недоступен"
        for (mdl in models) {
            try {
                val msgs = JSONArray()
                if (imageBase64 == null) {
                    msgs.put(JSONObject().put("role", "system").put("content", "Ты Apex AI — быстрый, умный и лаконичный ассистент, созданный Derek Stealth. Отвечай по-русски, чётко, по делу и без смайликов."))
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
                val payload = JSONObject().put("model", mdl).put("messages", msgs)
                val c = URL(groqUrl()).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("Authorization", "Bearer $key")
                c.setRequestProperty("Content-Type", "application/json")
                c.connectTimeout = 10000; c.readTimeout = 25000; c.doOutput = true
                OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                val code = c.responseCode
                val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code in 200..299) {
                    val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
                    if (ans.isNotBlank()) return ans
                } else {
                    lastErr = JSONObject(raw).optJSONObject("error")?.optString("message") ?: "Код $code"
                }
            } catch (e: Exception) {
                lastErr = e.localizedMessage ?: "Ошибка сети"
            }
        }
        return "Ошибка Groq: $lastErr"
    }
}
