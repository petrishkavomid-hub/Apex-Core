package com.apex.assistant.engine

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.apex.assistant.voice.CommandRecorder
import com.apex.assistant.voice.SpeechSynthesizer
import com.apex.assistant.voice.WakeWordEngine

class VoiceHelper(private val act: Activity, private val onDoneSpeaking: () -> Unit) {
    private val synth = SpeechSynthesizer(act) {
        act.runOnUiThread { onDoneSpeaking() }
    }
    private val recorder = CommandRecorder()
    private var wakeEngine: WakeWordEngine? = null
    private var onWakeCallback: (() -> Unit)? = null

    @Volatile var isListening = false
        private set

    init {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            ensureWakeEngine().init()
        }
    }

    private fun ensureWakeEngine(): WakeWordEngine {
        var eng = wakeEngine
        if (eng == null) {
            eng = WakeWordEngine(act) {
                if (!isListening && !synth.isSpeaking) {
                    act.runOnUiThread { onWakeCallback?.invoke() }
                }
            }
            wakeEngine = eng
        }
        return eng
    }

    fun speak(text: String) {
        stopSilentMonitor()
        synth.speak(text)
    }

    fun stopSpeak() {
        synth.stop()
    }

    fun startSilentMonitor(onVoiceDetected: () -> Unit) {
        if (isListening || synth.isSpeaking) return
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            return
        }
        onWakeCallback = onVoiceDetected
        ensureWakeEngine().start()
    }

    fun stopSilentMonitor() {
        wakeEngine?.stop()
    }

    fun startListen(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        if (ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(act, arrayOf(Manifest.permission.RECORD_AUDIO), 101)
            onResult(null)
            return
        }
        stopSilentMonitor()
        isListening = true
        recorder.recordAndTranscribe(
            onRms = { rms -> act.runOnUiThread { onRms(rms) } },
            onResult = { text ->
                isListening = false
                act.runOnUiThread { onResult(text) }
            }
        )
    }

    fun stopListen() {
        isListening = false
        recorder.stop()
        stopSilentMonitor()
    }

    fun destroy() {
        isListening = false
        recorder.stop()
        wakeEngine?.destroy()
        synth.destroy()
    }
}
