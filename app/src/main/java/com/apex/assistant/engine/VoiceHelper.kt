package com.apex.assistant.engine

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import java.util.Locale

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var sr: SpeechRecognizer? = null
    private val audio = act.getSystemService(Context.AUDIO_SERVICE) as AudioManager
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
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) { onDoneSpeaking() }
            override fun onError(id: String?) { onDoneSpeaking() }
        })
    }

    private fun setBeepMuted(mute: Boolean) {
        try {
            val dir = if (mute) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE
            audio.adjustStreamVolume(AudioManager.STREAM_NOTIFICATION, dir, 0)
            audio.adjustStreamVolume(AudioManager.STREAM_SYSTEM, dir, 0)
        } catch (_: Exception) {}
    }

    fun speak(text: String) {
        if (!ttsReady) { onDoneSpeaking(); return }
        val clean = text.replace(Regex("[*#_`]"), "").trim()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_utterance")
    }

    fun stopSpeak() { tts?.stop() }

    fun startListen(silent: Boolean = false, onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null); return
        }
        stopSpeak()
        isListening = true
        if (silent) setBeepMuted(true)
        sr?.destroy()
        sr = SpeechRecognizer.createSpeechRecognizer(act).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) { onRms(rmsdB) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(err: Int) {
                    isListening = false
                    if (silent) setBeepMuted(false)
                    onResult(null)
                }
                override fun onResults(res: Bundle?) {
                    isListening = false
                    if (silent) setBeepMuted(false)
                    onResult(res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                }
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        }
        sr?.startListening(intent)
    }

    fun stopListen() {
        isListening = false
        setBeepMuted(false)
        sr?.cancel()
    }

    fun destroy() {
        setBeepMuted(false)
        sr?.destroy(); tts?.shutdown()
    }
}
