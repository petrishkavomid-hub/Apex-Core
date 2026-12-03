package com.apex.assistant.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

object ChatBubbles {
    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()

    fun addUser(ctx: Context, box: LinearLayout, scroll: ScrollView, text: String) {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(ctx, 10) }
        }
        val tv = TextView(ctx).apply {
            this.text = text; setTextColor(Theme.TEXT_MAIN); textSize = 15f
            setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12))
            background = Theme.glassBox(18f, ctx, Theme.BG_GLASS, Color.parseColor("#2B3B55"))
            maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.78).toInt()
        }
        row.addView(tv); box.addView(row); tv.animateEnter(ctx)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    fun addThinking(ctx: Context, box: LinearLayout, scroll: ScrollView): TextView {
        val tv = TextView(ctx).apply {
            text = "APEX AI   •   ОБРАБОТКА..."; setTextColor(Theme.ACCENT); textSize = 12f
            letterSpacing = 0.08f; setTypeface(null, Typeface.BOLD)
            setPadding(dp(ctx, 16), dp(ctx, 12), dp(ctx, 16), dp(ctx, 12))
            background = Theme.glassBox(16f, ctx)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = dp(ctx, 12) }
        }
        box.addView(tv); tv.animateEnter(ctx)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return tv
    }

    fun addBot(ctx: Context, box: LinearLayout, scroll: ScrollView, text: String, onSpeakClick: (TextView) -> Unit) {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 16), dp(ctx, 14), dp(ctx, 16), dp(ctx, 12))
            background = Theme.glassBox(18f, ctx)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(ctx, 12) }
        }
        val head = TextView(ctx).apply {
            this.text = "APEX AI"; setTextColor(Theme.ACCENT); textSize = 10f; letterSpacing = 0.14f
            setTypeface(null, Typeface.BOLD); setPadding(0, 0, 0, dp(ctx, 6))
        }
        val body = TextView(ctx).apply {
            this.text = text; setTextColor(Theme.TEXT_MAIN); textSize = 15f
            setLineSpacing(dp(ctx, 3).toFloat(), 1.05f); setTextIsSelectable(true)
        }
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(ctx, 10), 0, 0) }
        val spk = TextView(ctx).apply {
            this.text = "Озвучить"; setTextColor(Theme.ACCENT); textSize = 12f
            setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5)); background = Theme.glassBox(10f, ctx)
            setOnClickListener { onSpeakClick(this) }
        }
        val cpy = TextView(ctx).apply {
            this.text = "Копировать"; setTextColor(Theme.TEXT_MUTED); textSize = 12f
            setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5)); background = Theme.glassBox(10f, ctx)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { leftMargin = dp(ctx, 8) }
            setOnClickListener {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Apex", text))
                this.text = "Скопировано"; postDelayed({ this.text = "Копировать" }, 1400)
            }
        }
        bar.addView(spk); bar.addView(cpy); card.addView(head); card.addView(body); card.addView(bar)
        box.addView(card); card.animateEnter(ctx)
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }
}
