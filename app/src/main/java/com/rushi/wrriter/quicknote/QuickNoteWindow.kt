package com.rushi.wrriter.quicknote

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.rushi.wrriter.R
import com.rushi.wrriter.data.SafVaultRepository
import com.rushi.wrriter.domain.QuickNote
import com.rushi.wrriter.ui.theme.DarkWrriterColors
import com.rushi.wrriter.ui.theme.LightWrriterColors
import kotlin.math.roundToInt

/**
 * A title and a note on a card, over whatever app is showing. It is built once,
 * ahead of time, from plain views, so that a tap only has to show it.
 *
 * As on the desktop, closing it saves what was typed; only Discard throws it
 * away. Leaving for another app just hides it, with the text kept.
 */
class QuickNoteWindow(
    context: Context,
    private val prefs: QuickNotePrefs,
    /** Called as the window leaves the screen, however that happens. */
    private val onHidden: () -> Unit,
) : Dialog(context, R.style.Theme_Wrriter_QuickNote) {
    private val palette = if (
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    ) {
        DarkWrriterColors
    } else {
        LightWrriterColors
    }
    private val density = context.resources.displayMetrics.density

    private val titleField = field("Title", sizeSp = 22f, font = R.font.inter_bold)
    private val bodyField = field("Write a note", sizeSp = 18f, font = R.font.inter_regular)
    private val status = text(sizeSp = 13f, color = palette.tx3.toArgb())
    private val saveButton = text(sizeSp = 15f, color = palette.onAccent.toArgb(), font = R.font.inter_semibold)
    private var vaultName: String? = null
    private var hadFocus = false

    // Home and recent apps leave a window like this on top, still focused, so
    // the system's word that they were used is what takes it away.
    private val leaving = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = putAway()
    }

    init {
        build()
        // Builds the window now rather than on the first tap.
        create()
    }

    fun open() {
        hadFocus = false
        vaultName = SafVaultRepository(context.applicationContext).startVaultName()
        status.text = vaultName?.let { "Saves to ${QuickNote.FOLDER} in $it" } ?: "Open Wrriter and add a vault first."
        titleField.setText(prefs.draftTitle)
        bodyField.setText(prefs.draftBody)
        val last = if (bodyField.text.isEmpty()) titleField else bodyField
        last.requestFocus()
        last.setSelection(last.text.length)
        updateSave()
        show()
        @Suppress("DEPRECATION")
        ContextCompat.registerReceiver(
            context,
            leaving,
            IntentFilter(Intent.ACTION_CLOSE_SYSTEM_DIALOGS),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    /** Takes the window away, keeping what was typed. */
    fun putAway(keepDraft: Boolean = true) {
        if (!isShowing) return
        if (!keepDraft) prefs.clearDraft()
        context.getSystemService(InputMethodManager::class.java)
            .hideSoftInputFromWindow(window?.decorView?.windowToken, 0)
        dismiss()
        context.unregisterReceiver(leaving)
        onHidden()
    }

    // Back, and a tap beside the card.
    override fun cancel() = saveAndClose()

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            hadFocus = true
            val focused = currentFocus ?: titleField
            focused.post {
                context.getSystemService(InputMethodManager::class.java).showSoftInput(focused, 0)
            }
        } else if (hadFocus) {
            // Another window or the lock screen: get out of the way.
            putAway()
        }
    }

    private fun saveAndClose() {
        val title = titleField.text.toString()
        val body = bodyField.text.toString()
        // Nothing typed leaves no file, and without a vault the text waits.
        if (vaultName == null || (title.isBlank() && body.isBlank())) {
            putAway()
            return
        }
        if (QuickNoteSaver.outbox(context).add(title, body) == null) {
            status.text = "Couldn't save this note. Your text is still here."
            status.setTextColor(palette.danger.toArgb())
            return
        }
        putAway(keepDraft = false)
        QuickNoteSaver.flush(context, announce = true)
    }

    private fun updateSave() {
        val canSave = vaultName != null && (titleField.text.isNotBlank() || bodyField.text.isNotBlank())
        saveButton.isEnabled = canSave
        saveButton.alpha = if (canSave) 1f else 0.4f
        status.setTextColor(palette.tx3.toArgb())
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun build() {
        titleField.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_NEXT or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setOnEditorActionListener { _, action, _ ->
                (action == EditorInfo.IME_ACTION_NEXT).also { if (it) bodyField.requestFocus() }
            }
        }
        bodyField.apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI
            gravity = Gravity.TOP
            // Room for a few lines; a long note scrolls inside.
            minLines = 4
            maxLines = 7
        }
        watch(titleField) { prefs.draftTitle = it }
        watch(bodyField) { prefs.draftBody = it }

        val discard = text(sizeSp = 15f, color = palette.tx2.toArgb(), font = R.font.inter_semibold).apply {
            text = "Discard"
            setPadding(dp(12), dp(10), dp(12), dp(10))
            setOnClickListener { putAway(keepDraft = false) }
        }
        saveButton.apply {
            text = "Save"
            setPadding(dp(22), dp(10), dp(22), dp(10))
            background = rounded(palette.accent.toArgb(), radius = 8)
            setOnClickListener { saveAndClose() }
        }
        val actions = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(discard)
            addView(View(context), LinearLayout.LayoutParams(0, 0, 1f))
            addView(saveButton)
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(palette.popover.toArgb(), radius = 16).apply { setStroke(dp(1), palette.line.toArgb()) }
            setPadding(dp(16), dp(16), dp(16), dp(16))
            elevation = dp(16).toFloat()
            // Taps on the card are not taps beside it.
            isClickable = true
            addView(titleField)
            addView(bodyField, spaced())
            addView(status, spaced())
            addView(actions, spaced())
        }

        val width = minOf(context.resources.displayMetrics.widthPixels - dp(32), dp(480))
        val root = FrameLayout(context).apply {
            setOnClickListener { saveAndClose() }
            // Near the top, so it doesn't move when the keyboard comes up.
            addView(
                card,
                FrameLayout.LayoutParams(width, WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
                    setMargins(0, dp(48), 0, dp(16))
                },
            )
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                    WindowInsetsCompat.Type.ime(),
            )
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        setContentView(root, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        window?.apply {
            @Suppress("DEPRECATION")
            setType(
                if (Build.VERSION.SDK_INT >= 26) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    WindowManager.LayoutParams.TYPE_PHONE
                },
            )
            WindowCompat.setDecorFitsSystemWindows(this, false)
            setLayout(MATCH_PARENT, MATCH_PARENT)
            @Suppress("DEPRECATION")
            setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE,
            )
        }
    }

    private fun field(hint: String, sizeSp: Float, font: Int) = EditText(context).apply {
        this.hint = hint
        textSize = sizeSp
        typeface = ResourcesCompat.getFont(context, font)
        setTextColor(palette.tx.toArgb())
        setHintTextColor(ColorStateList.valueOf(palette.tx3.toArgb()))
        background = null
        setPadding(0, 0, 0, 0)
        if (Build.VERSION.SDK_INT >= 29) {
            textCursorDrawable = GradientDrawable().apply {
                setColor(palette.tx.toArgb())
                setSize(dp(2), 0)
            }
        }
    }

    private fun text(sizeSp: Float, color: Int, font: Int = R.font.inter_regular) = TextView(context).apply {
        textSize = sizeSp
        typeface = ResourcesCompat.getFont(context, font)
        setTextColor(color)
    }

    private fun watch(field: EditText, keep: (String) -> Unit) {
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit

            override fun afterTextChanged(s: Editable) {
                keep(s.toString())
                updateSave()
            }
        })
    }

    private fun spaced() = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(12) }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        cornerRadius = dp(radius).toFloat()
        setColor(color)
    }

    private fun dp(value: Int) = (value * density).roundToInt()
}
