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
    private fun pollUrl() = String(Base64.decode("aHR0cHM6Ly9nZW4ucG9sbGluYXRpb25zLmFpL3YxL2NoYXQvY29tcGxldGlvbnM=", Base64.DEFAULT))

    private const val SYS_PROMPT = "Ты Apex AI — живой, харизматичный и умный ассистент, созданный Derek Stealth. Общайся тепло, дружелюбно и с лёгким юмором, но без клоунады и без смайликов. На обычные вопросы отвечай кратко и по делу (2-4 строки). Если просят написать стих, разобрать тему или описать фото — отвечай развёрнуто и красиво. Если человеку грустно или тяжело — искренне поддержи, но мягко напомни, что ты ИИ и не заменяешь живых людей и близких. Если человек пишет о суициде или причинении себе вреда — бережно поддержи, попроси обратиться к близким или специалистам и обязательно дай бесплатные телефоны экстренной психологической помощи: 8-800-333-44-34 (РФ) и единый номер экстренных служб 112."

    fun ask(history: List<Pair<String, String>>, imagesBase64: List<String>): String {
        if (imagesBase64.isNotEmpty()) return askVision(history.lastOrNull()?.second ?: "", imagesBase64)

        val key = BuildConfig.GROQ_KEY.trim()
        if (key.isBlank()) return "Не задан секрет GROQ_KEY в GitHub Secrets."

        var lastErr = "Сервер недоступен"
        for (mdl in listOf("llama-3.1-8b-instant", "openai/gpt-oss-120b", "qwen/qwen3-32b")) {
            try {
                val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", SYS_PROMPT))
                history.takeLast(10).forEach { (role, text) ->
                    msgs.put(JSONObject().put("role", role).put("content", text))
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

    private fun askVision(question: String, images: List<String>): String {
        val pKey = BuildConfig.POLL_KEY.trim()
        val q = question.ifBlank { "Подробно опиши, что изображено на этих фото, на русском языке." }
        val parts = JSONArray().put(JSONObject().put("type", "text").put("text", q))
        images.forEach { b64 ->
            parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
        }
        val msgs = JSONArray().put(JSONObject().put("role", "user").put("content", parts))

        for (mdl in listOf("openai", "gemini", "claude-fast")) {
            try {
                val payload = JSONObject().put("model", mdl).put("messages", msgs)
                val c = URL(pollUrl()).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("Content-Type", "application/json")
                if (pKey.isNotBlank()) c.setRequestProperty("Authorization", "Bearer $pKey")
                c.connectTimeout = 12000; c.readTimeout = 35000; c.doOutput = true
                OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                val code = c.responseCode
                val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code in 200..299 && raw.trim().startsWith("{")) {
                    val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
                    if (ans.isNotBlank()) return ans
                }
            } catch (_: Exception) {}
        }
        return "Не удалось распознать изображения. Проверьте ключ POLL_KEY или попробуйте ещё раз."
    }
}
