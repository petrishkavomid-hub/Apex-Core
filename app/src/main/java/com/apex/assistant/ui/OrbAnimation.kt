package com.apex.assistant.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import kotlin.math.cos
import kotlin.math.sin

class ObsidianGridView(ctx: Context) : View(ctx) {
    private var scan = 0f
    private val linePaint = Paint().apply { color = Color.argb(20, 255, 255, 255); strokeWidth = 1f }
    private val pulsePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeWidth = 2f; strokeCap = Paint.Cap.ROUND }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 6000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { scan = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val step = 38f * resources.displayMetrics.density
        var x = 0f; while (x < width) { canvas.drawLine(x, 0f, x, height.toFloat(), linePaint); x += step }
        var y = 0f; while (y < height) { canvas.drawLine(0f, y, width.toFloat(), y, linePaint); y += step }

        val beamLen = step * 2.4f
        val cols = (width / step).toInt()
        for (i in 1..cols step 3) {
            val gx = i * step
            val dir = if (i % 2 == 0) scan else (1f - scan)
            val py = dir * (height + beamLen) - beamLen
            pulsePaint.shader = LinearGradient(gx, py, gx, py + beamLen,
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 255, 255, 255), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawLine(gx, py, gx, py + beamLen, pulsePaint)
            dotPaint.color = Color.argb(180, 255, 255, 255)
            canvas.drawCircle(gx, py + beamLen / 2f, 2.3f, dotPaint)
        }

        val rows = (height / step).toInt()
        for (j in 2..rows step 4) {
            val gy = j * step
            val px = scan * (width + beamLen) - beamLen
            pulsePaint.shader = LinearGradient(px, gy, px + beamLen, gy,
                intArrayOf(Color.TRANSPARENT, Color.argb(95, 228, 228, 231), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            canvas.drawLine(px, gy, px + beamLen, gy, pulsePaint)
        }
    }
}

class LiquidOrbView(ctx: Context) : View(ctx) {
    private var phase = 0f
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val logo = Theme.whiteLogoBitmap(ctx)

    init {
        ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 4500; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { phase = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val breath = sin(phase.toDouble()).toFloat()
        val floatY = breath * (height * 0.025f)
        val r = width * 0.36f

        glow.shader = RadialGradient(cx, cy + floatY, r * 1.45f,
            intArrayOf(Color.argb((55 + breath * 20).toInt(), 255, 255, 255), Color.argb(18, 212, 212, 216), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy + floatY, r * 1.45f, glow)

        for (layer in 0..2) {
            val path = Path()
            val baseR = r * (0.98f + layer * 0.11f)
            val speed = if (layer % 2 == 0) 1f else -1.3f
            for (deg in 0..360 step 4) {
                val rad = Math.toRadians(deg.toDouble())
                val ripple = sin(rad * (3 + layer) + phase * speed) * (4.5f - layer)
                val pr = baseR + ripple.toFloat()
                val px = cx + cos(rad).toFloat() * pr
                val py = cy + floatY + sin(rad).toFloat() * pr
                if (deg == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            wavePaint.strokeWidth = 2.0f - layer * 0.4f
            wavePaint.color = when (layer) {
                0 -> Color.argb(190, 255, 255, 255)
                1 -> Color.argb(110, 212, 212, 216)
                else -> Color.argb(55, 161, 161, 170)
            }
            canvas.drawPath(path, wavePaint)
        }

        logo?.let { bmp ->
            canvas.save()
            canvas.translate(cx, cy + floatY)
            val sc = 1f + breath * 0.025f
            canvas.scale(sc, sc)
            val half = width * 0.25f
            canvas.drawBitmap(bmp, null, RectF(-half, -half, half, half), bmpPaint)
            canvas.restore()
        }
    }
}

class LiquidCapsuleLayout(ctx: Context) : FrameLayout(ctx) {
    private var angle = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setWillNotDraw(false)
        val pad = (1.5f * resources.displayMetrics.density).toInt()
        setPadding(pad, pad, pad, pad)
        ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 6000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { angle = it.animatedValue as Float; invalidate() }; start()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val rad = 26f * resources.displayMetrics.density
        val m = Matrix().apply { postRotate(angle, width / 2f, height / 2f) }
        p.shader = SweepGradient(width / 2f, height / 2f,
            intArrayOf(Theme.BORDER_GLASS, Color.argb(160, 255, 255, 255), Theme.BORDER_GLASS, Color.argb(90, 212, 212, 216), Theme.BORDER_GLASS),
            null).apply { setLocalMatrix(m) }
        canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), rad, rad, p)
        super.dispatchDraw(canvas)
    }
}
