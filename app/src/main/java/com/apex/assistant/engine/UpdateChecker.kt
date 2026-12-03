package com.apex.assistant.engine

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Base64
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.apex.assistant.BuildConfig
import com.apex.assistant.ui.Theme
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object UpdateChecker {
    private fun relUrl() = String(Base64.decode("aHR0cHM6Ly9hcGkuZ2l0aHViLmNvbS9yZXBvcy9wZXRyaXNoa2F2b21pZC1odWIvQXBleC1Db3JlL3JlbGVhc2VzL2xhdGVzdA==", Base64.DEFAULT))

    fun check(act: Activity) {
        thread {
            try {
                val c = URL("${relUrl()}?t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection
                c.setRequestProperty("Accept", "application/vnd.github+json")
                c.setRequestProperty("Cache-Control", "no-cache")
                c.connectTimeout = 6000; c.readTimeout = 6000
                if (c.responseCode !in 200..299) return@thread
                val obj = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val tag = obj.optString("tag_name", "")
                val remoteNum = tag.substringAfterLast(".").toIntOrNull() ?: return@thread
                if (remoteNum <= BuildConfig.BUILD_NUM) return@thread
                val assets = obj.optJSONArray("assets") ?: return@thread
                var apkUrl = ""
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) {
                        apkUrl = a.optString("browser_download_url"); break
                    }
                }
                if (apkUrl.isNotBlank()) act.runOnUiThread { showDialog(act, tag, apkUrl) }
            } catch (_: Exception) {}
        }
    }

    private fun showDialog(act: Activity, tag: String, apkUrl: String) {
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(22), dp(22), dp(18))
            background = Theme.glassBox(20f, act, Theme.BG_PANEL, Color.parseColor("#2E2E36"))
        }
        box.addView(TextView(act).apply {
            text = "Доступно обновление $tag"; setTextColor(Color.WHITE); textSize = 18f
            setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        })
        val sub = TextView(act).apply {
            text = "Вышла новая версия Apex AI. Все чаты, заметки и настройки сохранятся."; setTextColor(Theme.TEXT_SUB)
            textSize = 14f; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(16))
        }
        box.addView(sub)
        val btn = TextView(act).apply {
            text = "Обновить сейчас"; setTextColor(Color.BLACK); textSize = 14f; setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER; setPadding(dp(14), dp(12), dp(14), dp(12))
            background = Theme.glassBox(14f, act, Color.WHITE, Color.WHITE)
        }
        val later = TextView(act).apply {
            text = "Позже"; setTextColor(Theme.TEXT_MUTED); textSize = 13f; gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        box.addView(btn); box.addView(later)
        val dlg = AlertDialog.Builder(act).setView(box).setCancelable(true).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        later.setOnClickListener { dlg.dismiss() }
        btn.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !act.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(act, "Разрешите установку из этого источника и нажмите снова", Toast.LENGTH_LONG).show()
                act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${act.packageName}")))
                return@setOnClickListener
            }
            btn.isEnabled = false; btn.text = "Загрузка обновления..."
            thread {
                try {
                    val f = File(act.cacheDir, "apex_update.apk")
                    URL(apkUrl).openStream().use { inp -> FileOutputStream(f).use { out -> inp.copyTo(out) } }
                    act.runOnUiThread {
                        dlg.dismiss()
                        val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", f)
                        val inst = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(uri, "application/vnd.android.package-archive")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        act.startActivity(inst)
                    }
                } catch (e: Exception) {
                    act.runOnUiThread {
                        btn.isEnabled = true; btn.text = "Обновить сейчас"
                        Toast.makeText(act, "Ошибка загрузки: ${e.localizedMessage}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
        dlg.show()
    }
}
