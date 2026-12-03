package com.apex.assistant.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var neuralTts: OfflineTts? = null
    private var audioTrack: AudioTrack? = null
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
        thread { initNeuralTts() }
    }

    private fun initNeuralTts() {
        try {
            val ttsDir = File(act.filesDir, "neural_tts_v1")
            val okFlag = File(ttsDir, ".ok")
            if (!okFlag.exists()) {
                ttsDir.deleteRecursively()
                copyAssetDir("neural_tts", ttsDir)
                okFlag.writeText("1")
            }
            val modelFile = File(ttsDir, "ru_RU-irina-medium.onnx")
            val tokensFile = File(ttsDir, "tokens.txt")
            val dataDir = File(ttsDir, "espeak-ng-data")
            if (modelFile.exists() && tokensFile.exists()) {
                val cfg = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        vits = OfflineTtsVitsModelConfig(
                            model = modelFile.absolutePath,
                            tokens = tokensFile.absolutePath,
                            dataDir = if (dataDir.exists()) dataDir.absolutePath else ""
                        ),
                        numThreads = 2,
                        debug = false
                    )
                )
                neuralTts = OfflineTts(config = cfg)
            }
        } catch (_: Exception) {}
    }

    fun speak(text: String) {
        stopSpeak()
        stopSilentMonitor()
        speaking = true
        val clean = text.replace(Regex("[*#_`]"), "").trim()
        if (clean.isEmpty()) { speaking = false; onDoneSpeaking(); return }
        val nTts = neuralTts
        if (nTts != null) {
            thread {
                try {
                    val audio = nTts.generate(text = clean, sid = 0, speed = 1.02f)
                    val samples = audio.samples
                    val sr = audio.sampleRate
                    if (samples.isNotEmpty() && speaking) {
                        val pcm = ShortArray(samples.size) { i ->
                            (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        }
                        val bufBytes = pcm.size * 2
                        val track = AudioTrack.Builder()
                            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(bufBytes.coerceAtLeast(4096))
                            .setTransferMode(AudioTrack.MODE_STATIC)
                            .build()
                        audioTrack = track
                        track.write(pcm, 0, pcm.size)
                        track.play()
                        val durMs = (pcm.size * 1000L) / sr
                        val endAt = System.currentTimeMillis() + durMs + 150
                        while (speaking && System.currentTimeMillis() < endAt) Thread.sleep(60)
                        try { track.stop(); track.release() } catch (_: Exception) {}
                        audioTrack = null
                        val wasSpeaking = speaking
                        speaking = false
                        if (wasSpeaking) onDoneSpeaking()
                        return@thread
                    }
                } catch (_: Exception) {}
                act.runOnUiThread {
                    if (ttsReady) tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
                    else { speaking = false; onDoneSpeaking() }
                }
            }
        } else if (ttsReady) {
            tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
        } else {
            speaking = false
            onDoneSpeaking()
        }
    }

    fun stopSpeak() {
        speaking = false
        try { audioTrack?.stop(); audioTrack?.release() } catch (_: Exception) {}
        audioTrack = null
        try { tts?.stop() } catch (_: Exception) {}
    }

    private fun copyAssetDir(assetPath: String, targetDir: File) {
        val list = act.assets.list(assetPath) ?: return
        if (list.isEmpty()) {
            targetDir.parentFile?.mkdirs()
            act.assets.open(assetPath).use { inp -> FileOutputStream(targetDir).use { out -> inp.copyTo(out) } }
        } else {
            targetDir.mkdirs()
            for (child in list) copyAssetDir("$assetPath/$child", File(targetDir, child))
        }
    }

    private fun ensureModel(onReady: (Model?) -> Unit) {
        model?.let { onReady(it); return }
        if (loadingModel) return
        loadingModel = true
        thread {
            try {
                val baseDir = File(act.filesDir, "vosk_ru_v1")
                val readyFlag = File(baseDir, ".ok")
                if (!readyFlag.exists()) {
                    baseDir.deleteRecursively()
                    copyAssetDir("vosk_ru", baseDir)
                    readyFlag.writeText("1")
                }
                val loaded = Model(baseDir.absolutePath)
                model = loaded
                loadingModel = false
                act.runOnUiThread { onReady(loaded) }
            } catch (_: Exception) {
                loadingModel = false
                act.runOnUiThread { onReady(null) }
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
                Thread.sleep(900)
                if (!monitoring || isListening || speaking) { monitoring = false; return@thread }
                val rate = 16000
                val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
                val rec = try {
                    AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
                } catch (_: Exception) { monitoring = false; return@thread }
                if (rec.state != AudioRecord.STATE_INITIALIZED) { monitoring = false; return@thread }
                val grammar = "[\"апекс\", \"апикс\", \"апенс\", \"апек\", \"[unk]\"]"
                val recognizer = try { Recognizer(m, rate.toFloat(), grammar) } catch (_: Exception) { Recognizer(m, rate.toFloat()) }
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
                            if ((finalText.isNotEmpty() || lastPartial.isNotEmpty()) && idle > 1500) break
                            if (finalText.isEmpty() && lastPartial.isEmpty() && idle > 6500) break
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
    fun destroy() { stopSilentMonitor(); isListening = false; stopSpeak(); try { neuralTts?.release(); model?.close(); tts?.shutdown() } catch (_: Exception) {} }
}
