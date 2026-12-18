package com.apex.assistant.engine

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import java.util.Calendar

object DeviceCommands {
    private var torchOn = false

    fun tryExecute(ctx: Context, raw: String): String? {
        val q = raw.lowercase()
            .replace(Regex("[.,!?;:«»\"']"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (q.contains("фонарик") || (torchOn && (q == "выключи" || q == "погаси" || q == "отключи"))) {
            return try {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull() ?: return "Камера не найдена."
                torchOn = !q.contains("выкл") && !q.contains("погас") && !q.contains("откл")
                cm.setTorchMode(id, torchOn)
                if (torchOn) "Фонарик включён." else "Фонарик выключен."
            } catch (_: Exception) { "Не удалось переключить фонарик." }
        }

        if (q.contains("будильник") || q.contains("разбуди")) {
            val relMin = Regex("через\\s+(\\d{1,3})\\s*мин").find(q)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (relMin != null && relMin > 0) {
                val cal = Calendar.getInstance().apply { add(Calendar.MINUTE, relMin) }
                return setAlarmIntent(ctx, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
            }
            val hm = Regex("(\\d{1,2})[:.\\s-](\\d{2})").find(q)
            if (hm != null) {
                val h = hm.groupValues[1].toIntOrNull()?.coerceIn(0, 23) ?: 8
                val min = hm.groupValues[2].toIntOrNull()?.coerceIn(0, 59) ?: 0
                return setAlarmIntent(ctx, h, min)
            }
            val compact = Regex("(?:на|в|во)\\s+(\\d{3,4})(?:\\s|$)").find(q)?.groupValues?.getOrNull(1)
            if (compact != null) {
                val h = compact.dropLast(2).toIntOrNull()?.coerceIn(0, 23) ?: 8
                val min = compact.takeLast(2).toIntOrNull()?.coerceIn(0, 59) ?: 0
                return setAlarmIntent(ctx, h, min)
            }
            val hourOnly = Regex("(?:на|в|во)\\s+(\\d{1,2})(?:\\s|$)").find(q)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (hourOnly != null && hourOnly in 0..23) {
                val h = if (q.contains("вечер") && hourOnly < 12) hourOnly + 12 else hourOnly
                return setAlarmIntent(ctx, h, 0)
            }
        }

        if (q.contains("таймер")) {
            val num = Regex("(\\d{1,3})").find(q)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num > 0) {
                val sec = if (q.contains("сек")) num else num * 60
                return try {
                    ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(AlarmClock.EXTRA_LENGTH, sec)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Запускаю таймер на $num ${if (q.contains("сек")) "сек." else "мин."}"
                } catch (_: Exception) { "Не удалось запустить таймер." }
            }
        }

        if (q.startsWith("открой ") || q.startsWith("запусти ") || q.startsWith("включи ")) {
            val target = q.removePrefix("открой ").removePrefix("запусти ").removePrefix("включи ").trim()
            if (target in listOf("телеграм", "телеграмм", "телегу", "тг", "telegram")) {
                val tgPackages = listOf(
                    "org.telegram.messenger", "org.telegram.messenger.web",
                    "org.thunderdog.challegram", "uz.unnarsx.cherrygram",
                    "com.radolyn.ayugram", "org.forkgram.messenger"
                )
                val pm = ctx.packageManager
                for (pkg in tgPackages) {
                    val launch = pm.getLaunchIntentForPackage(pkg)
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        ctx.startActivity(launch)
                        return "Открываю Telegram."
                    }
                }
                return try {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("tg://resolve?domain=telegram")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Открываю Telegram."
                } catch (_: Exception) { "Telegram не установлен на устройстве." }
            }

            val aliases = mapOf(
                "ютуб" to "youtube", "ютюб" to "youtube",
                "ватсап" to "whatsapp", "вотсап" to "whatsapp",
                "вк" to "vkontakte", "вконтакте" to "vkontakte",
                "настройки" to "settings", "камеру" to "camera", "камера" to "camera",
                "браузер" to "chrome", "хром" to "chrome", "карты" to "maps"
            )
            val key = aliases[target] ?: target
            val pm = ctx.packageManager
            val flags = if (Build.VERSION.SDK_INT >= 33) PackageManager.ApplicationInfoFlags.of(PackageManager.MATCH_ALL.toLong()) else null
            val apps = if (flags != null) pm.getInstalledApplications(flags) else pm.getInstalledApplications(PackageManager.MATCH_ALL)

            val found = apps.firstOrNull {
                pm.getApplicationLabel(it).toString().lowercase().contains(key) ||
                    it.packageName.lowercase().contains(key)
            }
            if (found != null) {
                val launch = pm.getLaunchIntentForPackage(found.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    ctx.startActivity(launch)
                    return "Открываю ${pm.getApplicationLabel(found)}."
                }
            }
        }
        return null
    }

    private fun setAlarmIntent(ctx: Context, h: Int, min: Int): String {
        return try {
            ctx.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(AlarmClock.EXTRA_HOUR, h)
                putExtra(AlarmClock.EXTRA_MINUTES, min)
                putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            "Принято, ставлю будильник на %02d:%02d.".format(h, min)
        } catch (_: Exception) { "Не удалось открыть часы." }
    }
}
