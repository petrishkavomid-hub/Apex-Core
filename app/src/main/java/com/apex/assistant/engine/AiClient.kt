package com.apex.assistant.engine

import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    private const val SYS_PROMPT =
        "Ты — Apex AI 5.0, персональный голосовой и текстовый интеллектуальный ассистент, созданный командой Derek Stealth (Telegram-канал @Apexassistantcore). " +
        "Никогда не называй себя ChatGPT, OpenAI или другой нейросетью. " +
        "Отвечай на русском языке чётко, уверенно, дружелюбно и без воды. " +
        "Если пользователь спрашивает об обновлениях — отвечай, что обновления Apex AI выходят автоматически прямо внутри приложения и в официальном Telegram-канале. " +
        "При анализе изображений опирайся строго на факты из описания и не выдумывай несуществующих персонажей или деталей."

    fun ask(history: List<Pair<String, String>>, imagesBase64: List<String>): String {
        val groqKey = BuildConfig.GROQ_KEY
        if (groqKey.isBlank()) return "Ошибка: не задан ключ GROQ_KEY."

        var visionContext = ""
        if (imagesBase64.isNotEmpty()) {
            val desc = analyzeImages(imagesBase64)
            if (desc.isNotBlank()) visionContext = "\n[Содержимое прикреплённых изображений: $desc]"
        }

        val msgs = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", SYS_PROMPT))
            val recent = history.takeLast(12)
            for (i in recent.indices) {
                val (role, text) = recent[i]
                val content = if (i == recent.lastIndex && visionContext.isNotEmpty()) {
                    "$text$visionContext"
                } else text
                put(JSONObject().put("role", role).put("content", content))
            }
        }

        val payload = JSONObject()
            .put("model", "llama-3.3-70b-versatile")
            .put("messages", msgs)
            .put("temperature", 0.5)
            .put("max_tokens", 1024)
            .toString()

        repeat(2) { attempt ->
            try {
                val conn = (URL("https://groq.com").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 20000
                    readTimeout = 25000
                    setRequestProperty("Authorization", "Bearer $groqKey")
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                if (conn.responseCode in 200..299) {
                    val res = JSONObject(conn.inputStream.bufferedReader().readText())
                    return res.getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content").trim()
                }
            } catch (_: Exception) {
                if (attempt == 0) Thread.sleep(1500)
            }
        }
        return "Не удалось связаться с сервером Apex AI. Проверьте интернет и попробуйте снова."
    }

    private fun analyzeImages(imagesBase64: List<String>): String {
        val vKey = BuildConfig.VISION_KEY
        if (vKey.isBlank()) return ""
        val sb = StringBuilder()
        for (b64 in imagesBase64.take(4)) {
            repeat(2) { attempt ->
                try {
                    val req = JSONObject().put("requests", JSONArray().put(
                        JSONObject()
                            .put("image", JSONObject().put("content", b64))
                            .put("features", JSONArray().apply {
                                put(JSONObject().put("type", "LABEL_DETECTION").put("maxResults", 8))
                                put(JSONObject().put("type", "WEB_DETECTION").put("maxResults", 5))
                                put(JSONObject().put("type", "TEXT_DETECTION").put("maxResults", 3))
                            })
                    )).toString()

                    val conn = (URL("https://googleapis.com").openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        doOutput = true
                        connectTimeout = 20000
                        readTimeout = 25000
                        setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    }
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(req) }
                    if (conn.responseCode in 200..299) {
                        val root = JSONObject(conn.inputStream.bufferedReader().readText())
                        val r0 = root.getJSONArray("responses").getJSONObject(0)
                        r0.optJSONObject("webDetection")?.optJSONArray("bestGuessLabels")?.let { arr ->
                            for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("label")).append(", ")
                        }
                        r0.optJSONArray("labelAnnotations")?.let { arr ->
                            for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("description")).append(", ")
                        }
                        r0.optJSONArray("textAnnotations")?.optJSONObject(0)?.optString("description")?.let { txt ->
                            if (txt.isNotBlank()) sb.append("Текст на фото: ").append(txt.take(200)).append(". ")
                        }
                        return@repeat
                    }
                } catch (_: Exception) {
                    if (attempt == 0) Thread.sleep(1500)
                }
            }
        }
        return sb.toString().trim()
    }
}
