package com.apex.assistant.engine

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.provider.Settings
import android.util.Base64
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.apex.assistant.BuildConfig
import com.apex.assistant.ui.Theme
import org.json.JSONArray
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

object UpdateChecker {
    private fun releasesApiUrl(): String {
        val base = String(Base64.decode("aHR0cHM6Ly9hcGkuZ2l0aHViLmNvbS9yZXBvcy9wZXRyaXNoa2F2b21pZC1odWIvQXBleC1Db3JlL3JlbGVhc2Vz", Base64.DEFAULT))
        return base
    }

    fun check(act: Activity) {
        thread {
            try {
                val url = URL(releasesApiUrl())
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "ApexAI")
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                if (conn.responseCode != 200) return@thread
                val list = JSONArray(conn.inputStream.bufferedReader().readText())
                var bestNum = BuildConfig.BUILD_NUM
                var bestTag = ""
                var bestUrl = ""

                for (r in 0 until list.length()) {
                    val json = list.getJSONObject(r)
                    if (json.optBoolean("draft", false)) continue
                    val tag = json.optString("tag_name", "")
                    if (!tag.startsWith("v5.0.")) continue
                    val num = tag.removePrefix("v5.0.").toIntOrNull() ?: continue
                    if (num <= bestNum) continue
                    val assets = json.optJSONArray("assets") ?: continue
                    for (i in 0 until assets.length()) {
                        val a = assets.getJSONObject(i)
                        if (a.optString("name").endsWith(".apk")) {
                            bestNum = num
                            bestTag = tag
                            bestUrl = a.optString("browser_download_url")
                            break
                        }
                    }
                }
                if (bestUrl.isNotBlank()) {
                    act.runOnUiThread { showDialog(act, bestTag, bestUrl) }
                }
            } catch (_: Exception) {}
        }
    }

    private fun showDialog(act: Activity, tag: String, apkUrl: String) {
        if (act.isFinishing) return
        val d = act.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(22))
            background = Theme.glassBox(20f, act, Theme.BG_PANEL, Color.parseColor("#2E2E36"))
        }
        box.addView(TextView(act).apply {
            text = "Доступно обновление $tag"
            setTextColor(Color.WHITE); textSize = 18f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
        })
        box.addView(TextView(act).apply {
            text = "Вышла новая версия Apex AI. Обновите приложение в один клик, чтобы получить свежие улучшения."
            setTextColor(Theme.TEXT_SUB); textSize = 14f; gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(18))
        })
        val btn = TextView(act).apply {
            text = "Обновить сейчас"
            setTextColor(Color.BLACK); textSize = 14f; setTypeface(null, Typeface.BOLD); gravity = Gravity.CENTER
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = Theme.glassBox(14f, act, Color.WHITE, Color.WHITE)
        }
        box.addView(btn)

        val dlg = AlertDialog.Builder(act).setView(box).setCancelable(true).create()
        dlg.window?.setBackgroundDrawableResource(android.R.color.transparent)
        btn.setOnClickListener {
            if (!act.packageManager.canRequestPackageInstalls()) {
                Toast.makeText(act, "Разрешите установку обновлений для Apex AI", Toast.LENGTH_LONG).show()
                act.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${act.packageName}")))
                return@setOnClickListener
            }
            btn.isEnabled = false
            btn.text = "Подключение... 0%"
            downloadAndInstall(act, apkUrl, dlg, btn)
        }
        dlg.show()
    }

    private fun downloadAndInstall(act: Activity, apkUrl: String, dlg: AlertDialog, btn: TextView) {
        thread {
            try {
                val file = File(act.cacheDir, "apex_update.apk")
                if (file.exists()) file.delete()
                val conn = (URL(apkUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = true
                    connectTimeout = 15000
                    readTimeout = 30000
                }
                val total = conn.contentLengthLong
                var downloaded = 0L
                var lastPct = -1
                conn.inputStream.use { inp ->
                    FileOutputStream(file).use { out ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val r = inp.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                            downloaded += r
                            if (total > 0) {
                                val pct = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    act.runOnUiThread { btn.text = "Скачивание... $pct%" }
                                }
                            } else {
                                val kb = downloaded / 1024
                                act.runOnUiThread { btn.text = "Загружено: $kb КБ" }
                            }
                        }
                    }
                }
                val uri = FileProvider.getUriForFile(act, "${act.packageName}.fileprovider", file)
                val install = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "application/vnd.android.package-archive")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                act.runOnUiThread { dlg.dismiss(); act.startActivity(install) }
            } catch (_: Exception) {
                act.runOnUiThread {
                    btn.isEnabled = true
                    btn.text = "Повторить загрузку"
                    Toast.makeText(act, "Ошибка загрузки обновления", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
