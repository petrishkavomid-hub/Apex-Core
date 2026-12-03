package com.apex.assistant.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.util.Locale
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var model: Model? = null
    @Volatile private var loadingModel = false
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

    fun speak(text: String) {
        if (!ttsReady) { speaking = false; onDoneSpeaking(); return }
        speaking = true
        val clean = text.replace(Regex("[*#_`]"), "").trim()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
    }

    fun stopSpeak() { speaking = false; tts?.stop() }

    private fun ensureModel(onReady: (Model?) -> Unit) {
        model?.let { onReady(it); return }
        if (loadingModel) return
        loadingModel = true
        thread {
            try {
                val baseDir = File(act.filesDir, "vosk_ru")
                val readyFlag = File(baseDir, ".ok")
                if (!readyFlag.exists()) {
                    act.runOnUiThread {
                        Toast.makeText(act, "Загрузка голосовой нейромодели (1 раз)...", Toast.LENGTH_LONG).show()
                    }
                    baseDir.deleteRecursively()
                    baseDir.mkdirs()
                    val zipFile = File(act.cacheDir, "vosk_ru.zip")
                    URL("https://alphacephei.com").openStream().use { inp ->
                        FileOutputStream(zipFile).use { out -> inp.copyTo(out) }
                    }
                    ZipInputStream(zipFile.inputStream()).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val rel = entry.name.substringAfter("/")
                            if (rel.isNotEmpty()) {
                                val outFile = File(baseDir, rel)
                                if (entry.isDirectory) outFile.mkdirs()
                                else {
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { zis.copyTo(it) }
                                }
                            }
                            entry = zis.nextEntry
                        }
                    }
                    zipFile.delete()
                    readyFlag.writeText("1")
                }
                val loaded = Model(baseDir.absolutePath)
                model = loaded
                loadingModel = false
                act.runOnUiThread { onReady(loaded) }
            } catch (_: Exception) {
                loadingModel = false
                act.runOnUiThread {
                    Toast.makeText(act, "Не удалось загрузить голосовую модель. Проверьте интернет.", Toast.LENGTH_SHORT).show()
                    onReady(null)
                }
            }
        }
    }
        @SuppressLint("MissingPermission")
    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (monitoring || isListening || speaking) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        ensureModel { m ->
            if (m == null || monitoring || isListening || speaking) return@ensureModel
            monitoring = true
            thread {
                val rate = 16000
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
                val rec = try {
                    AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
                } catch (_: Exception) { monitoring = false; return@thread }
                if (rec.state != AudioRecord.STATE_INITIALIZED) { monitoring = false; return@thread }
                val recognizer = Recognizer(m, rate.toFloat())
                val buf = ShortArray(minBuf / 2)
                val wakeWords = listOf("апекс", "апикс", "апенс", "апек", "apex")
                try {
                    rec.startRecording()
                    while (monitoring && !isListening && !speaking) {
                        val read = rec.read(buf, 0, buf.size)
                        if (read > 0) {
                            val isFinal = recognizer.acceptWaveForm(buf, read)
                            val jsonStr = if (isFinal) recognizer.result else recognizer.partialResult
                            val key = if (isFinal) "text" else "partial"
                            val heard = JSONObject(jsonStr).optString(key, "").lowercase().trim()
                            if (wakeWords.any { heard.contains(it) }) {
                                monitoring = false
                                act.runOnUiThread { onVoiceDetected() }
                                break
                            }
                        }
                    }
                } catch (_: Exception) {}
                finally {
                    monitoring = false
                    try { rec.stop(); rec.release(); recognizer.close() } catch (_: Exception) {}
                }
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
        ensureModel { m ->
            if (m == null) { onResult(null); return@ensureModel }
            isListening = true
            thread {
                val rate = 16000
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
                val rec = try {
                    AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
                } catch (_: Exception) { isListening = false; act.runOnUiThread { onResult(null) }; return@thread }
                if (rec.state != AudioRecord.STATE_INITIALIZED) { isListening = false; act.runOnUiThread { onResult(null) }; return@thread }
                val recognizer = Recognizer(m, rate.toFloat())
                val buf = ShortArray(minBuf / 2)
                var finalText = ""
                var lastPartial = ""
                var lastSpeechAt = System.currentTimeMillis()
                try {
                    rec.startRecording()
                    while (isListening) {
                        val read = rec.read(buf, 0, buf.size)
                        if (read > 0) {
                            var sum = 0L
                            for (i in 0 until read) sum += abs(buf[i].toInt())
                            val rms = ((sum / read) / 400f).coerceIn(0f, 10f)
                            act.runOnUiThread { onRms(rms) }
                            if (recognizer.acceptWaveForm(buf, read)) {
                                val t = JSONObject(recognizer.result).optString("text", "").trim()
                                if (t.isNotEmpty()) { finalText = "$finalText $t".trim(); lastSpeechAt = System.currentTimeMillis() }
                            } else {
                                val p = JSONObject(recognizer.partialResult).optString("partial", "").trim()
                                if (p.isNotEmpty() && p != lastPartial) { lastPartial = p; lastSpeechAt = System.currentTimeMillis() }
                            }
                            val idle = System.currentTimeMillis() - lastSpeechAt
                            if ((finalText.isNotEmpty() || lastPartial.isNotEmpty()) && idle > 1600) break
                            if (finalText.isEmpty() && lastPartial.isEmpty() && idle > 7000) break
                        }
                    }
                    val tail = JSONObject(recognizer.finalResult).optString("text", "").trim()
                    val result = "$finalText $tail".trim().ifEmpty { lastPartial }
                    isListening = false
                    act.runOnUiThread { onResult(result.ifBlank { null }) }
                } catch (_: Exception) {
                    isListening = false
                    act.runOnUiThread { onResult(null) }
                } finally {
                    try { rec.stop(); rec.release(); recognizer.close() } catch (_: Exception) {}
                }
            }
        }
    }

    fun stopListen() { stopSilentMonitor(); isListening = false }
    fun destroy() { stopSilentMonitor(); isListening = false; try { model?.close(); tts?.shutdown() } catch (_: Exception) {} }
}
