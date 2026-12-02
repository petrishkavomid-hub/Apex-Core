package com.apex.assistant.ui

import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.animation.LinearInterpolator
import android.widget.*

class LiquidCapsuleLayout(ctx: Context) : FrameLayout(ctx) {
    private var phase = 0f
    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    init {
        setPadding(3, 3, 3, 3); setWillNotDraw(false)
        ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 6000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }; start()
        }
    }
    override fun onDraw(canvas: Canvas) {
        val matrix = Matrix().apply { postRotate(phase, width / 2f, height / 2f) }
        borderPaint.shader = SweepGradient(width / 2f, height / 2f, intArrayOf(
            Color.parseColor("#E2E8F0"), Color.parseColor("#38BDF8"), Color.parseColor("#334155"), Color.parseColor("#E2E8F0")
        ), null).apply { setLocalMatrix(matrix) }
        val rad = 26f * resources.displayMetrics.density
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), rad, rad, borderPaint)
        super.onDraw(canvas)
    }
}

object ChatBubbles {
    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun addUser(ctx: Context, box: LinearLayout, scroll: ScrollView, text: String) {
        val tv = TextView(ctx).apply {
            this.text = text; setTextColor(Color.WHITE); textSize = 15f
            setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11))
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#1E3A8A"), Color.parseColor("#1D4ED8"))).apply {
                cornerRadius = dp(ctx, 18).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply {
                gravity = Gravity.END; setMargins(dp(ctx, 56), dp(ctx, 6), 0, dp(ctx, 6))
            }
        }
        box.addView(tv); tv.animateEnter(ctx)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    fun addThinking(ctx: Context, box: LinearLayout, scroll: ScrollView): LinearLayout {
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 16), dp(ctx, 11), dp(ctx, 16), dp(ctx, 11))
            background = Theme.glassBox(16f, ctx)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { setMargins(0, dp(ctx, 6), 0, dp(ctx, 6)) }
        }
        val tv = TextView(ctx).apply { text = "Apex формирует ответ..."; setTextColor(Theme.TEXT_MUTED); textSize = 13f }
        ValueAnimator.ofFloat(0.35f, 1f).apply {
            duration = 700; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE
            addUpdateListener { tv.alpha = it.animatedValue as Float }; start()
        }
        wrap.addView(tv); box.addView(wrap); wrap.animateEnter(ctx)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
        return wrap
    }

    fun addBot(ctx: Context, box: LinearLayout, scroll: ScrollView, text: String, onSpeakToggle: (TextView) -> Unit) {
        val wrap = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 15), dp(ctx, 12), dp(ctx, 14), dp(ctx, 10))
            background = Theme.glassBox(18f, ctx)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(0, dp(ctx, 6), dp(ctx, 26), dp(ctx, 6)) }
        }
        val tv = TextView(ctx).apply {
            this.text = text; setTextColor(Theme.TEXT_MAIN); textSize = 15f; setLineSpacing(dp(ctx, 3).toFloat(), 1f)
        }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(ctx, 10), 0, 0) }
        val copy = TextView(ctx).apply {
            this.text = "Скопировать"; setTextColor(Theme.TEXT_MUTED); textSize = 12f
            setOnClickListener {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Apex", text))
                Toast.makeText(ctx, "Скопировано", Toast.LENGTH_SHORT).show()
            }
        }
        val speak = TextView(ctx).apply {
            this.text = "Озвучить"; setTextColor(Theme.ACCENT); textSize = 12f; setPadding(dp(ctx, 20), 0, 0, 0)
            setOnClickListener { onSpeakToggle(this) }
        }
        row.addView(copy); row.addView(speak); wrap.addView(tv); wrap.addView(row)
        box.addView(wrap); wrap.animateEnter(ctx)
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }
}
