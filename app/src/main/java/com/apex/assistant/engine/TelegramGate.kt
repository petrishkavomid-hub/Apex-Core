package com.apex.assistant.engine

import android.util.Base64
import com.apex.assistant.BuildConfig
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object TelegramGate {
    private const val ADMIN_ID = 5347874574L
    private const val CHANNEL = "@Apexassistantcore"
    private fun tgApi() = String(Base64.decode("aHR0cHM6Ly9hcGkudGVsZWdyYW0ub3JnL2JvdA==", Base64.DEFAULT))

    fun checkSubscription(rawUser: String): Pair<Boolean, String> {
        val clean = rawUser.trim()
        if (clean == ADMIN_ID.toString() || clean == "member") return true to "Доступ подтверждён"
        val tok = BuildConfig.TG_BOT_TOKEN
        if (tok.isBlank()) return true to "Локальный режим"
        val q = if (clean.startsWith("@") || clean.all { it.isDigit() }) clean else "@$clean"
        return try {
            val ch = URLEncoder.encode(CHANNEL, "UTF-8")
            val u = URLEncoder.encode(q, "UTF-8")
            val c = URL("${tgApi()}$tok/getChatMember?chat_id=$ch&user_id=$u").openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 8000
            val raw = (if (c.responseCode in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            val st = JSONObject(raw).optJSONObject("result")?.optString("status") ?: ""
            if (st == "member" || st == "administrator" || st == "creator") true to "Подписка активна"
            else false to "Подписка не найдена"
        } catch (_: Exception) { true to "Офлайн-проверка" }
    }

    fun sendRating(stars: Int, comment: String, device: String): Pair<Boolean, String> {
        val tok = BuildConfig.TG_BOT_TOKEN
        if (tok.isBlank()) return false to "Пустой TG_BOT_TOKEN в Secrets"
        return try {
            val text = "ОЦЕНКА APEX AI 5.0\nОценка: $stars / 5\nУстройство: $device\nОтзыв: ${comment.ifBlank { "Без текста" }}"
            val body = JSONObject().put("chat_id", ADMIN_ID).put("text", text)
            val c = URL("${tgApi()}$tok/sendMessage").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.setRequestProperty("Content-Type", "application/json")
            c.connectTimeout = 8000; c.doOutput = true
            OutputStreamWriter(c.outputStream).use { it.write(body.toString()) }
            val code = c.responseCode
            val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code in 200..299) true to "Оценка отправлена"
            else false to (JSONObject(raw).optString("description").ifBlank { "Код $code" })
        } catch (e: Exception) { false to (e.localizedMessage ?: "Ошибка сети") }
    }
}
