package com.apex.assistant.engine

import android.util.Base64
import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AiClient {
    private fun groqUrl() = String(Base64.decode("aHR0cHM6Ly9hcGkuZ3JvcS5jb20vb3BlbmFpL3YxL2NoYXQvY29tcGxldGlvbnM=", Base64.DEFAULT))
    private fun orUrl() = String(Base64.decode("aHR0cHM6Ly9vcGVucm91dGVyLmFpL2FwaS92MS9jaGF0L2NvbXBsZXRpb25z", Base64.DEFAULT))
    private fun refUrl() = String(Base64.decode("aHR0cHM6Ly9naXRodWIuY29t", Base64.DEFAULT))

    private const val SYS_PROMPT = "Ты Apex AI — живой, харизматичный и умный ассистент, созданный Derek Stealth. Общайся тепло, дружелюбно и с лёгким юмором, но без клоунады и без смайликов. На обычные вопросы отвечай кратко и по делу (2-4 строки). Если просят написать стих, разобрать тему или описать фото — отвечай развёрнуто и красиво. Если человеку просто грустно или тяжело — искренне и по-дружески поддержи, без шаблонных фраз и БЕЗ каких-либо телефонных номеров, но мягко напомни, что ты ИИ и не заменяешь живых людей и близких. И ТОЛЬКО если пользователь прямо пишет о суициде, самоубийстве или причинении себе вреда — бережно поддержи и дай бесплатные телефоны экстренной психологической помощи: 8-800-333-44-34 (РФ) и единый номер 112."

    fun ask(history: List<Pair<String, String>>, imagesBase64: List<String>): String {
        if (imagesBase64.isNotEmpty()) return askVision(history.lastOrNull()?.second ?: "", imagesBase64)

        val today = SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU")).format(Date())
        val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", "$SYS_PROMPT Сегодняшняя дата: $today."))
        history.takeLast(8).forEach { (role, text) ->
            msgs.put(JSONObject().put("role", role).put("content", text))
        }

        val key = BuildConfig.GROQ_KEY.trim()
        if (key.isNotBlank()) {
            repeat(2) { attempt ->
                for (mdl in listOf("llama-3.1-8b-instant", "llama-3.3-70b-versatile")) {
                    try {
                        val payload = JSONObject().put("model", mdl).put("messages", msgs)
                        val c = URL(groqUrl()).openConnection() as HttpURLConnection
                        c.requestMethod = "POST"
                        c.setRequestProperty("Authorization", "Bearer $key")
                        c.setRequestProperty("Content-Type", "application/json")
                        c.setRequestProperty("Connection", "close")
                        c.connectTimeout = 4500
                        c.readTimeout = 10000
                        c.doOutput = true
                        OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                        if (c.responseCode in 200..299) {
                            val raw = c.inputStream.bufferedReader().use { it.readText() }
                            val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").replace("*", "").trim()
                            if (ans.isNotBlank()) return ans
                        }
                    } catch (_: Exception) {}
                }
                if (attempt == 0) try { Thread.sleep(350) } catch (_: Exception) {}
            }
        }

        val vKey = BuildConfig.VISION_KEY.trim()
        if (vKey.isNotBlank()) {
            try {
                val payload = JSONObject().put("model", "openrouter/free").put("messages", msgs)
                val c = URL(orUrl()).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("Authorization", "Bearer $vKey")
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("HTTP-Referer", refUrl())
                c.setRequestProperty("X-Title", "Apex AI")
                c.setRequestProperty("Connection", "close")
                c.connectTimeout = 5000
                c.readTimeout = 12000
                c.doOutput = true
                OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                if (c.responseCode in 200..299) {
                    val raw = c.inputStream.bufferedReader().use { it.readText() }
                    val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").replace("*", "").trim()
                    if (ans.isNotBlank()) return ans
                }
            } catch (_: Exception) {}
        }
        return "Сервер временно недоступен. Проверьте подключение к сети."
    }

    private fun askVision(question: String, images: List<String>): String {
        val q = question.ifBlank { "Максимально подробно и детально опиши всё, что изображено на этих фотографиях, на русском языке." }
        val parts = JSONArray().put(
            JSONObject().put("type", "text").put("text", "Отвечай строго на русском языке, развёрнуто и подробно, без использования звёздочек и markdown-разметки. Запрос пользователя: $q")
        )
        images.forEach { b64 ->
            parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
        }
        val msgs = JSONArray().put(JSONObject().put("role", "user").put("content", parts))

        val gKey = BuildConfig.GROQ_KEY.trim()
        if (gKey.isNotBlank()) {
            val groqVisionModels = listOf(
                "meta-llama/llama-4-scout-17b-16e-instruct",
                "meta-llama/llama-4-maverick-17b-128e-instruct"
            )
            for (mdl in groqVisionModels) {
                try {
                    val payload = JSONObject().put("model", mdl).put("messages", msgs)
                    val c = URL(groqUrl()).openConnection() as HttpURLConnection
                    c.requestMethod = "POST"
                    c.setRequestProperty("Authorization", "Bearer $gKey")
                    c.setRequestProperty("Content-Type", "application/json")
                    c.setRequestProperty("Connection", "close")
                    c.connectTimeout = 5000
                    c.readTimeout = 15000
                    c.doOutput = true
                    OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                    if (c.responseCode in 200..299) {
                        val raw = c.inputStream.bufferedReader().use { it.readText() }
                        val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").replace("*", "").trim()
                        if (ans.isNotBlank()) return ans
                    }
                } catch (_: Exception) {}
            }
        }

        val vKey = BuildConfig.VISION_KEY.trim()
        if (vKey.isNotBlank()) {
            val visionModels = listOf(
                "google/gemma-3-27b-it:free",
                "qwen/qwen2.5-vl-32b-instruct:free",
                "openrouter/free"
            )
            for (mdl in visionModels) {
                try {
                    val payload = JSONObject().put("model", mdl).put("messages", msgs)
                    val c = URL(orUrl()).openConnection() as HttpURLConnection
                    c.requestMethod = "POST"
                    c.setRequestProperty("Authorization", "Bearer $vKey")
                    c.setRequestProperty("Content-Type", "application/json")
                    c.setRequestProperty("HTTP-Referer", refUrl())
                    c.setRequestProperty("X-Title", "Apex AI")
                    c.setRequestProperty("Connection", "close")
                    c.connectTimeout = 6000
                    c.readTimeout = 18000
                    c.doOutput = true
                    OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                    val code = c.responseCode
                    val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                    if (code in 200..299 && raw.trim().startsWith("{")) {
                        val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").replace("*", "").trim()
                        if (ans.isNotBlank()) return ans
                    }
                } catch (_: Exception) {}
            }
        }
        return "Сервер распознавания фото сейчас занят. Попробуйте отправить изображение ещё раз через пару секунд."
    }
}
