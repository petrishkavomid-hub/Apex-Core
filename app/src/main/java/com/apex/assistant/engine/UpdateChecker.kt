package com.apex.assistant.engine

import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object AiClient {
    private const val SYS = "Ты — Apex AI 5.0, голосовой и текстовый ассистент от Derek Stealth (@Apexassistantcore). Никогда не называй себя ChatGPT или OpenAI. Отвечай кратко, по делу и на русском языке."

    fun ask(history: List<Pair<String, String>>, imagesBase64: List<String>): String {
        val key = BuildConfig.GROQ_KEY
        if (key.isBlank()) return "Ошибка: не задан ключ GROQ_KEY."
        return try {
            var visionInfo = ""
            if (imagesBase64.isNotEmpty()) {
                val v = analyzeImages(imagesBase64)
                if (v.isNotBlank()) visionInfo = "\n[Описание изображений: $v]"
            }
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", SYS))
                history.takeLast(12).forEachIndexed { idx, (role, text) ->
                    val content = if (idx == history.takeLast(12).lastIndex && visionInfo.isNotEmpty()) "$text$visionInfo" else text
                    put(JSONObject().put("role", role).put("content", content))
                }
            }
            val body = JSONObject()
                .put("model", "llama-3.3-70b-versatile")
                .put("messages", messages)
                .put("temperature", 0.6)
                .toString()

            val conn = (URL("https://groq.com").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 15000
                readTimeout = 20000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream).use { it.write(body) }
            if (conn.responseCode in 200..299) {
                val res = JSONObject(conn.inputStream.bufferedReader().readText())
                res.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
            } else {
                val err = conn.errorStream?.bufferedReader()?.readText()?.take(100) ?: ""
                "Ошибка сервера (${conn.responseCode}): $err"
            }
        } catch (e: Exception) {
            "Ошибка сети: ${e.message}"
        }
    }

    private fun analyzeImages(imagesBase64: List<String>): String {
        val vKey = BuildConfig.VISION_KEY
        if (vKey.isBlank()) return ""
        val sb = StringBuilder()
        imagesBase64.take(4).forEach { b64 ->
            try {
                val req = JSONObject().put("requests", JSONArray().put(
                    JSONObject()
                        .put("image", JSONObject().put("content", b64))
                        .put("features", JSONArray().apply {
                            put(JSONObject().put("type", "LABEL_DETECTION").put("maxResults", 6))
                            put(JSONObject().put("type", "WEB_DETECTION").put("maxResults", 4))
                            put(JSONObject().put("type", "TEXT_DETECTION").put("maxResults", 2))
                        })
                )).toString()
                val conn = (URL("https://googleapis.com").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 15000
                    readTimeout = 20000
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream).use { it.write(req) }
                if (conn.responseCode in 200..299) {
                    val r0 = JSONObject(conn.inputStream.bufferedReader().readText()).getJSONArray("responses").getJSONObject(0)
                    r0.optJSONObject("webDetection")?.optJSONArray("bestGuessLabels")?.let { arr ->
                        for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("label")).append(", ")
                    }
                    r0.optJSONArray("labelAnnotations")?.let { arr ->
                        for (i in 0 until arr.length()) sb.append(arr.getJSONObject(i).optString("description")).append(", ")
                    }
                    r0.optJSONArray("textAnnotations")?.optJSONObject(0)?.optString("description")?.let { txt ->
                        if (txt.isNotBlank()) sb.append("Текст: ").append(txt.take(150)).append(". ")
                    }
                }
            } catch (_: Exception) {}
        }
        return sb.toString().trim()
    }
}
