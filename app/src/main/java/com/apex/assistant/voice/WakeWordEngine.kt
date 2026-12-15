package com.apex.assistant.voice

import android.content.Context
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import kotlin.concurrent.thread

class WakeWordEngine(
    private val ctx: Context,
    private val onWakeDetected: (String) -> Unit
) {
    private var model: Model? = null
    private var speechService: SpeechService? = null
    @Volatile private var isInitializing = false
    @Volatile var isRunning = false
        private set

    private val wakeWords = listOf(
        "апекс", "апикс", "апеск", "апенс", "апек", "аписк",
        "апексе", "апиксе", "опекс", "эпекс", "apex"
    )

    fun init(onReady: (() -> Unit)? = null) {
        if (model != null) {
            onReady?.invoke()
            return
        }
        if (isInitializing) return
        isInitializing = true
        StorageService.unpack(
            ctx,
            "model-ru",
            "vosk-model-ru",
            { loadedModel ->
                model = loadedModel
                isInitializing = false
                onReady?.invoke()
            },
            {
                isInitializing = false
            }
        )
    }

    fun start() {
        if (isRunning) return
        val m = model
        if (m == null) {
            init { start() }
            return
        }
        try {
            val rec = Recognizer(m, 16000.0f)
            val service = SpeechService(rec, 16000.0f)
            speechService = service
            isRunning = true
            service.startListening(object : RecognitionListener {
                override fun onPartialResult(hypothesis: String?) {
                    checkText(hypothesis)
                }

                override fun onResult(hypothesis: String?) {
                    checkText(hypothesis)
                }

                override fun onFinalResult(hypothesis: String?) {
                    checkText(hypothesis)
                }

                override fun onError(e: Exception?) {
                    // ignore
                }

                override fun onTimeout() {
                    // ignore
                }
            })
        } catch (_: Exception) {
            isRunning = false
        }
    }

    private fun checkText(jsonStr: String?) {
        if (!isRunning || jsonStr.isNullOrBlank()) return
        try {
            val obj = JSONObject(jsonStr)
            val text = (obj.optString("partial").ifBlank { obj.optString("text") }).lowercase().trim()
            if (text.isEmpty()) return
            if (wakeWords.any { text.contains(it) }) {
                stop()
                onWakeDetected(text)
            }
        } catch (_: Exception) {
            // ignore
        }
    }

    fun stop() {
        isRunning = false
        try {
            speechService?.stop()
            speechService?.shutdown()
        } catch (_: Exception) {
            // ignore
        }
        speechService = null
    }

    fun destroy() {
        stop()
        thread {
            try {
                model?.close()
            } catch (_: Exception) {
                // ignore
            }
            model = null
        }
    }
}
