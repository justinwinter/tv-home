package dev.jw.tvhome.night

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The sleep-timer countdown: a small card in the bottom-right corner, over whatever is playing. It is an
 * accessibility overlay window, which needs no "draw over other apps" permission, and it is not focusable and
 * not touchable, so the app underneath keeps focus; OK is caught by the key service instead (see KeyService).
 */
class SleepOverlay(private val context: Context) : CountdownPort {
    private val windows = context.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var title: TextView? = null

    override fun show(secondsLeft: Int) {
        val text = "Sleeping in ${secondsLeft / 60}:%02d".format(secondsLeft % 60)
        val existing = title
        if (existing != null) {
            existing.text = text
            return
        }
        val density = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val heading = TextView(context).apply {
            this.text = text
            setTextColor(Color.parseColor("#FFFAF2"))
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
        }
        // Looks focused, the way the Spotlight tile does: cream fill, dark ink.
        val button = TextView(context).apply {
            this.text = "OK: 15 more minutes"
            setTextColor(Color.parseColor("#1E1A16"))
            textSize = 16f
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFFAF2"))
                cornerRadius = dp(10).toFloat()
            }
        }
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(16))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6181A22"))
                cornerRadius = dp(16).toFloat()
            }
            addView(heading)
            addView(button, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(32)
            y = dp(32)
        }
        runCatching { windows.addView(card, params) }.onSuccess {
            root = card
            title = heading
        }
    }

    override fun hide() {
        root?.let { runCatching { windows.removeView(it) } }
        root = null
        title = null
    }
}
