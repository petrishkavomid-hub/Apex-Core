package com.apex.assistant.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.*
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

class SideDrawer(
    private val act: Activity,
    private val onPickAvatar: () -> Unit,
    private val onNewChat: () -> Unit,
    private val onLoadChat: (String, List<Pair<String, String>>) -> Unit,
    private val onVoiceMode: (Boolean) -> Unit,
    private val onAutoSpeakChanged: (Boolean) -> Unit,
    private val onClose: () -> Unit
) {
    lateinit var avatarIv: ImageView
    lateinit var nameTv: TextView
    private lateinit var histList: LinearLayout
    private var expanded = false
    private fun dp(v: Int) = (v * act.resources.displayMetrics.density).toInt()

    fun build(): ScrollView {
        val prefs = act.getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        val rootScroll = ScrollView(act).apply { setBackgroundColor(Theme.BG_PANEL) }
        val nav = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(22), dp(16), dp(24))
        }

        val profile = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14)); background = Theme.glassBox(16f, act)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        avatarIv = ImageView(act).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54)); scaleType = ImageView.ScaleType.CENTER_CROP
            val b64 = prefs.getString("avatar_b64", null)
            val bmp = if (!b64.isNullOrBlank()) {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else Theme.whiteLogoBitmap(act)
            if (bmp != null) setImageBitmap(Theme.makeCircle(bmp))
            setOnClickListener { onPickAvatar() }
        }
        val nameCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener { editName() }
        }
        nameTv = TextView(act).apply {
            text = prefs.getString("user_name", "Пользователь"); setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, Typeface.BOLD)
        }
        nameCol.addView(nameTv)
        nameCol.addView(TextView(act).apply { text = "Нажмите для смены ника"; setTextColor(Theme.TEXT_MUTED); textSize = 12f })
        profile.addView(avatarIv); profile.addView(nameCol)

        val newBtn = TextView(act).apply {
            text = "+   Новый диалог"; setTextColor(Color.WHITE); textSize = 16f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = Theme.glassBox(14f, act, Theme.ACCENT_DARK, Theme.ACCENT)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            applySpring(); setOnClickListener { onNewChat(); onClose() }
        }

        val histScroll = ScrollView(act).apply {
            visibility = View.GONE; layoutParams = LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(10) }
        }
        histList = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        histScroll.addView(histList)

        val histToggle = TextView(act).apply {
            text = "История диалогов   ▾"; setTextColor(Theme.TEXT_SUB); textSize = 15f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = Theme.glassBox(14f, act)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            setOnClickListener {
                expanded = !expanded
                text = if (expanded) "История диалогов   ▴" else "История диалогов   ▾"
                if (expanded) {
                    histScroll.alpha = 0f; histScroll.visibility = View.VISIBLE; histScroll.animate().alpha(1f).setDuration(200).start()
                } else {
                    histScroll.animate().alpha(0f).setDuration(150).withEndAction { histScroll.visibility = View.GONE }.start()
                }
            }
        }

        fun cardItem(label: String, color: Int = Theme.TEXT_MAIN, click: () -> Unit) = TextView(act).apply {
            text = label; setTextColor(color); textSize = 15f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = Theme.glassBox(14f, act)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            applySpring(); setOnClickListener { click() }
        }

        val voiceOn = cardItem("Включить голосовой режим", Theme.ACCENT) { onVoiceMode(true); onClose() }
        val voiceOff = cardItem("Выключить голосовой режим", Color.parseColor("#F87171")) { onVoiceMode(false) }

        var autoSpk = prefs.getBoolean("auto_speak", false)
        val speakBtn = TextView(act).apply {
            text = if (autoSpk) "Автоозвучка ответов: ВКЛ" else "Автоозвучка ответов: ВЫКЛ"
            setTextColor(if (autoSpk) Theme.ACCENT else Theme.TEXT_MAIN); textSize = 15f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = Theme.glassBox(14f, act)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            setOnClickListener {
                autoSpk = !autoSpk; prefs.edit().putBoolean("auto_speak", autoSpk).apply()
                text = if (autoSpk) "Автоозвучка ответов: ВКЛ" else "Автоозвучка ответов: ВЫКЛ"
                setTextColor(if (autoSpk) Theme.ACCENT else Theme.TEXT_MAIN); onAutoSpeakChanged(autoSpk)
            }
        }

        val notesBtn = cardItem("Быстрые заметки") { onClose(); Dialogs.showNotes(act) }
        val div = View(act).apply { setBackgroundColor(Theme.BORDER_GLASS); layoutParams = LinearLayout.LayoutParams(-1, 1).apply { setMargins(0, dp(4), 0, dp(12)) } }
        val rateBtn = cardItem("Оценить Apex AI", Theme.ACCENT) { onClose(); Dialogs.showRating(act) }
        val permBtn = cardItem("Разрешения") { onClose(); Dialogs.showPermissions(act) }
        val aboutBtn = cardItem("О приложении") { onClose(); Dialogs.showAbout(act) }

        nav.addView(profile); nav.addView(newBtn); nav.addView(histToggle); nav.addView(histScroll)
        nav.addView(voiceOn); nav.addView(voiceOff); nav.addView(speakBtn); nav.addView(notesBtn)
        nav.addView(div); nav.addView(rateBtn); nav.addView(permBtn); nav.addView(aboutBtn)
        rootScroll.addView(nav)
        return rootScroll
    }

    private fun editName() {
        val prefs = act.getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        val et = EditText(act).apply {
            setText(prefs.getString("user_name", "Пользователь")); setTextColor(Color.WHITE)
            setPadding(dp(14), dp(12), dp(14), dp(12)); background = Theme.glassBox(12f, act)
        }
        AlertDialog.Builder(act).setTitle("Изменить никнейм").setView(et)
            .setPositiveButton("Сохранить") { _, _ ->
                val n = et.text.toString().trim().ifBlank { "Пользователь" }
                prefs.edit().putString("user_name", n).apply(); nameTv.text = n
            }.setNegativeButton("Отмена", null).show()
    }

    fun refreshHistory() {
        histList.removeAllViews()
        val prefs = act.getSharedPreferences("apex_chats", Context.MODE_PRIVATE)
        val all = JSONObject(prefs.getString("data", "{}") ?: "{}")
        all.keys().forEach { id ->
            val obj = all.optJSONObject(id) ?: return@forEach
            val tv = TextView(act).apply {
                text = "—  " + obj.optString("title", "Диалог"); setTextColor(Theme.TEXT_SUB); textSize = 14f
                maxLines = 1; setPadding(dp(14), dp(10), dp(14), dp(10))
                setOnClickListener {
                    val arr = obj.optJSONArray("msgs") ?: JSONArray()
                    val list = mutableListOf<Pair<String, String>>()
                    for (i in 0 until arr.length()) list.add(arr.getJSONObject(i).getString("r") to arr.getJSONObject(i).getString("t"))
                    onLoadChat(id, list); onClose()
                }
                setOnLongClickListener {
                    all.remove(id); prefs.edit().putString("data", all.toString()).apply(); refreshHistory()
                    Toast.makeText(act, "Диалог удалён", Toast.LENGTH_SHORT).show(); true
                }
            }
            histList.addView(tv)
        }
    }
}
