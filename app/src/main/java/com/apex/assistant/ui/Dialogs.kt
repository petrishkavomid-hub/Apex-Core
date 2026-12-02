package com.apex.assistant.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.widget.*
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.apex.assistant.engine.TelegramGate
import kotlin.concurrent.thread

object Dialogs {
    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun showNotes(ctx: Context) {
        val prefs = ctx.getSharedPreferences("apex_prefs", Context.MODE_PRIVATE)
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 20), dp(ctx, 20), dp(ctx, 20), dp(ctx, 18))
            background = Theme.glassBox(20f, ctx, Theme.BG_PANEL, Theme.ACCENT_DARK)
        }
        val title = TextView(ctx).apply {
            text = "Быстрые заметки"; setTextColor(Color.WHITE); textSize = 18f
            setTypeface(null, Typeface.BOLD); setPadding(0, 0, 0, dp(ctx, 10))
        }
        val et = EditText(ctx).apply {
            setText(prefs.getString("quick_notes", ""))
            hint = "Запишите мысли, задачи или идеи..."
            setTextColor(Theme.TEXT_MAIN); setHintTextColor(Theme.TEXT_MUTED); textSize = 14f
            minLines = 6; gravity = Gravity.TOP
            setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
            background = Theme.glassBox(14f, ctx)
        }
        val dlg = AlertDialog.Builder(ctx).setView(box).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        val saveBtn = TextView(ctx).apply {
            text = "Сохранить заметку"; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
            background = Theme.glassBox(14f, ctx, Theme.ACCENT_DARK, Theme.ACCENT)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(ctx, 12) }
            setOnClickListener {
                prefs.edit().putString("quick_notes", et.text.toString()).apply()
                Toast.makeText(ctx, "Заметка сохранена", Toast.LENGTH_SHORT).show(); dlg.dismiss()
            }
        }
        box.addView(title); box.addView(et); box.addView(saveBtn); dlg.show()
    }

    fun showPermissions(act: Activity) {
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(act, 20), dp(act, 20), dp(act, 20), dp(act, 18))
            background = Theme.glassBox(20f, act, Theme.BG_PANEL, Theme.ACCENT_DARK)
        }
        val title = TextView(act).apply {
            text = "Разрешения устройства"; setTextColor(Color.WHITE); textSize = 18f
            setTypeface(null, Typeface.BOLD); setPadding(0, 0, 0, dp(act, 12))
        }
        box.addView(title)
        val mic = ContextCompat.checkSelfPermission(act, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val cam = ContextCompat.checkSelfPermission(act, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        val ntf = if (Build.VERSION.SDK_INT >= 33) ContextCompat.checkSelfPermission(act, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED else true
        listOf("Микрофон (голосовой ввод)" to mic, "Камера (анализ изображений)" to cam, "Уведомления (события)" to ntf).forEach { (lbl, ok) ->
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
                background = Theme.glassBox(12f, act)
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(act, 8) }
            }
            row.addView(TextView(act).apply { text = lbl; setTextColor(Theme.TEXT_SUB); textSize = 13f; layoutParams = LinearLayout.LayoutParams(0, -2, 1f) })
            row.addView(TextView(act).apply { text = if (ok) "Активно" else "Отключено"; setTextColor(if (ok) Theme.ACCENT else Theme.TEXT_MUTED); textSize = 12f; setTypeface(null, Typeface.BOLD) })
            box.addView(row)
        }
        val dlg = AlertDialog.Builder(act).setView(box).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        val btn = TextView(act).apply {
            text = "Запросить разрешения"; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(act, 14), dp(act, 12), dp(act, 14), dp(act, 12))
            background = Theme.glassBox(14f, act, Theme.ACCENT_DARK, Theme.ACCENT)
            setOnClickListener {
                val p = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
                if (Build.VERSION.SDK_INT >= 33) p.add(Manifest.permission.POST_NOTIFICATIONS)
                ActivityCompat.requestPermissions(act, p.toTypedArray(), 102); dlg.dismiss()
            }
        }
        val sys = TextView(act).apply {
            text = "Системные настройки Android"; setTextColor(Theme.TEXT_MUTED); textSize = 12f
            gravity = Gravity.CENTER; setPadding(0, dp(act, 10), 0, 0)
            setOnClickListener { dlg.dismiss(); act.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", act.packageName, null))) }
        }
        box.addView(btn); box.addView(sys); dlg.show()
    }

    fun showRating(ctx: Context) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 22), dp(ctx, 20), dp(ctx, 22), dp(ctx, 18))
            background = Theme.glassBox(20f, ctx, Theme.BG_PANEL, Theme.ACCENT_DARK)
        }
        val title = TextView(ctx).apply {
            text = "Оценить Apex AI"; setTextColor(Color.WHITE); textSize = 18f
            setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        }
        var stars = 5
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(ctx, 12), 0, dp(ctx, 12)) }
        val views = mutableListOf<TextView>()
        for (i in 1..5) {
            val sv = TextView(ctx).apply {
                text = "★"; textSize = 34f; setTextColor(Theme.ACCENT); setPadding(dp(ctx, 6), 0, dp(ctx, 6), 0)
                setOnClickListener {
                    stars = i; views.forEachIndexed { idx, v -> v.setTextColor(if (idx < i) Theme.ACCENT else Theme.BORDER_GLASS) }
                }
            }
            views.add(sv); row.addView(sv)
        }
        val et = EditText(ctx).apply {
            hint = "Ваш отзыв или пожелание..."; setTextColor(Color.WHITE); setHintTextColor(Theme.TEXT_MUTED)
            textSize = 14f; setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12)); background = Theme.glassBox(12f, ctx)
        }
        val dlg = AlertDialog.Builder(ctx).setView(box).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        val send = TextView(ctx).apply {
            text = "Отправить оценку"; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 12))
            background = Theme.glassBox(14f, ctx, Theme.ACCENT_DARK, Theme.ACCENT)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(ctx, 14) }
            setOnClickListener {
                val c = et.text.toString(); val dev = "${Build.MANUFACTURER} ${Build.MODEL}"
                dlg.dismiss()
                thread {
                    val ok = TelegramGate.sendRating(stars, c, dev)
                    (ctx as? Activity)?.runOnUiThread {
                        Toast.makeText(ctx, if (ok) "Оценка отправлена" else "Не удалось отправить", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        box.addView(title); box.addView(row); box.addView(et); box.addView(send); dlg.show()
    }

    fun showAbout(ctx: Context) {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 20), dp(ctx, 20), dp(ctx, 20), dp(ctx, 16))
            background = Theme.glassBox(20f, ctx, Theme.BG_PANEL, Theme.ACCENT_DARK)
        }
        val scroll = ScrollView(ctx).apply { layoutParams = LinearLayout.LayoutParams(-1, dp(ctx, 300)) }
        val txt = "Apex AI 5.0 — персональный интеллектуальный ассистент.\n\nПомогает отвечать на вопросы, поддерживать голосовой диалог, анализировать изображения, вести быстрые заметки и управлять функциями Android.\n\nКонфиденциальность\n\nОбрабатываются только данные, которые вы самостоятельно отправляете в запросах. Вы полностью контролируете разрешения через настройки Android.\n\nСоздатель: Derek Stealth"
        scroll.addView(TextView(ctx).apply { text = txt; setTextColor(Theme.TEXT_SUB); textSize = 13f; setLineSpacing(dp(ctx, 3).toFloat(), 1f) })
        box.addView(scroll)
        val dlg = AlertDialog.Builder(ctx).setView(box).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        val tg = TextView(ctx).apply {
            text = "Telegram-канал"; setTextColor(Color.WHITE); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(ctx, 14), dp(ctx, 11), dp(ctx, 14), dp(ctx, 11))
            background = Theme.glassBox(14f, ctx, Theme.ACCENT_DARK, Theme.ACCENT)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(ctx, 12) }
            setOnClickListener {
                              val url = Uri.Builder().scheme("https").authority("t.me").appendPath("Apexassistantcore").build()
                ctx.startActivity(Intent(Intent.ACTION_VIEW, url))
            }
        }
        val cl = TextView(ctx).apply {
            text = "Закрыть"; setTextColor(Theme.TEXT_MUTED); textSize = 13f; gravity = Gravity.CENTER; setPadding(0, dp(ctx, 10), 0, 0)
            setOnClickListener { dlg.dismiss() }
        }
        box.addView(tg); box.addView(cl); dlg.show()
    }
}
