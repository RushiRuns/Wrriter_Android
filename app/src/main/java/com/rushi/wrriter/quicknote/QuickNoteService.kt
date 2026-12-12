package com.rushi.wrriter.quicknote

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rushi.wrriter.R
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Keeps the quick note button floating over other apps: a small faint circle
 * that rests against the left or right edge. Drag it up, down or across to the
 * other side; tap it to write.
 */
class QuickNoteService : Service() {
    private lateinit var windows: WindowManager
    private lateinit var prefs: QuickNotePrefs
    private var button: View? = null
    private var popup: QuickNoteWindow? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windows = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = QuickNotePrefs(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0,
        )
        // The permission can be taken back at any time.
        if (!prefs.isEnabled || !Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (button == null) {
            addButton()
            // Anything left unwritten from last time.
            QuickNoteSaver.flush(this, announce = false)
        }
        // Built ahead of the first tap.
        if (popup == null) popup = newPopup()
        if (intent?.action == ACTION_OPEN) openPopup()
        return START_STICKY
    }

    override fun onDestroy() {
        popup?.putAway()
        popup = null
        removeButton()
        super.onDestroy()
    }

    // Turning the screen or switching to dark mode changes the size or colours.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (button == null) return
        val wasOpen = popup?.isShowing == true
        popup?.putAway()
        popup = newPopup()
        removeButton()
        addButton()
        if (wasOpen) openPopup()
    }

    private fun removeButton() {
        button?.let { windows.removeView(it) }
        button = null
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun addButton() {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        // Plain grey with a pale rim, so it shows faintly on light and dark
        // apps alike without belonging to either.
        val face = ImageView(this).apply {
            setImageResource(R.drawable.ic_compose)
            setColorFilter(Color.WHITE)
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(BUTTON_FILL)
                setStroke(dp(1), BUTTON_RIM)
            }
        }
        // What can be touched is a little bigger than what can be seen, and
        // reaches inwards, so the circle itself sits against the edge.
        val view = FrameLayout(this).apply {
            addView(face, FrameLayout.LayoutParams(dp(40), dp(40)))
            contentDescription = "Quick note"
            alpha = IDLE_ALPHA
            visibility = if (popup?.isShowing == true) View.GONE else View.VISIBLE
            setOnClickListener { openPopup() }
        }
        val size = dp(48)

        val screen = resources.displayMetrics
        val maxY = screen.heightPixels - size
        @Suppress("DEPRECATION")
        val params = WindowManager.LayoutParams(
            size,
            size,
            if (Build.VERSION.SDK_INT >= 26) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            y = (prefs.height * maxY).roundToInt().coerceIn(0, maxY)
        }

        // Placing it by the edge it rests on keeps it there however wide the
        // screen is.
        fun stickTo(left: Boolean) {
            val side = if (left) Gravity.LEFT else Gravity.RIGHT
            params.gravity = Gravity.TOP or side
            face.layoutParams = FrameLayout.LayoutParams(dp(40), dp(40), side or Gravity.CENTER_VERTICAL)
        }
        var isOnLeft = prefs.isOnLeft
        stickTo(isOnLeft)

        // Without this, dragging from the edge can count as the back gesture.
        if (Build.VERSION.SDK_INT >= 29) {
            view.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                v.systemGestureExclusionRects = listOf(Rect(0, 0, v.width, v.height))
            }
        }

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var startY = 0
        var isDragging = false
        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startY = params.y
                    isDragging = false
                    view.alpha = 1f
                }
                MotionEvent.ACTION_MOVE -> {
                    val movedX = event.rawX - downX
                    val movedY = event.rawY - downY
                    if (abs(movedX) > slop || abs(movedY) > slop) isDragging = true
                    if (isDragging) {
                        // It slides along an edge and hops to the other one
                        // as the finger passes the middle; it is never between.
                        val left = event.rawX < resources.displayMetrics.widthPixels / 2f
                        if (left != isOnLeft) {
                            isOnLeft = left
                            stickTo(left)
                        }
                        params.y = (startY + movedY).roundToInt().coerceIn(0, maxY)
                        windows.updateViewLayout(view, params)
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.alpha = IDLE_ALPHA
                    if (isDragging) {
                        prefs.isOnLeft = isOnLeft
                        prefs.height = params.y.toFloat() / maxY
                    } else {
                        view.performClick()
                    }
                }
                MotionEvent.ACTION_CANCEL -> view.alpha = IDLE_ALPHA
            }
            true
        }

        windows.addView(view, params)
        button = view
    }

    private fun openPopup() {
        val window = popup ?: newPopup().also { popup = it }
        if (window.isShowing) return
        button?.visibility = View.GONE
        window.open()
    }

    private fun newPopup() = QuickNoteWindow(this, prefs) { button?.visibility = View.VISIBLE }

    private fun notification(): Notification {
        if (Build.VERSION.SDK_INT >= 26) {
            getSystemService(NotificationManager::class.java).createNotificationChannel(
                NotificationChannel(CHANNEL, "Quick note button", NotificationManager.IMPORTANCE_MIN),
            )
        }
        val open = PendingIntent.getService(
            this,
            0,
            Intent(this, QuickNoteService::class.java).setAction(ACTION_OPEN),
            PendingIntent.FLAG_IMMUTABLE,
        )
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        return builder
            .setSmallIcon(R.drawable.ic_compose)
            .setContentTitle("Quick note button is on")
            .setContentText("Tap to write a note")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL = "quick_note"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_OPEN = "com.rushi.wrriter.quicknote.OPEN"

        // Faint enough to forget, clear enough to find.
        private const val IDLE_ALPHA = 0.4f
        private val BUTTON_FILL = Color.rgb(110, 110, 115)
        private val BUTTON_RIM = Color.argb(170, 255, 255, 255)

        /** Shows the button if it is switched on and allowed. Only call this
         *  while the app is on screen; Android refuses it from the background. */
        fun startIfEnabled(context: Context) {
            if (!QuickNotePrefs(context).isEnabled || !Settings.canDrawOverlays(context)) return
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, QuickNoteService::class.java))
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, QuickNoteService::class.java))
        }
    }
}
