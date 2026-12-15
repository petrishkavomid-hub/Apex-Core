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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    @Volatile private var speaking = false
    @Volatile private var monitoring = false
    @Volatile var isListening = false
        private set

    init {
        tts = TextToSpeech(act) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                val male = tts?.voices?.firstOrNull { v ->
                    v.locale.language == "ru" &&
                        (v.name.contains("ruf", true) || v.name.contains("rud", true) || v.name.contains("male", true))
                }
                if (male != null) {
                    tts?.voice = male
                    tts?.setPitch(0.88f)
                } else {
                    tts?.setPitch(0.94f)
                }
                tts?.setSpeechRate(0.95f)
                ttsReady = true
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { speaking = true }
            override fun onDone(id: String?) { speaking = false; onDoneSpeaking() }
            override fun onError(id: String?) { speaking = false; onDoneSpeaking() }
        })
    }

    private fun whisperUrl(): String {
        return String(Base64.decode("aHR0cHM6Ly9hcGkuZ3JvcS5jb20vb3BlbmFpL3YxL2F1ZGlvL3RyYW5zY3JpcHRpb25z", Base64.DEFAULT))
    }

    private fun edgeProxyUrl(): String {
        return String(Base64.decode("aHR0cHM6Ly9lZGdlLXR0cy52ZXJjZWwuYXBwL2FwaS90dHM=", Base64.DEFAULT))
    }

    fun speak(text: String) {
        stopSpeak()
        stopSilentMonitor()
        val clean = text.replace(Regex("[*#_`\\[\\]]"), "").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty()) {
            speaking = false
            onDoneSpeaking()
            return
        }
        speaking = true
        thread {
            try {
                val body = JSONObject()
                    .put("text", clean.take(600))
                    .put("voice", "ru-RU-DmitryNeural")
                    .put("rate", "-8%")
                    .put("pitch", "-12Hz")
                val conn = (URL(edgeProxyUrl()).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = 3000
                    readTimeout = 6000
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode in 200..299) {
                    val tmp = File(act.cacheDir, "apex_v_${System.currentTimeMillis()}.mp3")
                    conn.inputStream.use { inp -> FileOutputStream(tmp).use { out -> inp.copyTo(out) } }
                    if (tmp.length() > 800 && speaking) {
                        act.runOnUiThread {
                            try {
                                player = MediaPlayer().apply {
                                    setAudioAttributes(
                                        AudioAttributes.Builder()
                                            .setUsage(AudioAttributes.USAGE_MEDIA)
                                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                            .build()
                                    )
                                    setDataSource(tmp.absolutePath)
                                    setOnCompletionListener {
                                        it.release(); player = null; tmp.delete()
                                        speaking = false; onDoneSpeaking()
                                    }
                                    setOnErrorListener { mp, _, _ ->
                                        mp.release(); player = null; tmp.delete()
                                        fallbackTts(clean); true
                                    }
                                    prepare()
                                    start()
                                }
                            } catch (e: Exception) {
                                tmp.delete()
                                fallbackTts(clean)
                            }
                        }
                        return@thread
                    } else {
                        tmp.delete()
                    }
                }
            } catch (e: Exception) {
                // fallback
            }
            act.runOnUiThread { if (speaking) fallbackTts(clean) }
        }
    }

    private fun fallbackTts(clean: String) {
        if (!ttsReady) { speaking = false; onDoneSpeaking(); return }
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_tts")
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
        val key = BuildConfig.GROQ_KEY.trim()
        if (key.isBlank()) return null
        return try {
            val boundary = "----ApexBoundary${System.currentTimeMillis()}"
            val conn = (URL(whisperUrl()).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 5000
                readTimeout = 10000
                setRequestProperty("Authorization", "Bearer $key")
                setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            }
            DataOutputStream(conn.outputStream).use { dos ->
                fun field(name: String, value: String) {
                    dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n")
                }
                field("model", "whisper-large-v3-turbo")
                field("language", "ru")
                field("prompt", "Апекс, Апикс, Апеск, Apex, включи фонарик, выключи фонарик, открой телеграм, открой ютуб, поставь будильник, поставь таймер, стоп.")
                dos.writeBytes("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n")
                dos.write(wavBytes)
                dos.writeBytes("\r\n--$boundary--\r\n")
            }
            if (conn.responseCode in 200..299) {
                val resp = conn.inputStream.bufferedReader().readText()
                JSONObject(resp).optString("text", "").trim().ifBlank { null }
            } else null
        } catch (e: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (isListening || speaking || monitoring) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        monitoring = true
        thread {
            val rate = 16000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            } catch (e: Exception) {
                monitoring = false
                return@thread
            }
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                monitoring = false
                return@thread
            }
            val buf = ShortArray(minBuf / 2)
            var loudFrames = 0
            try {
                rec.startRecording()
                while (monitoring && !isListening && !speaking) {
                    val read = rec.read(buf, 0, buf.size)
                    if (read > 0) {
                        var sum = 0L
                        for (i in 0 until read) sum += abs(buf[i].toInt())
                        if (sum / read > 180) {
                            loudFrames++
                            if (loudFrames >= 2) {
                                monitoring = false
                                rec.stop()
                                rec.release()
                                act.runOnUiThread { onVoiceDetected() }
                                return@thread
                            }
                        } else {
                            loudFrames = 0
                        }
                    }
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                monitoring = false
                try {
                    rec.stop()
                    rec.release()
                } catch (e: Exception) {
                    // ignore
                }
            }
        }
    }

    fun stopSilentMonitor() {
        monitoring = false
    }

    @SuppressLint("MissingPermission")
    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null)
            return
        }
        stopSilentMonitor()
        isListening = true
        thread {
            val rate = 16000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            } catch (e: Exception) {
                isListening = false
                act.runOnUiThread { onResult(null) }
                return@thread
            }
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                isListening = false
                act.runOnUiThread { onResult(null) }
                return@thread
            }

            val preRoll = ArrayDeque<ByteArray>()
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
                        val chunk = byteBuf.array().copyOf(read * 2)
                        val avg = sum / read
                        act.runOnUiThread { onRms((avg / 140f).coerceIn(0f, 10f)) }
                        if (!spoke) {
                            preRoll.addLast(chunk)
                            if (preRoll.size > 15) preRoll.removeFirst()
                            if (avg > 120) {
                                spoke = true
                                lastVoiceAt = System.currentTimeMillis()
                                while (preRoll.isNotEmpty()) pcmOut.write(preRoll.removeFirst())
                            }
                        } else {
                            pcmOut.write(chunk)
                            if (avg > 100) lastVoiceAt = System.currentTimeMillis()
                        }
                        val now = System.currentTimeMillis()
                        if (spoke && now - lastVoiceAt > 750) break
                        if (!spoke && now - startedAt > 4000) break
                        if (now - startedAt > 12000) break
                    }
                }
            } catch (e: Exception) {
                // ignore
            } finally {
                try {
                    rec.stop()
                    rec.release()
                } catch (e: Exception) {
                    // ignore
                }
            }

            val raw = pcmOut.toByteArray()
            val text = if (spoke && raw.size > 3600) transcribeGroq(pcmToWav(raw, rate)) else null
            isListening = false
            act.runOnUiThread { onResult(text) }
        }
    }

    fun stopListen() {
        isListening = false
        stopSilentMonitor()
    }

    fun destroy() {
        isListening = false
        stopSilentMonitor()
        stopSpeak()
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            // ignore
        }
    }
}
