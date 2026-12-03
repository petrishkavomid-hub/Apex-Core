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
    
