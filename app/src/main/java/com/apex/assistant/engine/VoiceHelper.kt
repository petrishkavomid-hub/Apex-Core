package com.apex.assistant.engine

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class VoiceHelper(private val ctx: Context, private val onSpeechDone: () -> Unit) {
    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    var isListening = false

    init {
        tts = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale("ru", "RU")
                tts?.setPitch(0.88f); tts?.setSpeechRate(0.98f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(id: String?) {}
                    override fun onError(id: String?) { onSpeechDone() }
                    override fun onDone(id: String?) { if (id == "LAST_SEG") onSpeechDone() }
                })
            }
        }
    }

    fun speak(raw: String) {
        stopSpeak()
        val parts = raw.split(Regex("(?<=[.!?;—])\\s+"))
            .map { it.replace(Regex("[^а-яА-ЯёЁa-zA-Z0-9\\s]"), " ").replace(Regex("\\s+"), " ").trim() }
            .filter { it.isNotEmpty() }
        if (parts.isEmpty()) { onSpeechDone(); return }
        parts.forEachIndexed { idx, part ->
            val mode = if (idx == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            val uid = if (idx == parts.lastIndex) "LAST_SEG" else "SEG_$idx"
            tts?.speak(part, mode, null, uid)
            if (idx < parts.lastIndex) tts?.playSilentUtterance(240L, TextToSpeech.QUEUE_ADD, "PAUSE_$idx")
        }
    }

    fun stopSpeak() { tts?.stop() }

    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        stopSpeak(); isListening = true; recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) { onRms(v) }
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { isListening = false }
                override fun onError(err: Int) { isListening = false; onResult(null) }
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
                override fun onResults(res: Bundle?) {
                    isListening = false
                    onResult(res?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull())
                }
            })
        }
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 60000L)
        }
        recognizer?.startListening(i)
    }

    fun stopListen() { isListening = false; recognizer?.stopListening() }
    fun destroy() { tts?.shutdown(); recognizer?.destroy() }
}
