package com.apex.assistant.engine

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.abs

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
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

    private fun muteBeepBriefly() {
        try {
            val am = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val prevSys = am.getStreamVolume(AudioManager.STREAM_SYSTEM)
            val prevNotif = am.getStreamVolume(AudioManager.STREAM_NOTIFICATION)
            am.setStreamVolume(AudioManager.STREAM_SYSTEM, 0, 0)
            am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, 0, 0)
            mainHandler.postDelayed({
                try {
                    am.setStreamVolume(AudioManager.STREAM_SYSTEM, prevSys, 0)
                    am.setStreamVolume(AudioManager.STREAM_NOTIFICATION, prevNotif, 0)
                } catch (_: Exception) {}
            }, 450)
        } catch (_: Exception) {}
    }

    fun speak(text: String) {
        if (!ttsReady) { speaking = false; onDoneSpeaking(); return }
        stopSilentMonitor()
        speaking = true
        val clean = text.replace(Regex("[*#_`]"), "").trim()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
    }

    fun stopSpeak() { speaking = false; tts?.stop() }

    @SuppressLint("MissingPermission")
    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (monitoring || isListening || speaking) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        monitoring = true
        thread {
            Thread.sleep(900)
            if (!monitoring || isListening || speaking) { monitoring = false; return@thread }
            val rate = 8000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) { monitoring = false; return@thread }
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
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
                        if (avg > 950) hits++ else hits = 0
                        if (hits >= 3) {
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
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3500L)
        }
        try { sr?.startListening(intent) } catch (_: Exception) { isListening = false; onResult(null) }
    }

    fun stopListen() { stopSilentMonitor(); isListening = false; try { sr?.cancel() } catch (_: Exception) {} }
    fun destroy() { stopSilentMonitor(); try { sr?.destroy(); tts?.shutdown() } catch (_: Exception) {} }
}
