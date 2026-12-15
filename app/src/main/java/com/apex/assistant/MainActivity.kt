package com.apex.assistant

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.drawerlayout.widget.DrawerLayout
import com.apex.assistant.engine.*
import com.apex.assistant.ui.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.concurrent.thread

class MainActivity : AppCompatActivity() {
    private lateinit var drawer: DrawerLayout
    private lateinit var side: SideDrawer
    private lateinit var hero: LinearLayout
    private lateinit var heroTitle: TextView
    private lateinit var scroll: ScrollView
    private lateinit var chatBox: LinearLayout
    private lateinit var input: EditText
    private lateinit var micBtn: ImageView
    private lateinit var photoChip: LinearLayout
    private lateinit var photoTxt: TextView

    private lateinit var voice: VoiceHelper
    private var activeSpeakBtn: TextView? = null
    private val pendingImgs = mutableListOf<String>()
    private var continuousVoice = false
    private var autoSpeak = false
    private var chatId = UUID.randomUUID().toString()
    private val msgs = mutableListOf<Pair<String, String>>()

    private val greetings = listOf(
        "Чем помочь сегодня?", "С чего начнём?", "Чем могу помочь?",
        "Добро пожаловать в Apex", "О чём подумаем сегодня?", "Какая задача стоит сейчас?",
        "Готов к работе. Спрашивай", "Что разберём в первую очередь?", "Есть идея или вопрос?",
        "Чем займёмся сегодня?", "Напиши или скажи — я слушаю", "Какой план на сегодня?"
    )

