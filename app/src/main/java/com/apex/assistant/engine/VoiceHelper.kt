package com.apex.assistant.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var player: MediaPlayer? = null
    private var sr: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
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
        stopSilentMonitor()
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

    private fun muteBeepBriefly() {
        try {
            val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val s1 = am.getStreamVolume(AudioManager.STREAM_SYSTEM)
            val s2 = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            val s3 = am.getStreamVolume(AudioManager.STREAM_RING)
            am.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_RING, 0, 0)
            mainHandler.postDelayed({
                try {
                    am.setStreamVolume(AudioManager.STREAM_SYSTEM, s1, 0)
                    am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, s2, 0)
                    am.setStreamVolume(AudioManager.STREAM_RING, s3, 0)
                } catch (_: Exception) {}
            }, 500)
        } catch (_: Exception) {}
    }
        @SuppressLint("MissingPermission")
    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (monitoring || isListening || speaking) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        monitoring = true
        thread {
            Thread.sleep(700)
            if (!monitoring || isListening || speaking) { monitoring = false; return@thread }
            val rate = 8000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(1600)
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
                        if (avg > 65) hits++ else hits = 0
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

    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        stopSilentMonitor()
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(act)) {
            onResult(null); return
        }
        stopSpeak()
        isListening = true
        muteBeepBriefly()
        try { sr?.destroy() } catch (_: Exception) {}
        sr = SpeechRecognizer.createSpeechRecognizer(act).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) { onRms(rmsdB) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(err: Int) { isListening = false; onResult(null) }
                override fun onResults(res: Bundle?) {
                    isListening = false
                    onResult(res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                }
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
        }
        try { sr?.startListening(intent) } catch (_: Exception) { isListening = false; onResult(null) }
    }

    fun stopListen() { stopSilentMonitor(); isListening = false; try { sr?.cancel() } catch (_: Exception) {} }
    fun destroy() { stopSilentMonitor(); try { sr?.destroy(); tts?.shutdown() } catch (_: Exception) {} }
}
