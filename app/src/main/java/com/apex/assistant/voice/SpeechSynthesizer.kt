package com.apex.assistant.voice

import android.app.Activity
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Locale
import kotlin.concurrent.thread

class SpeechSynthesizer(
    private val act: Activity,
    private val onDoneSpeaking: () -> Unit
) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    @Volatile var isSpeaking = false
        private set

    init {
        tts = TextToSpeech(act) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                val male = tts?.voices?.firstOrNull { v ->
                    v.locale.language == "ru" &&
                        (v.name.contains("ruf", true) || v.name.contains("rud", true) || v.name.contains("male", true))
                }
                if (male != null) tts?.voice = male
                tts?.setPitch(0.90f)
                tts?.setSpeechRate(0.98f)
                ttsReady = true
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { isSpeaking = true }
            override fun onDone(id: String?) { isSpeaking = false; onDoneSpeaking() }
            override fun onError(id: String?) { isSpeaking = false; onDoneSpeaking() }
        })
    }

    private fun streamUrl(q: String): String {
        val base = String(Base64.decode("aHR0cHM6Ly90cmFuc2xhdGUuZ29vZ2xlYXBpcy5jb20vdHJhbnNsYXRlX3R0cz9pZT1VVEYtOCZjbGllbnQ9Z3R4JnRsPXJ1JnR0c3NwZWVkPTAuOTUmcT0=", Base64.DEFAULT))
        return base + URLEncoder.encode(q, "UTF-8")
    }

    private fun cacheFileFor(text: String): File {
        val md5 = MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        val dir = File(act.cacheDir, "apex_tts_cache").apply { if (!exists()) mkdirs() }
        return File(dir, "$md5.mp3")
    }

    fun speak(rawText: String) {
        stop()
        val clean = rawText.replace(Regex("[*#_`\\[\\]]"), "").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) {
            isSpeaking = false
            onDoneSpeaking()
            return
        }
        isSpeaking = true

        // Разбиваем длинный текст на части до 180 символов для мгновенного старта речи
        val chunks = splitIntoChunks(clean, 180)
        playQueue(chunks, 0)
    }

    private fun splitIntoChunks(text: String, maxLen: Int): List<String> {
        if (text.length <= maxLen) return listOf(text)
        val result = mutableListOf<String>()
        val sentences = text.split(Regex("(?<=[.!?])\\s+"))
        var current = ""
        for (s in sentences) {
            if (current.length + s.length + 1 <= maxLen) {
                current = if (current.isEmpty()) s else "$current $s"
            } else {
                if (current.isNotEmpty()) result.add(current)
                current = s.take(maxLen)
            }
        }
        if (current.isNotEmpty()) result.add(current)
        return result
    }

    private fun playQueue(chunks: List<String>, index: Int) {
        if (!isSpeaking || index >= chunks.size) {
            isSpeaking = false
            onDoneSpeaking()
            return
        }
        val part = chunks[index]
        thread {
            val file = cacheFileFor(part)
            if (!file.exists() || file.length() < 500) {
                try {
                    val conn = (URL(streamUrl(part)).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 3000
                        readTimeout = 5000
                        setRequestProperty("User-Agent", "Mozilla/5.0")
                    }
                    if (conn.responseCode in 200..299) {
                        conn.inputStream.use { inp -> FileOutputStream(file).use { out -> inp.copyTo(out) } }
                    }
                } catch (_: Exception) {
                    file.delete()
                }
            }

            if (file.exists() && file.length() > 500 && isSpeaking) {
                act.runOnUiThread {
                    if (!isSpeaking) return@runOnUiThread
                    try {
                        player?.release()
                        player = MediaPlayer().apply {
                            setAudioAttributes(
                                AudioAttributes.Builder()
                                    .setUsage(AudioAttributes.USAGE_MEDIA)
                                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                    .build()
                            )
                            setDataSource(file.absolutePath)
                            setOnCompletionListener { mp ->
                                mp.release()
                                player = null
                                playQueue(chunks, index + 1)
                            }
                            setOnErrorListener { mp, _, _ ->
                                mp.release()
                                player = null
                                fallbackSystemTts(chunks.drop(index).joinToString(" "))
                                true
                            }
                            prepare()
                            start()
                        }
                    } catch (_: Exception) {
                        fallbackSystemTts(chunks.drop(index).joinToString(" "))
                    }
                }
            } else {
                act.runOnUiThread {
                    if (isSpeaking) fallbackSystemTts(chunks.drop(index).joinToString(" "))
                }
            }
        }
    }

    private fun fallbackSystemTts(text: String) {
        if (!ttsReady || text.isBlank()) {
            isSpeaking = false
            onDoneSpeaking()
            return
        }
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "apex_sys_tts")
    }

    fun stop() {
        isSpeaking = false
        try {
            player?.stop()
            player?.release()
        } catch (_: Exception) {}
        player = null
        try {
            tts?.stop()
        } catch (_: Exception) {}
    }

    fun destroy() {
        stop()
        try {
            tts?.shutdown()
        } catch (_: Exception) {}
    }
}
