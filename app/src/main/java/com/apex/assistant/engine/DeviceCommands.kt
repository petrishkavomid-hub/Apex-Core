package com.apex.assistant.engine

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.provider.AlarmClock

object DeviceCommands {
    private var torchOn = false

    fun tryExecute(ctx: Context, raw: String): String? {
        val q = raw.lowercase().trim()
        if (q.contains("фонарик") || (torchOn && (q == "выключи" || q == "погаси" || q == "отключи"))) {
            return try {
                val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
                val id = cm.cameraIdList.firstOrNull() ?: return "Камера не найдена."
                torchOn = !q.contains("выкл") && !q.contains("погас") && !q.contains("откл")
                cm.setTorchMode(id, torchOn)
                if (torchOn) "Фонарик включён." else "Фонарик выключен."
            } catch (_: Exception) { "Не удалось переключить фонарик." }
        }
        if (q.contains("будильник")) {
            val m = Regex("(\\d{1,2})[:.\\s-](\\d{2})").find(q)
            if (m != null) {
                val h = m.groupValues.getOrNull(1)?.toIntOrNull() ?: 8
                val min = m.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
                return try {
                    ctx.startActivity(Intent(AlarmClock.ACTION_SET_ALARM).apply {
                        putExtra(AlarmClock.EXTRA_HOUR, h); putExtra(AlarmClock.EXTRA_MINUTES, min)
                        putExtra(AlarmClock.EXTRA_SKIP_UI, false); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Ставлю будильник на %02d:%02d.".format(h, min)
                } catch (_: Exception) { "Не удалось открыть часы." }
            }
        }
        if (q.contains("таймер")) {
            val m = Regex("(\\d{1,3})").find(q)
            val num = m?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (num != null && num > 0) {
                val sec = if (q.contains("сек")) num else num * 60
                return try {
                    ctx.startActivity(Intent(AlarmClock.ACTION_SET_TIMER).apply {
                        putExtra(AlarmClock.EXTRA_LENGTH, sec); putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    "Запускаю таймер на $num ${if (q.contains("сек")) "сек." else "мин."}"
                } catch (_: Exception) { "Не удалось запустить таймер." }
            }
        }
        if (q.startsWith("открой ") || q.startsWith("запусти ")) {
            val target = q.removePrefix("открой ").removePrefix("запусти ").trim()
            val aliases = mapOf(
                "ютуб" to "youtube", "телеграм" to "telegram", "тг" to "telegram",
                "ватсап" to "whatsapp", "вк" to "vkontakte", "настройки" to "settings",
                "камеру" to "camera", "браузер" to "chrome", "карты" to "maps"
            )
            val key = aliases[target] ?: target
            val pm = ctx.packageManager
            val found = pm.getInstalledApplications(0).firstOrNull {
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
}
