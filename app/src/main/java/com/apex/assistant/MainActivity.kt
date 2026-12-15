    private fun startWakeMonitor() {
        if (!continuousVoice) return
        micBtn.setColorFilter(Color.parseColor("#A1A1AA"))
        voice.startSilentMonitor {
            if (continuousVoice && !voice.isListening) toggleMic(true)
        }
    }

    private fun isWakeWord(low: String): Boolean {
        return listOf(
            "апекс", "апикс", "апеск", "апенс", "апек", "аписк",
            "апексе", "апиксе", "опекс", "эпекс", "apex", "apeks", "apix"
        ).any { low.contains(it) }
    }

    private fun extractAfterWake(raw: String): String {
        return raw.replace(
            Regex(".*?(апексе|апиксе|апекс|апикс|апеск|апенс|апек|аписк|опекс|эпекс|apex|apeks|apix)[,.:;!?\\s-]*", RegexOption.IGNORE_CASE),
            ""
        ).trim()
    }

    private fun isStopWord(low: String): Boolean {
        return listOf("стоп", "хватит", "замолчи", "заткнись", "тихо", "остановись").any { low.contains(it) }
    }

    private fun toggleMic(wakeWordMode: Boolean = false) {
        if (!wakeWordMode) {
            voice.stopSpeak()
            activeSpeakBtn?.text = "Озвучить"; activeSpeakBtn = null
            if (voice.isListening || continuousVoice) {
                continuousVoice = false
                getSharedPreferences("apex_prefs", Context.MODE_PRIVATE).edit()
                    .putBoolean("continuous_voice", false).apply()
                voice.stopListen()
                micBtn.setColorFilter(Color.WHITE)
                micBtn.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                return
            }
        }

        micBtn.setColorFilter(if (wakeWordMode) Color.parseColor("#A1A1AA") else Color.parseColor("#EF4444"))
        voice.startListen(
            onRms = { v -> if (!wakeWordMode) { val s = 1f + v.coerceIn(0f, 10f) / 35f; micBtn.scaleX = s; micBtn.scaleY = s } },
            onResult = { said ->
                micBtn.setColorFilter(Color.WHITE); micBtn.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                val clean = said?.trim() ?: ""
                val low = clean.lowercase()

                if (!wakeWordMode) {
                    continuousVoice = true
                    getSharedPreferences("apex_prefs", Context.MODE_PRIVATE).edit()
                        .putBoolean("continuous_voice", true).apply()
                }

                if (clean.isEmpty()) {
                    if (continuousVoice) startWakeMonitor()
                    return@startListen
                }

                if (isStopWord(low)) {
                    voice.stopSpeak()
                    if (continuousVoice) startWakeMonitor()
                    return@startListen
                }

                if (wakeWordMode) {
                    if (isWakeWord(low)) {
                        voice.stopSpeak()
                        activeSpeakBtn?.text = "Озвучить"; activeSpeakBtn = null
                        val cmd = extractAfterWake(clean)
                        if (cmd.length > 1) {
                            send(cmd)
                        } else {
                            micBtn.setColorFilter(Color.parseColor("#EF4444"))
                            toggleMic(false)
                        }
                    } else if (continuousVoice) {
                        startWakeMonitor()
                    }
                } else {
                    val cmd = if (isWakeWord(low)) extractAfterWake(clean) else clean
                    if (cmd.isNotEmpty()) {
                        send(cmd)
                    } else if (continuousVoice) {
                        startWakeMonitor()
                    }
                }
            }
        )
    }
    private fun send(voiceText: String? = null) {
        val txt = (voiceText ?: input.text.toString()).trim()
        val imgs = pendingImgs.toList()
        if (txt.isEmpty() && imgs.isEmpty()) return
        val u = getSharedPreferences("apex_prefs", Context.MODE_PRIVATE).getString("tg_user", "") ?: ""
        if (u.isBlank()) { showSubGate(false); return }
        if (voiceText == null) input.setText("")
        pendingImgs.clear(); photoChip.visibility = View.GONE
        if (hero.visibility == View.VISIBLE) {
            hero.animate().alpha(0f).setDuration(160).withEndAction { hero.visibility = View.GONE; scroll.visibility = View.VISIBLE }.start()
        }
        val tag = when {
            imgs.size == 1 -> "[Изображение] $txt".trim()
            imgs.size > 1 -> "[Фото: ${imgs.size}] $txt".trim()
            else -> txt
        }
        ChatBubbles.addUser(this, chatBox, scroll, tag)
        msgs.add("user" to txt.ifBlank { "Опиши изображения" }); saveChat()
        val think = ChatBubbles.addThinking(this, chatBox, scroll)
        val snap = msgs.toList()

        if (voiceText != null && continuousVoice) {
            startWakeMonitor()
        }

        thread {
            val local = if (imgs.isEmpty()) DeviceCommands.tryExecute(this, txt) else null
            val reply = local ?: AiClient.ask(snap, imgs)
            runOnUiThread {
                chatBox.removeView(think); msgs.add("assistant" to reply)
                ChatBubbles.addBot(this, chatBox, scroll, reply) { btn -> handleSpeak(reply, btn) }
                saveChat()
                if (voiceText != null || autoSpeak) voice.speak(reply)
            }
        }
    }

    private fun saveChat() {
        if (msgs.isEmpty()) return
        val prefs = getSharedPreferences("apex_chats", Context.MODE_PRIVATE)
        val all = JSONObject(prefs.getString("data", "{}") ?: "{}")
        val arr = JSONArray().apply { msgs.forEach { (r, t) -> put(JSONObject().put("r", r).put("t", t)) } }
        all.put(chatId, JSONObject().put("title", msgs.first().second.take(32)).put("msgs", arr))
        prefs.edit().putString("data", all.toString()).apply(); side.refreshHistory()
    }

    override fun onPause() {
        voice.stopSilentMonitor()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (continuousVoice && !voice.isListening) startWakeMonitor()
    }

    override fun onDestroy() { voice.destroy(); super.onDestroy() }
}
    
    
