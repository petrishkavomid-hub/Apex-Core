package com.apex.assistant.ui

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import com.apex.assistant.R

object Theme {
    val BG_MAIN = Color.parseColor("#07090E")
    val BG_PANEL = Color.parseColor("#0C1018")
    val BG_GLASS = Color.parseColor("#111724")
    val BORDER_GLASS = Color.parseColor("#1E293B")
    val ACCENT = Color.parseColor("#38BDF8")
    val ACCENT_DARK = Color.parseColor("#1D4ED8")
    val TEXT_MAIN = Color.parseColor("#F8FAFC")
    val TEXT_MUTED = Color.parseColor("#64748B")
    val TEXT_SUB = Color.parseColor("#CBD5E1")

    fun glassBox(radiusDp: Float, ctx: Context, fill: Int = BG_GLASS, stroke: Int = BORDER_GLASS): GradientDrawable {
        val d = ctx.resources.displayMetrics.density
        return GradientDrawable().apply {
            setColor(fill); cornerRadius = radiusDp * d; setStroke(1, stroke)
        }
    }

    fun whiteLogoBitmap(ctx: Context): Bitmap? {
        val raw = BitmapFactory.decodeResource(ctx.resources, R.drawable.apex_center_logo) ?: return null
        val w = raw.width; val h = raw.height
        val px = IntArray(w * h)
        raw.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w; var minY = h; var maxX = 0; var maxY = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                val idx = y * w + x
                val c = px[idx]
                val lum = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
                val alpha = (255 - lum).coerceIn(0, 255)
                if (alpha >= 30) {
                    px[idx] = Color.argb(alpha, 255, 255, 255)
                    if (x < minX) minX = x; if (x > maxX) maxX = x
                    if (y < minY) minY = y; if (y > maxY) maxY = y
                } else px[idx] = Color.TRANSPARENT
            }
        }
        val clean = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { setPixels(px, 0, w, 0, 0, w, h) }
        return if (maxX > minX && maxY > minY) Bitmap.createBitmap(clean, minX, minY, maxX - minX + 1, maxY - minY + 1) else clean
    }

    fun makeCircle(src: Bitmap): Bitmap {
        val s = minOf(src.width, src.height)
        val out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); val p = Paint(Paint.ANTI_ALIAS_FLAG)
        c.drawCircle(s / 2f, s / 2f, s / 2f, p)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        c.drawBitmap(src, 0f, 0f, p)
        return out
    }
}

fun View.applySpring() {
    setOnTouchListener { v, e ->
        when (e.action) {
            MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(130).start()
        }
        false
    }
}

fun View.animateEnter(ctx: Context) {
    val dy = 14f * ctx.resources.displayMetrics.density
    alpha = 0f; translationY = dy; scaleX = 0.97f; scaleY = 0.97f
    animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()
}
