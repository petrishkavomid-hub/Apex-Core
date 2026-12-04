package com.apex.assistant.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.apex.assistant.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    @Volatile private var monitoring = false
    @Volatile private var speaking = false
    var isListening = false
        private set

    init {
        tts = TextToSpeech(act) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                tts?.setSpeechRate(1.03f)
                ttsReady = true
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { speaking = true }
            override fun onDone(id: String?) { speaking = false; onDoneSpeaking() }
            override fun onError(id: String?) { speaking = false; onDoneSpeaking() }
        })
    }

    private fun buildStreamVoiceUrl(q: String): String {
        val host = String(Base64.decode("aHR0cHM6Ly90cmFuc2xhdGUuZ29vZ2xlYXBpcy5jb20vdHJhbnNsYXRlX3R0cz9pZT1VVEYtOCZjbGllbnQ9Z3R4JnRsPXJ1JnE9", Base64.DEFAULT))
        return host + URLEncoder.encode(q, "UTF-8")
    }

    fun speak(text: String) {
        stopSpeak()
        speaking = true
        val clean = text.replace(Regex("[*#_`]"), "").trim()
        if (clean.isEmpty()) { speaking = false; onDoneSpeaking(); return }
        thread {
            try {
                val part = clean.take(400)
                val conn = (URL(buildStreamVoiceUrl(part)).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 4000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                if (conn.responseCode in 200..299) {
                    val tmp = File(act.cacheDir, "apex_reply.mp3")
                    conn.inputStream.use { inp -> FileOutputStream(tmp).use { out -> inp.copyTo(out) } }
                    if (tmp.length() > 600 && speaking) {
                        act.runOnUiThread {
                            try {
                                player = MediaPlayer().apply {
                                    setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                                    setDataSource(tmp.absolutePath)
                                    setOnCompletionListener { speaking = false; onDoneSpeaking() }
                                    setOnErrorListener { _, _, _ -> speaking = false; onDoneSpeaking(); true }
                                    prepare()
                                    start()
                                }
                            } catch (_: Exception) { fallbackTts(clean) }
                        }
                        return@thread
                    }
                }
            } catch (_: Exception) {}
            act.runOnUiThread { fallbackTts(clean) }
        }
    }

    private fun fallbackTts(clean: String) {
        if (!ttsReady) { speaking = false; onDoneSpeaking(); return }
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
    }

    fun stopSpeak() {
        speaking = false
        try { player?.stop(); player?.release() } catch (_: Exception) {}
        player = null
        try { tts?.stop() } catch (_: Exception) {}
    }

    private fun pcmToWav(pcm: ByteArray, sampleRate: Int): ByteArray {
        val out = ByteArrayOutputStream(44 + pcm.size)
        val hdr = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        hdr.put("RIFF".toByteArray())
        hdr.putInt(36 + pcm.size)
        hdr.put("WAVEfmt ".toByteArray())
        hdr.putInt(16)
        hdr.putShort(1)
        hdr.putShort(1)
        hdr.putInt(sampleRate)
        hdr.putInt(sampleRate * 2)
        hdr.putShort(2)
        hdr.putShort(16)
        hdr.put("data".toByteArray())
        hdr.putInt(pcm.size)
        out.write(hdr.array())
        out.write(pcm)
        return out.toByteArray()
    }

    private fun transcribeGroq(wavBytes: ByteArray): String? {
        val key = BuildConfig.GROQ_KEY
        if (key.isBlank()) return null
        return try {
            val boundary = "----ApexBoundary${System.currentTimeMillis()}"
            val conn = (URL("https://groq.com").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8000
                readTimeout = 15000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { dos ->
                fun field(name: String, value: String) {
                    dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
                }
                field("model", "whisper-large-v3-turbo")
                field("language", "ru")
                field("prompt", "Апекс, включи фонарик, открой телеграм, поставь будильник, какая погода, стоп.")
                dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
                dos.write(wavBytes)
                dos.writeBytes("\r\n--$boundary--\r\n")
            }
            if (conn.responseCode in 200..299) {
                val resp = conn.inputStream.bufferedReader().readText()
                JSONObject(resp).optString("text", "").trim().ifBlank { null }
            } else null
        } catch (_: Exception) { null }
    }
        @SuppressLint("MissingPermission")
    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (monitoring || isListening || speaking) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        monitoring = true
        thread {
            Thread.sleep(700)
            if (!monitoring || isListening || speaking) { monitoring = false; return@thread }
            val rate = 16000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            } catch (_: Exception) { monitoring = false; return@thread }
            if (rec.state != AudioRecord.STATE_INITIALIZED) { monitoring = false; return@thread }
            val buf = ShortArray(minBuf / 2)
            var hits = 0
            try {
                rec.startRecording()
                while (monitoring && !isListening && !speaking) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0L
                        for (i in 0 until read) sum += abs(buf[i].toInt())
                        val avg = sum / read
                        if (avg > 220) hits++ else hits = 0
                        if (hits >= 2) {
                            monitoring = false
                            act.runOnUiThread { onVoiceDetected() }
                            break
                        }
                    }
                }
            } catch (_: Exception) {}
            finally {
                monitoring = false
                try { rec.stop(); rec.release() } catch (_: Exception) {}
            }
        }
    }

    fun stopSilentMonitor() { monitoring = false }

    @SuppressLint("MissingPermission")
    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        stopSilentMonitor()
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null); return
        }
        stopSpeak()
        isListening = true
        thread {
            val rate = 16000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            } catch (_: Exception) { isListening = false; act.runOnUiThread { onResult(null) }; return@thread }
            if (rec.state != AudioRecord.STATE_INITIALIZED) { isListening = false; act.runOnUiThread { onResult(null) }; return@thread }

            val pcmOut = ByteArrayOutputStream()
            val buf = ShortArray(minBuf / 2)
            val byteBuf = ByteBuffer.allocate(buf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
            var spoke = false
            var lastVoiceAt = System.currentTimeMillis()
            val startedAt = System.currentTimeMillis()

            try {
                rec.startRecording()
                while (isListening) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0L
                        byteBuf.clear()
                        for (i in 0 until read) {
                            val s = buf[i]
                            sum += abs(s.toInt())
                            byteBuf.putShort(s)
                        }
                        val avg = sum / read
                        val rms = (avg / 250f).coerceIn(0f, 10f)
                        act.runOnUiThread { onRms(rms) }
                        if (avg > 220) {
                            spoke = true
                            lastVoiceAt = System.currentTimeMillis()
                        }
                        pcmOut.write(byteBuf.array(), 0, read * 2)
                        val now = System.currentTimeMillis()
                        if (spoke && now - lastVoiceAt > 1100) break
                        if (!spoke && now - startedAt > 4500) break
                        if (now - startedAt > 14000) break
                    }
                }
            } catch (_: Exception) {}
            finally {
                try { rec.stop(); rec.release() } catch (_: Exception) {}
            }

            val raw = pcmOut.toByteArray()
            val text = if (spoke && raw.size > 3000) transcribeGroq(pcmToWav(raw, rate)) else null
            isListening = false
            act.runOnUiThread { onResult(text) }
        }
    }

    fun stopListen() { stopSilentMonitor(); isListening = false }
    fun destroy() { stopSilentMonitor(); isListening = false; stopSpeak(); try { tts?.shutdown() } catch (_: Exception) {} }
}