    private val pickAvatar = registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        uri ?: return@registerForActivityResult
        val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@registerForActivityResult
        val s = minOf(bmp.width, bmp.height)
        val sq = Bitmap.createBitmap(bmp, (bmp.width - s) / 2, (bmp.height - s) / 2, s, s)
        val sc = Bitmap.createScaledBitmap(sq, 180, 180, true)
        val out = ByteArrayOutputStream().also { sc.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        getSharedPreferences("apex_prefs", Context.MODE_PRIVATE).edit()
            .putString("avatar_b64", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)).apply()
        side.avatarIv.setImageBitmap(Theme.makeCircle(sc))
        Toast.makeText(this, "Аватарка обновлена", Toast.LENGTH_SHORT).show()
    }

    private val pickPhotos = registerForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        if (uris.isEmpty()) return@registerForActivityResult
        pendingImgs.clear()
        uris.take(4).forEach { uri ->
            val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@forEach
            val r = minOf(480f / bmp.width, 480f / bmp.height, 1f)
            val sc = Bitmap.createScaledBitmap(bmp, (bmp.width * r).toInt(), (bmp.height * r).toInt(), true)
            val out = ByteArrayOutputStream().also { sc.compress(Bitmap.CompressFormat.JPEG, 55, it) }
            pendingImgs.add(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
        }
        if (pendingImgs.isNotEmpty()) {
            photoTxt.text = if (pendingImgs.size == 1) "Изображение прикреплено" else "Прикреплено фото: ${pendingImgs.size}"
            photoChip.visibility = View.VISIBLE
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
        override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.BG_MAIN
        window.navigationBarColor = Theme.BG_MAIN

        val prefs = getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        continuousVoice = prefs.getBoolean("continuous_voice", false)
        autoSpeak = prefs.getBoolean("auto_speak", false)

        voice = VoiceHelper(this) {
            runOnUiThread {
                activeSpeakBtn?.text = "Озвучить"; activeSpeakBtn = null
                if (continuousVoice && !voice.isListening) {
                    micBtn.postDelayed({ if (continuousVoice && !voice.isListening) startWakeMonitor() }, 800)
                }
            }
        }

        drawer = DrawerLayout(this)
        val frame = FrameLayout(this).apply { setBackgroundColor(Theme.BG_MAIN) }
        frame.addView(ObsidianGridView(this), FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(10))
        }
        val menuBtn = TextView(this).apply {
            text = "☰"; setTextColor(Theme.TEXT_SUB); textSize = 21f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)); applySpring()
            setOnClickListener { drawer.openDrawer(Gravity.START) }
        }
        val title = TextView(this).apply {
            text = "APEX AI   5.0"; setTextColor(Color.WHITE); textSize = 15f; letterSpacing = 0.1f
            setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        val newTop = TextView(this).apply {
            text = "+"; setTextColor(Color.WHITE); textSize = 24f; gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40)); applySpring()
            setOnClickListener { resetChat() }
        }
        top.addView(menuBtn); top.addView(title); top.addView(newTop)

        val center = FrameLayout(this).apply { layoutParams = LinearLayout.LayoutParams(-1, 0, 1f) }
        hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(24), 0, dp(24), dp(28))
        }
        hero.addView(LiquidOrbView(this).apply { layoutParams = LinearLayout.LayoutParams(dp(195), dp(195)) })
        heroTitle = TextView(this).apply {
            text = greetings.random(); setTextColor(Color.WHITE); textSize = 23f
            gravity = Gravity.CENTER; setTypeface(null, Typeface.BOLD); setPadding(0, dp(16), 0, dp(6))
        }
        hero.addView(heroTitle)
        hero.addView(TextView(this).apply {
            text = "Голосовой и текстовый интеллект"; setTextColor(Theme.TEXT_MUTED); textSize = 13f; gravity = Gravity.CENTER
        })

        scroll = ScrollView(this).apply { visibility = View.GONE }
        chatBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(12), dp(16), dp(16)) }
        scroll.addView(chatBox)
        center.addView(hero); center.addView(scroll)

        photoChip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE
            setPadding(dp(14), dp(6), dp(14), dp(6)); background = Theme.glassBox(14f, this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(16); bottomMargin = dp(6) }
        }
        photoTxt = TextView(this).apply { setTextColor(Color.WHITE); textSize = 12f }
        val rmPhoto = TextView(this).apply {
            text = "   ×"; setTextColor(Color.parseColor("#F87171")); textSize = 15f
            setOnClickListener { pendingImgs.clear(); photoChip.visibility = View.GONE }
        }
        photoChip.addView(photoTxt); photoChip.addView(rmPhoto)

        val cap = LiquidCapsuleLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(4), dp(12), dp(12)) }
        }
        val capIn = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6)); background = Theme.glassBox(24f, this@MainActivity, Theme.BG_PANEL, Color.TRANSPARENT)
        }
        val addBtn = TextView(this).apply {
            text = "+"; setTextColor(Theme.TEXT_SUB); textSize = 21f; gravity = Gravity.CENTER
            background = Theme.glassBox(99f, this@MainActivity); layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            applySpring(); setOnClickListener { pickPhotos.launch("image/*") }
        }
        input = EditText(this).apply {
            hint = "Запрос к Apex AI..."; setHintTextColor(Theme.TEXT_MUTED); setTextColor(Color.WHITE)
            textSize = 15f; maxLines = 4; background = null; setPadding(dp(12), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        micBtn = ImageView(this).apply {
            setImageResource(android.R.drawable.ic_btn_speak_now); setColorFilter(Color.WHITE)
            setPadding(dp(8), dp(8), dp(8), dp(8)); background = Theme.glassBox(99f, this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply { rightMargin = dp(6) }
            applySpring(); setOnClickListener { toggleMic(false) }
        }
        val sendBtn = TextView(this).apply {
            text = "↑"; setTextColor(Color.BLACK); textSize = 18f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; background = Theme.glassBox(99f, this@MainActivity, Color.WHITE, Color.WHITE)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)); applySpring(); setOnClickListener { send() }
        }
        capIn.addView(addBtn); capIn.addView(input); capIn.addView(micBtn); capIn.addView(sendBtn); cap.addView(capIn)
        col.addView(top); col.addView(center); col.addView(photoChip); col.addView(cap); frame.addView(col)
                side = SideDrawer(this,
            onPickAvatar = { pickAvatar.launch("image/*") },
            onNewChat = { resetChat() },
            onLoadChat = { id, list -> loadChat(id, list) },
            onVoiceMode = { on ->
                continuousVoice = on; prefs.edit().putBoolean("continuous_voice", on).apply()
                Toast.makeText(this, if (on) "Голосовой режим включён" else "Голосовой режим выключен", Toast.LENGTH_SHORT).show()
                if (on) startWakeMonitor()
                else { voice.stopListen(); voice.stopSpeak(); micBtn.setColorFilter(Color.WHITE) }
            },
            onAutoSpeakChanged = { autoSpeak = it },
            onClose = { drawer.closeDrawers() }
        )
        drawer.addView(frame, DrawerLayout.LayoutParams(-1, -1))
        drawer.addView(side.build(), DrawerLayout.LayoutParams(-1, -1, Gravity.START))

        val root = FrameLayout(this)
        root.addView(drawer, DrawerLayout.LayoutParams(-1, -1))
        val splash = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val splashLogo = ImageView(this).apply {
            Theme.whiteLogoBitmap(this@MainActivity)?.let { setImageBitmap(it) }
            layoutParams = FrameLayout.LayoutParams(dp(115), dp(115), Gravity.CENTER)
        }
        splash.addView(splashLogo)
        root.addView(splash, FrameLayout.LayoutParams(-1, -1))
        setContentView(root)

        fun beat(delay: Long, peak: Float, dur: Long) {
            splashLogo.postDelayed({
                splashLogo.animate().scaleX(peak).scaleY(peak).setDuration(dur).withEndAction {
                    splashLogo.animate().scaleX(1f).scaleY(1f).setDuration(dur + 40).start()
                }.start()
            }, delay)
        }
        beat(150, 1.15f, 130); beat(430, 1.11f, 120)
        beat(920, 1.15f, 130); beat(1200, 1.11f, 120)
        splash.postDelayed({
            splash.animate().alpha(0f).setDuration(260).withEndAction {
                root.removeView(splash); checkSub(); UpdateChecker.check(this)
                if (continuousVoice) startWakeMonitor()
            }.start()
        }, 1580)
        side.refreshHistory()
    }

    private fun checkSub() {
        val prefs = getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        val u = prefs.getString("tg_user", "") ?: ""
        if (u.isBlank()) { showSubGate(false); return }
        thread {
            val (ok, _) = TelegramGate.checkSubscription(u)
            if (!ok) runOnUiThread { showSubGate(true) }
        }
    }

    private fun showSubGate(unsub: Boolean) {
        val prefs = getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        var visitedChannel = false
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(22), dp(22), dp(22))
            background = Theme.glassBox(20f, this@MainActivity, Theme.BG_PANEL, Color.parseColor("#2E2E36"))
        }
        box.addView(TextView(this).apply {
            text = if (unsub) "Подписка на канал приостановлена" else "Доступ к Apex AI"
            setTextColor(Color.WHITE); textSize = 18f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = "Для использования ассистента подпишитесь на наш Telegram-канал и подтвердите доступ."
            setTextColor(Theme.TEXT_SUB); textSize = 14f; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(16))
        })
        val subBtn = TextView(this).apply {
            text = "Подписаться на канал"; setTextColor(Color.BLACK); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(14), dp(12), dp(14), dp(12))
            background = Theme.glassBox(14f, this@MainActivity, Color.WHITE, Color.WHITE)
            setOnClickListener {
                visitedChannel = true
                val url = Uri.Builder().scheme("https").authority("t.me").appendPath("Apexassistantcore").build()
                startActivity(Intent(Intent.ACTION_VIEW, url))
            }
        }
        val okBtn = TextView(this).apply {
            text = "Проверить подписку"; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(14), dp(12), dp(14), dp(12))
            background = Theme.glassBox(14f, this@MainActivity)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
        }
        box.addView(subBtn); box.addView(okBtn)
        val dlg = AlertDialog.Builder(this).setView(box).setCancelable(false).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        okBtn.setOnClickListener {
            if (!visitedChannel) {
                Toast.makeText(this, "Сначала нажмите «Подписаться на канал» и подпишитесь", Toast.LENGTH_SHORT).show()
            } else {
                prefs.edit().putString("tg_user", "member").apply(); dlg.dismiss()
            }
        }
        dlg.show()
    }

    private fun resetChat() {
        chatId = UUID.randomUUID().toString(); msgs.clear(); chatBox.removeAllViews()
        heroTitle.text = greetings.random()
        scroll.visibility = View.GONE; hero.alpha = 0f; hero.visibility = View.VISIBLE
        hero.animate().alpha(1f).setDuration(220).start(); voice.stopSpeak()
    }

    private fun loadChat(id: String, list: List<Pair<String, String>>) {
        chatId = id; msgs.clear(); chatBox.removeAllViews()
        hero.visibility = View.GONE; scroll.visibility = View.VISIBLE
        list.forEach { (r, t) ->
            msgs.add(r to t)
            if (r == "user") ChatBubbles.addUser(this, chatBox, scroll, t)
            else ChatBubbles.addBot(this, chatBox, scroll, t) { btn -> handleSpeak(t, btn) }
        }
    }

    private fun handleSpeak(text: String, btn: TextView) {
        if (activeSpeakBtn == btn) { voice.stopSpeak(); btn.text = "Озвучить"; activeSpeakBtn = null }
        else { activeSpeakBtn?.text = "Озвучить"; activeSpeakBtn = btn; btn.text = "Стоп"; voice.speak(text) }
    }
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

    
