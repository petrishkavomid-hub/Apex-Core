package com.apex.assistant.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Base64
import com.apex.assistant.BuildConfig
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlin.math.abs

class CommandRecorder {
    @Volatile var isRecording = false
        private set

    private fun whisperUrl(): String {
        return String(Base64.decode("aHR0cHM6Ly9hcGkuZ3JvcS5jb20vb3BlbmFpL3YxL2F1ZGlvL3RyYW5zY3JpcHRpb25z", Base64.DEFAULT))
    }

    @SuppressLint("MissingPermission")
    fun recordAndTranscribe(onRms: (Float) -> Unit, onResult: (String?) -> Unit) {
        if (isRecording) return
        isRecording = true
        thread {
            val rate = 16000
            val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(3200)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf)
            } catch (_: Exception) {
                isRecording = false
                onResult(null)
                return@thread
            }

            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                isRecording = false
                onResult(null)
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
                while (isRecording) {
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
                        onRms((avg / 140f).coerceIn(0f, 10f))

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
                        if (spoke && now - lastVoiceAt > 700) break
                        if (!spoke && now - startedAt > 4000) break
                        if (now - startedAt > 12000) break
                    }
                }
            } catch (_: Exception) {
                // ignore
            } finally {
                try {
                    rec.stop()
                    rec.release()
                } catch (_: Exception) {
                    // ignore
                }
            }

            val raw = pcmOut.toByteArray()
            val text = if (spoke && raw.size > 3600) transcribeGroq(pcmToWav(raw, rate)) else null
            isRecording = false
            onResult(text)
        }
    }

    fun stop() {
        isRecording = false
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
        } catch (_: Exception) {
            null
        }
    }
}
