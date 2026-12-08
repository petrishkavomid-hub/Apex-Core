package com.apex.assistant.engine

import android.util.Base64
import com.apex.assistant.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AiClient {
    private fun groqUrl() = String(Base64.decode("aHR0cHM6Ly9hcGkuZ3JvcS5jb20vb3BlbmFpL3YxL2NoYXQvY29tcGxldGlvbnM=", Base64.DEFAULT))
    private fun orUrl() = String(Base64.decode("aHR0cHM6Ly9vcGVucm91dGVyLmFpL2FwaS92MS9jaGF0L2NvbXBsZXRpb25z", Base64.DEFAULT))

    private const val SYS_PROMPT = "Ты Apex AI — живой, харизматичный и умный ассистент, созданный Derek Stealth. Общайся тепло, дружелюбно и с лёгким юмором, но без клоунады и без смайликов. На обычные вопросы отвечай кратко и по делу (2-4 строки). Если просят написать стих, разобрать тему или описать фото — отвечай развёрнуто и красиво. Опирайся на свежие данные из веб-поиска, если они переданы в контексте, и не придумывай устаревшую информацию. Если человеку просто грустно или тяжело — искренне и по-дружески поддержи, без шаблонных фраз и БЕЗ каких-либо телефонных номеров, но мягко напомни, что ты ИИ и не заменяешь живых людей и близких. И ТОЛЬКО если пользователь прямо пишет о суициде, самоубийстве или причинении себе вреда — бережно поддержи и дай бесплатные телефоны экстренной психологической помощи: 8-800-333-44-34 (РФ) и единый номер 112."

    private fun webSearchSnippet(query: String): String {
        if (query.length < 4) return ""
        return try {
            val q = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://duckduckgo.com")
            val c = (url.openConnection() as HttpURLConnection).apply {
                setRequestProperty("User-Agent", "Mozilla/5.0")
                connectTimeout = 4000
                readTimeout = 5000
            }
            if (c.responseCode !in 200..299) return ""
            val html = c.inputStream.bufferedReader().readText()
            val snippets = Regex("class=\"result__snippet\"[^>]*>(.*?)</a>", RegexOption.DOT_MATCHES_ALL)
                .findAll(html)
                .map { it.groupValues[1].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim() }
                .filter { it.isNotBlank() }
                .take(3)
                .toList()
            if (snippets.isEmpty()) "" else "\n[Актуальные данные из интернета: ${snippets.joinToString(" | ")}]"
        } catch (_: Exception) { "" }
    }

    fun ask(history: List<Pair<String, String>>, imagesBase64: List<String>): String {
        if (imagesBase64.isNotEmpty()) return askVision(history.lastOrNull()?.second ?: "", imagesBase64)

        val key = BuildConfig.GROQ_KEY.trim()
        if (key.isBlank()) return "Не задан секрет GROQ_KEY в GitHub Secrets."

        val lastQ = history.lastOrNull()?.second ?: ""
        val webCtx = webSearchSnippet(lastQ)
        val today = SimpleDateFormat("d MMMM yyyy", Locale("ru", "RU")).format(Date())

        var lastErr = "Сервер недоступен"
        for (mdl in listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "meta-llama/llama-4-scout-17b-16e-instruct")) {
            try {
                val msgs = JSONArray().put(JSONObject().put("role", "system").put("content", "$SYS_PROMPT Сегодняшняя дата: $today."))
                val recent = history.takeLast(10)
                recent.forEachIndexed { idx, (role, text) ->
                    val content = if (idx == recent.lastIndex && webCtx.isNotEmpty()) "$text$webCtx" else text
                    msgs.put(JSONObject().put("role", role).put("content", content))
                }
                val payload = JSONObject().put("model", mdl).put("messages", msgs)
                val c = URL(groqUrl()).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("Authorization", "Bearer $key")
                c.setRequestProperty("Content-Type", "application/json")
                c.connectTimeout = 20000; c.readTimeout = 30000; c.doOutput = true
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
        return "Ошибка связи: $lastErr"
    }

    private fun askVision(question: String, images: List<String>): String {
        val vKey = BuildConfig.VISION_KEY.trim()
        if (vKey.isBlank()) return "Не задан секрет VISION_KEY в GitHub Secrets."
        val q = question.ifBlank { "Максимально подробно и детально опиши всё, что изображено на этих фотографиях, на русском языке." }
        val parts = JSONArray().put(JSONObject().put("type", "text").put("text", "Отвечай строго на русском языке, развёрнуто и подробно, без использования звёздочек и markdown-разметки. Запрос пользователя: $q"))
        images.forEach { b64 ->
            parts.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
        }
        val msgs = JSONArray()
            .put(JSONObject().put("role", "system").put("content", "Ты Apex AI. Всегда отвечай подробно, структурированно и исключительно на русском языке, без звёздочек markdown."))
            .put(JSONObject().put("role", "user").put("content", parts))

        val visionModels = listOf(
            "google/gemini-2.0-flash-exp:free",
            "qwen/qwen2.5-vl-72b-instruct:free",
            "meta-llama/llama-3.2-11b-vision-instruct:free",
            "openrouter/free"
        )
        for (mdl in visionModels) {
            try {
                val payload = JSONObject().put("model", mdl).put("messages", msgs)
                val c = URL(orUrl()).openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.setRequestProperty("Authorization", "Bearer $vKey")
                c.setRequestProperty("Content-Type", "application/json")
                c.setRequestProperty("HTTP-Referer", "https://github.com")
                c.setRequestProperty("X-Title", "Apex AI")
                c.connectTimeout = 15000; c.readTimeout = 35000; c.doOutput = true
                OutputStreamWriter(c.outputStream).use { it.write(payload.toString()) }
                val code = c.responseCode
                val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (code in 200..299 && raw.trim().startsWith("{")) {
                    val ans = JSONObject(raw).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").replace("*", "").trim()
                    if (ans.isNotBlank()) return ans
                }
            } catch (_: Exception) {}
        }
        return "Сервер распознавания фото сейчас занят. Попробуйте отправить изображение ещё раз через пару секунд."
    }
}
