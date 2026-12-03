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
        val rootScroll = ScrollView(act).apply { setBackgroundColor(Color.parseColor("#EC000000")) }
        val nav = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(22), dp(18), dp(28))
        }

        val topBar = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        topBar.addView(TextView(act).apply {
            text = "APEX AI   5.0"; setTextColor(Color.WHITE); textSize = 14f; letterSpacing = 0.14f
            setTypeface(null, Typeface.BOLD); layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        topBar.addView(TextView(act).apply {
            text = "✕"; setTextColor(Color.WHITE); textSize = 18f; gravity = Gravity.CENTER
            background = Theme.glassBox(99f, act); layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
            applySpring(); setOnClickListener { onClose() }
        })

        val profile = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = Theme.glassBox(20f, act, Theme.BG_GLASS, Color.parseColor("#2E2E36"))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
        val ring = FrameLayout(act).apply {
            layoutParams = LinearLayout.LayoutParams(dp(58), dp(58))
            background = Theme.glassBox(99f, act, Color.BLACK, Color.WHITE)
            setPadding(dp(2), dp(2), dp(2), dp(2))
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
            text = prefs.getString("user_name", "Пользователь"); setTextColor(Color.WHITE); textSize = 18f; setTypeface(null, Typeface.BOLD)
        }
        nameCol.addView(nameTv)
        nameCol.addView(TextView(act).apply { text = "Нажмите, чтобы изменить имя"; setTextColor(Theme.TEXT_MUTED); textSize = 12f })
        profile.addView(ring); profile.addView(nameCol)

        fun tile(glyph: String, title: String, sub: String? = null, light: Boolean = false, click: () -> Unit): LinearLayout {
            val fill = if (light) Color.WHITE else Theme.BG_GLASS
            val stroke = if (light) Color.WHITE else Theme.BORDER_GLASS
            val fg = if (light) Color.BLACK else Color.WHITE
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(dp(10), dp(18), dp(10), dp(16))
                background = Theme.glassBox(20f, act, fill, stroke)
                layoutParams = LinearLayout.LayoutParams(0, dp(112), 1f).apply { setMargins(dp(5), dp(5), dp(5), dp(5)) }
                applySpring(); setOnClickListener { click() }
            }
            box.addView(TextView(act).apply {
                text = glyph; setTextColor(fg); textSize = 22f; gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(8))
            })
            box.addView(TextView(act).apply {
                text = title; setTextColor(fg); textSize = 13f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER; maxLines = 2
            })
            if (sub != null) {
                box.addView(TextView(act).apply {
                    text = sub; setTextColor(if (light) Color.DKGRAY else Theme.TEXT_MUTED); textSize = 10f; gravity = Gravity.CENTER; setPadding(0, dp(3), 0, 0)
                })
            }
            return box
        }

        val histScroll = ScrollView(act).apply {
            visibility = View.GONE; background = Theme.glassBox(18f, act)
            layoutParams = LinearLayout.LayoutParams(-1, dp(160)).apply { setMargins(dp(5), dp(6), dp(5), dp(8)) }
        }
        histList = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(8), dp(6), dp(8), dp(6)) }
        histScroll.addView(histList)

        var autoSpk = prefs.getBoolean("auto_speak", false)
        lateinit var spkSub: TextView

        val row1 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row1.addView(tile("+", "Новый чат", "Создать", true) { onNewChat(); onClose() })
        row1.addView(tile("≡", "История", "Диалоги") {
            expanded = !expanded
            if (expanded) {
                histScroll.alpha = 0f; histScroll.visibility = View.VISIBLE; histScroll.animate().alpha(1f).setDuration(200).start()
            } else {
                histScroll.animate().alpha(0f).setDuration(150).withEndAction { histScroll.visibility = View.GONE }.start()
            }
        })
        row1.addView(tile("✎", "Заметки", "Быстрые") { onClose(); Dialogs.showNotes(act) })

        val row2 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(tile("◉", "Голос ВКЛ", "Слушать") { onVoiceMode(true); onClose() })
        row2.addView(tile("○", "Голос ВЫКЛ", "Стоп") { onVoiceMode(false) })
        val spkTile = tile("◈", "Автоозвучка", if (autoSpk) "Включена" else "Выключена") {
            autoSpk = !autoSpk; prefs.edit().putBoolean("auto_speak", autoSpk).apply()
            spkSub.text = if (autoSpk) "Включена" else "Выключена"
            onAutoSpeakChanged(autoSpk)
        }
        spkSub = spkTile.getChildAt(2) as TextView
        row2.addView(spkTile)

        val row3 = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        row3.addView(tile("★", "Оценить", "Отзыв") { onClose(); Dialogs.showRating(act) })
        row3.addView(tile("❖", "Доступы", "Права") { onClose(); Dialogs.showPermissions(act) })
        row3.addView(tile("ⓘ", "О системе", "Apex 5.0") { onClose(); Dialogs.showAbout(act) })

        nav.addView(topBar); nav.addView(profile); nav.addView(row1); nav.addView(histScroll); nav.addView(row2); nav.addView(row3)
        listOf(profile, row1, row2, row3).forEachIndexed { i, v ->
            v.alpha = 0f; v.translationY = dp(16).toFloat()
            v.animate().alpha(1f).translationY(0f).setStartDelay((i * 45).toLong()).setDuration(240).start()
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
                maxLines = 1; setPadding(dp(12), dp(10), dp(12), dp(10))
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
