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
        
