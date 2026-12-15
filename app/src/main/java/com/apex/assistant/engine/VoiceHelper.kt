package com.apex.assistant.engine

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var speaking = false
    @Volatile private var monitoring = false
    @Volatile var isListening = false
        private set

    private var onVoiceDetectedCb: (() -> Unit)? = null
    private var onRmsCb: ((Float) -> Unit)? = null
    private var onResultCb: ((String?) -> Unit)? = null
    private var lastPartialText = ""

    private val wakeVariants = listOf(
        "апекс", "апикс", "апеск", "апенс", "апек", "аписк",
        "апексе", "апиксе", "опекс", "эпекс", "apex", "apeks", "apix"
    )

    init {
        tts = TextToSpeech(act) { st ->
            if (st == TextToSpeech.SUCCESS) {
                val ru = Locale("ru", "RU")
                tts?.language = ru
                val voices = tts?.voices
                // Ищем мужской голос (ruf / rud / male) без сильного искажения питча
                val male = voices?.firstOrNull { v ->
                    v.locale.language == "ru" &&
                        (v.name.contains("ruf", true) || v.name.contains("rud", true) || v.name.contains("male", true)) &&
                        !v.isNetworkConnectionRequired
                } ?: voices?.firstOrNull { v ->
                    v.locale.language == "ru" &&
                        (v.name.contains("ruf", true) || v.name.contains("rud", true) || v.name.contains("male", true))
                }
                if (male != null) {
                    tts?.voice = male
                    tts?.setPitch(0.92f)
                } else {
                    // Если мужской пакет не скачан на устройстве, оставляем естественный тембр без эффекта робота
                    tts?.setPitch(0.96f)
                }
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
        stopSpeak()
        val clean = text.replace(Regex("[*#_`\\[\\]]"), "").replace(Regex("\\s+"), " ").trim()
        if (clean.isEmpty() || !ttsReady) {
            speaking = false
            onDoneSpeaking()
            return
        }
        speaking = true
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "apex_voice")
    }

    fun stopSpeak() {
        speaking = false
        try {
            tts?.stop()
        } catch (e: Exception) {
            // ignore
        }
    }
        private fun ensureRecognizer() {
        if (recognizer == null && SpeechRecognizer.isRecognitionAvailable(act)) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(act)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onEndOfSpeech() {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onRmsChanged(rmsdB: Float) {
                    if (isListening) {
                        onRmsCb?.invoke(rmsdB.coerceIn(0f, 10f))
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = list?.firstOrNull()?.trim() ?: return
                    if (text.isNotEmpty()) lastPartialText = text

                    if (monitoring && !isListening) {
                        val low = text.lowercase()
                        if (wakeVariants.any { low.contains(it) }) {
                            // Слово «Апекс» поймано на лету! Сразу передаём управление в MainActivity
                            monitoring = false
                            isListening = true
                            onResultCb = null
                            mainHandler.post { onVoiceDetectedCb?.invoke() }
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val finalStr = (list?.firstOrNull() ?: lastPartialText).trim()
                    lastPartialText = ""

                    if (isListening) {
                        isListening = false
                        val cb = onResultCb
                        onResultCb = null
                        cb?.invoke(finalStr.ifBlank { null })
                    } else if (monitoring) {
                        val low = finalStr.lowercase()
                        if (wakeVariants.any { low.contains(it) }) {
                            monitoring = false
                            val cb = onResultCb
                            onResultCb = null
                            if (cb != null) cb.invoke(finalStr)
                            else onVoiceDetectedCb?.invoke()
                        } else {
                            restartMonitorDelayed(120)
                        }
                    }
                }

                override fun onError(error: Int) {
                    val partial = lastPartialText.trim()
                    lastPartialText = ""
                    if (isListening) {
                        isListening = false
                        val cb = onResultCb
                        onResultCb = null
                        cb?.invoke(partial.ifBlank { null })
                    } else if (monitoring) {
                        restartMonitorDelayed(250)
                    }
                }
            })
        }
    }

    private fun buildListenIntent(): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 600L)
        }
    }

    private fun restartMonitorDelayed(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (monitoring && !isListening) {
                try {
                    ensureRecognizer()
                    recognizer?.startListening(buildListenIntent())
                } catch (e: Exception) {
                    // ignore
                }
            }
        }, delayMs)
    }

    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (isListening) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        onVoiceDetectedCb = onVoiceDetected
        monitoring = true
        lastPartialText = ""
        mainHandler.post {
            try {
                ensureRecognizer()
                recognizer?.cancel()
                recognizer?.startListening(buildListenIntent())
            } catch (e: Exception) {
                restartMonitorDelayed(300)
            }
        }
    }

    fun stopSilentMonitor() {
        monitoring = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            try {
                recognizer?.cancel()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null)
            return
        }
        onRmsCb = onRms
        onResultCb = onResult

        // Если слово «Апекс» только что поймано в потоке — не перезапускаем микрофон, а дослушиваем эту же фразу до конца!
        if (isListening && recognizer != null) {
            return
        }

        monitoring = false
        isListening = true
        lastPartialText = ""
        mainHandler.post {
            try {
                ensureRecognizer()
                recognizer?.cancel()
                recognizer?.startListening(buildListenIntent())
            } catch (e: Exception) {
                isListening = false
                onResult(null)
            }
        }
    }

    fun stopListen() {
        isListening = false
        monitoring = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            try {
                recognizer?.cancel()
            } catch (e: Exception) {
                // ignore
            }
        }
    }

    fun destroy() {
        isListening = false
        monitoring = false
        mainHandler.removeCallbacksAndMessages(null)
        stopSpeak()
        try {
            recognizer?.destroy()
        } catch (e: Exception) {
            // ignore
        }
        recognizer = null
        try {
            tts?.shutdown()
        } catch (e: Exception) {
            // ignore
        }
    }
}
