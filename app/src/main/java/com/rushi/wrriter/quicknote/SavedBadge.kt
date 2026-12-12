package com.rushi.wrriter.quicknote

import android.content.Context
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.rushi.wrriter.R
import com.rushi.wrriter.ui.theme.DarkWrriterColors
import com.rushi.wrriter.ui.theme.LightWrriterColors
import kotlin.math.roundToInt

/**
 * The small "Saved" pill that rises from the bottom of the screen over whatever
 * app is showing, rests a moment and fades away. Call it on the main thread.
 */
object SavedBadge {
    private const val ENTER_MS = 260L
    private const val STAY_MS = 1500L
    private const val LEAVE_MS = 220L

    private var shown: View? = null

    fun show(context: Context, message: String) {
        // Without the permission to draw over apps there is still Android's own.
        if (!Settings.canDrawOverlays(context)) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            return
        }
        val windows = context.getSystemService(WindowManager::class.java)
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()
        val isDark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val colors = if (isDark) DarkWrriterColors else LightWrriterColors

        val tick = ContextCompat.getDrawable(context, R.drawable.ic_check)?.mutate()?.apply {
            setTint(colors.onAccent.toArgb())
        }
        val mark = View(context).apply {
            background = tick
        }
        val circle = FrameLayout(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(colors.accent.toArgb())
            }
            addView(mark, FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
        }
        val text = TextView(context).apply {
            this.text = message
            textSize = 14f
            typeface = ResourcesCompat.getFont(context, R.font.inter_semibold)
            setTextColor(colors.tx.toArgb())
            maxLines = 1
        }
        val pill = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(8), dp(16), dp(8))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(colors.popover.toArgb())
                setStroke(dp(1), colors.line.toArgb())
            }
            elevation = dp(6).toFloat()
            addView(circle, LinearLayout.LayoutParams(dp(24), dp(24)))
            addView(text, LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(10) })
        }
        // Room round the pill for its shadow and the rise.
        val holder = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            setPadding(dp(12), dp(12), dp(12), dp(28))
            addView(pill)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= 26) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = dp(64)
        }

        fun remove(view: View) {
            if (view.isAttachedToWindow) windows.removeView(view)
            if (shown === view) shown = null
        }
        shown?.let(::remove)
        if (runCatching { windows.addView(holder, params) }.isFailure) return
        shown = holder
        holder.setOnClickListener { remove(holder) }

        pill.alpha = 0f
        pill.translationY = dp(20).toFloat()
        pill.scaleX = 0.92f
        pill.scaleY = 0.92f
        pill.animate()
            .alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
            .setDuration(ENTER_MS)
            .setInterpolator(DecelerateInterpolator(2f))

        // Waited out on a timer, which still runs when animations are turned off.
        pill.postDelayed({
            pill.animate()
                .alpha(0f).translationY(dp(8).toFloat())
                .setDuration(LEAVE_MS)
                .setInterpolator(AccelerateInterpolator())
                .withEndAction { remove(holder) }
        }, ENTER_MS + STAY_MS)
    }
}
