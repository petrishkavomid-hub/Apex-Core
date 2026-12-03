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
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = Theme.glassBox(18f, act, Theme.BG_GLASS, Color.parseColor("#2B3B55"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        val ring = FrameLayout(act).apply {
            layoutParams = LinearLayout.LayoutParams(dp(64), dp(64))
            background = Theme.glassBox(99f, act, Theme.BG_MAIN, Theme.ACCENT)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        avatarIv = ImageView(act).apply {
            layoutParams = FrameLayout.LayoutParams(-1, -1); scaleType = ImageView.ScaleType.CENTER_CROP
            val b64 = prefs.getString("avatar_b64", null)
            val bmp = if (!b64.isNullOrBlank()) {
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            } else Theme.whiteLogoBitmap(act)
            if (bmp != null) setImageBitmap(Theme.makeCircle(bmp))
            setOnClickListener { onPickAvatar() }
        }
        ring.addView(avatarIv)
        val nameCol = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(14), 0, 0, 0)
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
            setOnClickListener { editName() }
        }
        nameTv = TextView(act).apply {
            text = prefs.getString("user_name", "Пользователь"); setTextColor(Color.WHITE); textSize = 17f; setTypeface(null, Typeface.BOLD)
        }
        nameCol.addView(nameTv)
        nameCol.addView(TextView(act).apply { text = "APEX CORE ID  •  ИЗМЕНИТЬ"; setTextColor(Theme.ACCENT); textSize = 10f; letterSpacing = 0.08f })
        profile.addView(ring); profile.addView(nameCol)

        fun hudItem(tag: String, label: String, badge: String? = null, accent: Int = Theme.ACCENT, click: () -> Unit): LinearLayout {
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), dp(13), dp(14), dp(13))
                background = Theme.glassBox(14f, act)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(9) }
                applySpring(); setOnClickListener { click() }
            }
            val bar = View(act).apply {
                setBackgroundColor(accent)
                layoutParams = LinearLayout.LayoutParams(dp(3), dp(22)).apply { rightMargin = dp(12) }
            }
            val col = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) }
            col.addView(TextView(act).apply { text = tag; setTextColor(Theme.TEXT_MUTED); textSize = 9f; letterSpacing = 0.12f })
            col.addView(TextView(act).apply { text = label; setTextColor(Theme.TEXT_MAIN); textSize = 14f; setTypeface(null, Typeface.BOLD) })
            row.addView(bar); row.addView(col)
            if (badge != null) {
                row.addView(TextView(act).apply {
                    text = badge; setTextColor(accent); textSize = 10f; setTypeface(null, Typeface.BOLD)
                    setPadding(dp(8), dp(4), dp(8), dp(4)); background = Theme.glassBox(8f, act, Theme.BG_MAIN, accent)
                })
            }
            return row
        }

        val newBtn = hudItem("SESSION", "Новый диалог", "NEW", Theme.ACCENT) { onNewChat(); onClose() }

        val histScroll = ScrollView(act).apply {
            visibility = View.GONE; layoutParams = LinearLayout.LayoutParams(-1, dp(160)).apply { bottomMargin = dp(9) }
        }
        histList = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        histScroll.addView(histList)

        val histToggle = hudItem("ARCHIVE", "История диалогов", "▾", Theme.TEXT_SUB) {
            expanded = !expanded
            if (expanded) {
                histScroll.alpha = 0f; histScroll.visibility = View.VISIBLE; histScroll.animate().alpha(1f).setDuration(200).start()
            } else {
                histScroll.animate().alpha(0f).setDuration(150).withEndAction { histScroll.visibility = View.GONE }.start()
            }
        }

        val voiceOn = hudItem("VOICE ENGINE", "Включить голосовой режим", "ON", Theme.ACCENT) { onVoiceMode(true); onClose() }
        val voiceOff = hudItem("VOICE ENGINE", "Выключить голосовой режим", "OFF", Color.parseColor("#F87171")) { onVoiceMode(false) }

        var autoSpk = prefs.getBoolean("auto_speak", false)
        lateinit var speakBadge: TextView
        val speakBtn = hudItem("SYNTHESIS", "Автоозвучка ответов", if (autoSpk) "ВКЛ" else "ВЫКЛ", if (autoSpk) Theme.ACCENT else Theme.TEXT_MUTED) {
            autoSpk = !autoSpk; prefs.edit().putBoolean("auto_speak", autoSpk).apply()
            speakBadge.text = if (autoSpk) "ВКЛ" else "ВЫКЛ"
            speakBadge.setTextColor(if (autoSpk) Theme.ACCENT else Theme.TEXT_MUTED)
            onAutoSpeakChanged(autoSpk)
        }
        speakBadge = speakBtn.getChildAt(2) as TextView

        val notesBtn = hudItem("MEMORY", "Быстрые заметки", null, Theme.TEXT_SUB) { onClose(); Dialogs.showNotes(act) }
        val rateBtn = hudItem("FEEDBACK", "Оценить Apex AI", "★", Theme.ACCENT) { onClose(); Dialogs.showRating(act) }
        val permBtn = hudItem("SECURITY", "Разрешения устройства", null, Theme.TEXT_SUB) { onClose(); Dialogs.showPermissions(act) }
        val aboutBtn = hudItem("SYSTEM", "О приложении", "5.0", Theme.TEXT_SUB) { onClose(); Dialogs.showAbout(act) }

        listOf(profile, newBtn, histToggle, histScroll, voiceOn, voiceOff, speakBtn, notesBtn, rateBtn, permBtn, aboutBtn).forEachIndexed { i, v ->
            nav.addView(v)
            v.alpha = 0f; v.translationX = -dp(16).toFloat()
            v.animate().alpha(1f).translationX(0f).setStartDelay((i * 35).toLong()).setDuration(240).start()
        }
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
                text = "›  " + obj.optString("title", "Диалог"); setTextColor(Theme.TEXT_SUB); textSize = 14f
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
