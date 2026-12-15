package com.clma.app.service.chatbox

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import com.clma.app.diagnostics.FunctionalDiagnostics
import com.clma.app.service.cleanupOverlayResources
import com.clma.app.service.releaseOverlayResource
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.text.format.DateUtils
import android.text.method.PasswordTransformationMethod
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.clma.app.R
import com.clma.app.data.secrets.AgentSecretsStore
import com.clma.app.data.secrets.SECRET_PURPOSE_MAX_LENGTH
import com.clma.app.service.ChatService
import com.clma.app.service.EdgeBarLook
import com.clma.app.service.taskcard.TaskCardPhase
import com.clma.app.service.taskcard.TaskCardStatus
import com.clma.app.service.taskcard.TaskCardStatusResolver
import com.clma.app.service.taskcard.TaskCardToolNames
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.util.function.Consumer

/**
 * The floating chat box the edge bar opens: a small Fluid-Cloud-style card next to the bar with
 * the conversation's recent messages, a status row while the AI replies (with 停止), and an
 * input that sends (idle) or interjects (while replying).
 *
 * A [Dialog] whose window is TYPE_APPLICATION_OVERLAY, so it shows over any app and gets the
 * keyboard / back key while open; back, the collapse arrow or a tap outside close it. Being a
 * real [Window] lets it use [Window.setBackgroundBlurRadius] (API 31+) for the frosted glass;
 * when cross-window blur is unavailable or switched off at runtime, it uses the near-opaque
 * fallback colours of [ChatBoxPalette] and draws a small pointer toward the bar (with blur the
 * blurred region is the whole window, so there is no room for a pointer outside the card).
 *
 * Plain Views (no Compose): the window has no lifecycle / saved-state owner. Main thread only.
 */
@SuppressLint("ViewConstructor", "SetTextI18n", "RtlHardcoded")
internal class EdgeBarChatBoxView(
    private val context: Context,
    private val callbacks: Callbacks,
) {
    interface Callbacks {
        fun onSelectConversation()
        fun onConversationSelected(id: String)
        fun onNewConversation()
        fun onOpen()
        fun onStop()
        fun onSend(text: String)
        fun onToolApproval(
            toolCallId: String,
            approved: Boolean,
            reason: String,
            scope: ChatService.ApprovalScope,
            toolName: String,
        )
        fun onToolAnswer(toolCallId: String, answer: String)

        /** The box was closed by the user (arrow, back, tap outside) or by [dismiss]. */
        fun onDismissed()
    }

    sealed interface Mode {
        data class Idle(val assistantName: String, val updatedAtMs: Long) : Mode
        data class Working(val status: TaskCardStatus, val startedAtMs: Long) : Mode
        data class Done(val elapsedMs: Long) : Mode
    }

    data class ConversationOption(
        val id: String,
        val title: String,
        val assistantName: String,
        val working: Boolean,
        val selected: Boolean,
    )

    data class State(
        val title: String,
        val mode: Mode,
        val items: List<ChatBoxItem>,
        val conversations: List<ConversationOption> = emptyList(),
        val keepScreenOn: Boolean = false,
    )

    /** Where the bar is, in screen pixels (its window bounds), and the screen it is on. */
    data class Anchor(
        val edge: EdgeBarLook.Edge,
        val barLeft: Int,
        val barTop: Int,
        val barWidth: Int,
        val barHeight: Int,
        val screenWidth: Int,
        val screenHeight: Int,
        val topInset: Int,
        val bottomInset: Int,
    )

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val density = context.resources.displayMetrics.density
    private fun dp(v: Float): Int = (v * density + 0.5f).toInt()
    private fun dp(v: Int): Int = dp(v.toFloat())

    private var dialog: Dialog? = null
    private var state: State? = null
    private var anchor: Anchor? = null
    private var dark = false
    private var glass = false
    /**
     * Keyboard height in px as reported by [imeProbe]; 0 = keyboard down. Deliberately *not*
     * read from the box's own window — see [imeProbe].
     */
    private var imeBottom = 0

    /**
     * Transparent, non-interactive, full-screen window that exists only to measure the keyboard.
     * The box is lifted above the keyboard, and the system reports the keyboard inset relative to
     * each window's own frame: for a window sitting above the keyboard that is 0. Reading it from
     * the box therefore put the box back down into the keyboard, which lifted it again — the card
     * jumped up and down for as long as the keyboard stayed open. This window never moves and
     * always spans the keyboard, so its inset is the real height, both coming up and going away.
     */
    private var imeProbe: View? = null
    private var dismissNotified = true
    private var pendingDialog: Dialog? = null
    private var blurListener: Consumer<Boolean>? = null

    // Views, (re)built by [buildContent] for the current palette.
    private var palette = ChatBoxPalette.of(dark = false, glass = false)
    private var chatTypeface: Typeface? = null
    private lateinit var root: LinearLayout
    private lateinit var titleView: TextView
    private lateinit var subtitleView: TextView
    private lateinit var newButton: View
    private lateinit var statusRow: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var statusElapsed: TextView
    private lateinit var scroll: ScrollView
    private lateinit var list: LinearLayout
    private lateinit var input: EditText
    private var conversationMenu: PopupWindow? = null

    private var windowBackground: Drawable? = null

    private val handler = Handler(Looper.getMainLooper())

    private val ticker = object : Runnable {
        override fun run() {
            if (dialog == null) return
            renderTimes()
            handler.postDelayed(this, TICK_MS)
        }
    }

    val isShowing: Boolean get() = dialog != null

    /** Opens the box next to the bar at [newAnchor] (re-renders it if it is already open). */
    fun show(
        newState: State,
        newAnchor: Anchor,
        darkMode: Boolean,
        customChatTypeface: Typeface? = chatTypeface,
    ) {
        anchor = newAnchor
        chatTypeface = customChatTypeface
        if (dialog != null) {
            if (darkMode != dark) setDarkMode(darkMode)
            update(newState)
            place()
            return
        }
        // Retry partial cleanup before allocating another window.
        dismiss()
        if (imeProbe != null || pendingDialog != null || conversationMenu != null) return
        dark = darkMode
        glass = blurAvailable()
        imeBottom = 0
        buildContent()
        val d = Dialog(context, R.style.Theme_EdgeBarChatBox)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        d.setContentView(root)
        d.setCanceledOnTouchOutside(true)
        // Dialog posts this listener; ignore a late call for an older dialog.
        d.setOnDismissListener { if (dialog === d) onDismissInternal() }
        val w = d.window
        if (w == null) {
            Log.w(TAG, "dialog has no window")
            return
        }
        w.setType(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            }
        )
        w.setFormat(PixelFormat.TRANSLUCENT)
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        w.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        w.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    // We move the box above the keyboard ourselves (see the IME insets below).
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                } else {
                    WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                }
        )
        dialog = d
        dismissNotified = false
        state = newState
        applyKeepScreenOn(newState.keepScreenOn)
        try {
            render(newState)
            applyBackground()
            place()
            // Before the dialog, so this window ends up below it in the z-order.
            addImeProbe()
            d.show()
        } catch (t: Throwable) {
            FunctionalDiagnostics.failure("edgebar.popup.show_failed")
            Log.w(TAG, "show failed", t)
            dismiss() // Also releases the IME probe if Dialog.show never succeeded.
            return
        }
        // Fallback only: the box sits above the keyboard, so the size this window reports drops
        // to 0 once the card is up (see [imeProbe]). Raising on a positive report keeps the first
        // lift responsive; lowering is left to the probe, which never loses sight of the keyboard.
        ViewCompat.setOnApplyWindowInsetsListener(w.decorView) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            if (ime > imeBottom) {
                imeBottom = ime
                place()
            }
            ViewCompat.onApplyWindowInsets(v, insets)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) registerBlurListener()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, TICK_MS)
        scrollToBottom()
    }

    /** New content for the open box (no-op while closed). */
    fun update(newState: State) {
        if (dialog == null) return
        val stick = isNearBottom()
        if (state?.conversations != newState.conversations) conversationMenu?.dismiss()
        state = newState
        applyKeepScreenOn(newState.keepScreenOn)
        render(newState)
        if (stick) scrollToBottom()
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        val window = dialog?.window ?: return
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    /** Light / dark changed while open: rebuild with the new palette, keeping the typed text. */
    fun setDarkMode(darkMode: Boolean) {
        if (darkMode == dark) return
        dark = darkMode
        rebuild()
    }

    /** Updates the typeface used for user/AI chat bubbles (and input field). */
    fun setChatTypeface(typeface: Typeface?) {
        if (chatTypeface == typeface) return
        chatTypeface = typeface
        rebuild()
    }

    /** Closes the box ([Callbacks.onDismissed] is still called once). */
    fun dismiss() {
        onDismissInternal() // Resource cleanup is required even with no dialog.
    }

    /** Clears the field after a successful send and drops the keyboard. */
    fun clearInput() {
        if (dialog == null) return
        input.setText("")
        imm().hideSoftInputFromWindow(input.windowToken, 0)
    }

    private fun onDismissInternal() {
        val oldDialog = dialog ?: pendingDialog
        pendingDialog = oldDialog
        val menu = conversationMenu
        val notify = !dismissNotified
        // Clear identity before Dialog posts its listener; cleanup and callback are idempotent.
        dialog = null
        state = null
        dismissNotified = true
        cleanupOverlayResources(
            { Log.w(TAG, "window cleanup failed", it) },
            { handler.removeCallbacksAndMessages(null) },
            { menu?.dismiss(); if (conversationMenu === menu) conversationMenu = null },
            {
                val released = releaseOverlayResource(
                    resource = oldDialog,
                    quiesce = { it.window?.decorView?.visibility = View.GONE },
                    remove = { d ->
                        d.dismiss()
                        // Cover partially successful show() before Dialog marks itself showing.
                        d.window?.peekDecorView()?.let { decor ->
                            if (decor.parent != null) wm.removeViewImmediate(decor)
                        }
                    },
                    onFailure = { Log.w(TAG, "dialog removal failed (reference retained)", it) },
                )
                if (released) pendingDialog = null
            },
            { removeImeProbe() },
            { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) unregisterBlurListener() },
            { if (notify) callbacks.onDismissed() },
        )
    }

    // ---- Content ----

    private fun rebuild() {
        val d = dialog ?: return
        conversationMenu?.dismiss()
        conversationMenu = null
        val typed = input.text?.toString().orEmpty()
        palette = ChatBoxPalette.of(dark, glass)
        buildContent()
        d.setContentView(root)
        input.setText(typed)
        state?.let(::render)
        applyBackground()
        place()
        scrollToBottom()
    }

    private fun buildContent() {
        palette = ChatBoxPalette.of(dark, glass)
        val p = palette

        titleView = TextView(context).apply {
            setTextColor(p.title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.DEFAULT_BOLD
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
            setCompoundDrawablesWithIntrinsicBounds(0, 0, R.drawable.chat_box_arrow_down, 0)
            compoundDrawablePadding = dp(4)
            compoundDrawableTintList = ColorStateList.valueOf(p.subtitle)
        }
        subtitleView = TextView(context).apply {
            setTextColor(p.subtitle)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }
        newButton = iconButton(IconView.Kind.PLUS, R.string.chat_box_new_conversation, filled = true) {
            callbacks.onNewConversation()
        }
        val openButton = iconButton(IconView.Kind.OPEN, R.string.chat_box_open, filled = true) {
            callbacks.onOpen()
        }
        val collapseButton = iconButton(collapseKind(), R.string.chat_box_collapse, filled = false) {
            dismiss()
        }
        val conversationButton = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = context.getString(R.string.chat_box_select_conversation)
            setOnClickListener { anchorView -> showConversationMenu(anchorView) }
            addView(titleView)
            addView(subtitleView, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(1) })
        }
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(appIconView(), LinearLayout.LayoutParams(dp(32), dp(32)))
            addView(conversationButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(10)
                rightMargin = dp(6)
            })
            addView(newButton, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(6) })
            addView(openButton, LinearLayout.LayoutParams(dp(30), dp(30)).apply { rightMargin = dp(2) })
            addView(collapseButton, LinearLayout.LayoutParams(dp(30), dp(30)))
        }

        statusText = TextView(context).apply {
            setTextColor(p.statusText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }
        statusElapsed = TextView(context).apply {
            setTextColor(p.subtitle)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            fontFeatureSettings = "tnum"
            setSingleLine(true)
        }
        val stopPill = TextView(context).apply {
            text = context.getString(R.string.chat_box_stop)
            setTextColor(p.stopText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setPadding(dp(10), 0, dp(10), 0)
            background = rounded(p.stopBg, dp(13).toFloat())
            setOnClickListener { callbacks.onStop() }
        }
        statusRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(p.statusBg, dp(12).toFloat())
            setPadding(dp(10), dp(5), dp(6), dp(5))
            addView(ProgressBar(context, null, android.R.attr.progressBarStyleSmall).apply {
                isIndeterminate = true
                indeterminateTintList = ColorStateList.valueOf(p.accent)
            }, LinearLayout.LayoutParams(dp(13), dp(13)))
            addView(statusText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = dp(7)
            })
            addView(statusElapsed, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { leftMargin = dp(6); rightMargin = dp(6) })
            addView(stopPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(26)))
        }

        list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            // Few messages sit at the bottom, next to the input, like a chat.
            gravity = Gravity.BOTTOM
            setPadding(0, dp(24), 0, dp(2))
        }
        scroll = object : ScrollView(context) {
            // Fade only at the top (older messages); the newest message sits flush at the bottom.
            override fun getBottomFadingEdgeStrength(): Float = 0f
        }.apply {
            isVerticalFadingEdgeEnabled = true
            setFadingEdgeLength(dp(28))
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = true
            addView(list, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
        }

        input = EditText(context).apply {
            setTextColor(p.inputText)
            setHintTextColor(p.hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = chatTypeface ?: Typeface.DEFAULT
            background = rounded(p.inputBg, dp(19).toFloat()).apply { setStroke(dp(1), p.inputBorder) }
            setPadding(dp(14), dp(8), dp(14), dp(8))
            minHeight = dp(38)
            maxLines = 3
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setHorizontallyScrolling(false)
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    submitInput()
                    true
                } else {
                    false
                }
            }
        }
        val sendButton = FrameLayout(context).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(ChatBoxPalette.SEND_START, ChatBoxPalette.SEND_END),
            ).apply { shape = GradientDrawable.OVAL }
            contentDescription = context.getString(R.string.chat_box_send)
            addView(IconView(context, IconView.Kind.SEND, 0xFFFFFFFF.toInt()), FrameLayout.LayoutParams(dp(17), dp(17), Gravity.CENTER))
            setOnClickListener { submitInput() }
        }
        val inputRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(sendButton, LinearLayout.LayoutParams(dp(38), dp(38)).apply { leftMargin = dp(8) })
        }

        root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(header, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            addView(statusRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) })
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
            })
            addView(inputRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) })
        }
    }

    private fun showConversationMenu(anchorView: View) {
        conversationMenu?.dismiss()
        val conversations = state?.conversations.orEmpty().sortedByDescending { it.working }
        // A popup has no cross-window blur: use the chat box's opaque fallback palette.
        val p = ChatBoxPalette.of(dark, glass = false)
        val rows = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        val content = ScrollView(context).apply {
            isFillViewport = false
            isVerticalScrollBarEnabled = false
            addView(rows)
        }
        val popup = PopupWindow(
            content,
            minOf(root.width, dp(320)),
            ViewGroup.LayoutParams.WRAP_CONTENT,
            true,
        ).apply {
            setBackgroundDrawable(rounded(p.surface, dp(24).toFloat()).apply {
                setStroke(dp(1), p.rim)
            })
            elevation = dp(12).toFloat()
            isOutsideTouchable = true
        }
        if (conversations.isEmpty()) {
            rows.addView(TextView(context).apply {
                text = context.getString(R.string.chat_box_no_recent_conversations)
                setTextColor(p.subtitle)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                setPadding(dp(16), dp(20), dp(16), dp(20))
            })
        }
        conversations.forEach { conversation ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(56)
                setPadding(dp(14), dp(12), dp(14), dp(12))
                isSelected = conversation.selected
                isFocusable = true
                background = RippleDrawable(
                    ColorStateList.valueOf(p.control),
                    rounded(if (conversation.selected) p.statusBg else android.graphics.Color.TRANSPARENT, dp(16).toFloat()),
                    rounded(android.graphics.Color.WHITE, dp(16).toFloat()),
                )
                addView(LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(TextView(context).apply {
                        text = conversation.title.ifBlank { context.getString(R.string.chat_box_untitled) }
                        setTextColor(if (conversation.selected) p.accent else p.title)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        typeface = if (conversation.selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    })
                    addView(TextView(context).apply {
                        text = if (conversation.working) {
                            context.getString(R.string.chat_box_conversation_working, conversation.assistantName)
                        } else {
                            conversation.assistantName
                        }
                        setTextColor(p.subtitle)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setSingleLine(true)
                        ellipsize = TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply { topMargin = dp(3) })
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                if (conversation.selected) {
                    addView(IconView(context, IconView.Kind.CHECK, p.accent),
                        LinearLayout.LayoutParams(dp(20), dp(20)).apply { leftMargin = dp(12) })
                }
                setOnClickListener {
                    popup.dismiss()
                    callbacks.onConversationSelected(conversation.id)
                }
            }
            rows.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = if (rows.childCount > 0) dp(4) else 0 })
        }
        val maxHeight = (root.height * 0.65f).toInt().coerceAtLeast(dp(56))
        content.measure(
            View.MeasureSpec.makeMeasureSpec(popup.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxHeight, View.MeasureSpec.AT_MOST),
        )
        popup.height = content.measuredHeight
        popup.setOnDismissListener { if (conversationMenu === popup) conversationMenu = null }
        conversationMenu = popup
        popup.showAsDropDown(anchorView, 0, dp(8), Gravity.START)
    }

    private fun render(s: State) {
        titleView.text = s.title.ifBlank { context.getString(R.string.chat_box_untitled) }
        val working = s.mode is Mode.Working
        statusRow.visibility = if (working) View.VISIBLE else View.GONE
        newButton.visibility = if (working) View.GONE else View.VISIBLE
        input.hint = context.getString(if (working) R.string.chat_box_interject_hint else R.string.chat_box_input_hint)
        when (val m = s.mode) {
            is Mode.Working -> {
                subtitleView.setTextColor(palette.subtitle)
                statusText.text = when (val phase = m.status.phase) {
                    TaskCardPhase.Thinking -> context.getString(R.string.chat_box_status_thinking)
                    TaskCardPhase.Writing -> context.getString(R.string.chat_box_status_writing)
                    is TaskCardPhase.Tool -> context.getString(R.string.chat_box_status_tool, toolName(phase.rawName))
                }
            }
            is Mode.Done -> {
                subtitleView.setTextColor(palette.doneText)
                subtitleView.text = context.getString(
                    R.string.chat_box_subtitle_done,
                    TaskCardStatusResolver.formatElapsed(m.elapsedMs),
                )
            }
            is Mode.Idle -> subtitleView.setTextColor(palette.subtitle)
        }
        renderTimes()
        renderItems(s.items)
    }

    /** The parts that change with the clock: elapsed time, relative "updated" time, step. */
    private fun renderTimes() {
        val s = state ?: return
        when (val m = s.mode) {
            is Mode.Working -> {
                subtitleView.text = if (m.status.step > 1) {
                    context.getString(R.string.chat_box_subtitle_working_step, m.status.step)
                } else {
                    context.getString(R.string.chat_box_subtitle_working)
                }
                statusElapsed.text = context.getString(
                    R.string.chat_box_elapsed,
                    TaskCardStatusResolver.formatElapsed(SystemClock.elapsedRealtime() - m.startedAtMs),
                )
            }
            is Mode.Idle -> {
                subtitleView.text = context.getString(
                    R.string.chat_box_subtitle_idle,
                    m.assistantName,
                    relativeTime(m.updatedAtMs),
                )
            }
            is Mode.Done -> Unit
        }
    }

    private fun relativeTime(atMs: Long): String {
        val now = System.currentTimeMillis()
        if (atMs <= 0L || now - atMs < DateUtils.MINUTE_IN_MILLIS) return context.getString(R.string.chat_box_just_now)
        return DateUtils.getRelativeTimeSpanString(atMs, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }

    /** Updates the message rows in place (only changed texts are touched while streaming). */
    private fun renderItems(items: List<ChatBoxItem>) {
        val maxBubble = ((anchor?.screenWidth ?: context.resources.displayMetrics.widthPixels) * 0.62f).toInt()
        for ((i, item) in items.withIndex()) {
            val kind = kindOf(item)
            val existing = list.getChildAt(i)
            val view = if (existing != null && existing.tag == kind) {
                existing
            } else {
                if (existing != null) list.removeViewAt(i)
                newRowView(kind, maxBubble).also { list.addView(it, i, rowParams(kind)) }
            }
            if (kind == KIND_REQUEST_SECRET) {
                val holder = view.getTag(R.id.chat_box_row_holder) as? RequestSecretCardViewHolder
                holder?.bind(item as ChatBoxItem.RequestSecretCard)
            } else if (view is TextView) {
                val content = formatContent(item)
                val raw = rawTextOf(item)
                if (view.getTag(R.id.chat_box_row_raw) != raw) {
                    view.setTag(R.id.chat_box_row_raw, raw)
                    view.text = content
                }
            }
        }
        while (list.childCount > items.size) list.removeViewAt(list.childCount - 1)
    }

    private fun kindOf(item: ChatBoxItem): Int = when (item) {
        is ChatBoxItem.Bubble -> if (item.fromUser) KIND_USER else KIND_AI
        is ChatBoxItem.ToolChip -> KIND_TOOL
        is ChatBoxItem.RequestSecretCard -> KIND_REQUEST_SECRET
    }

    private fun rawTextOf(item: ChatBoxItem): String = when (item) {
        is ChatBoxItem.Bubble -> buildString {
            append(item.text)
            repeat(item.images) {
                if (isNotEmpty()) append(' ')
                append(context.getString(R.string.chat_box_image))
            }
            repeat(item.files) {
                if (isNotEmpty()) append(' ')
                append(context.getString(R.string.chat_box_file))
            }
        }
        is ChatBoxItem.ToolChip -> context.getString(
            if (item.done) R.string.chat_box_tool_done else R.string.chat_box_tool_running,
            toolName(item.rawName),
        )
        is ChatBoxItem.RequestSecretCard ->
            "secret:${item.toolCallId}:${item.secretName}:${item.isPending}:${item.isAnswered}:${item.isDenied}:${item.storedName}"
    }

    private fun formatContent(item: ChatBoxItem): CharSequence = when (item) {
        is ChatBoxItem.Bubble -> {
            val formatted = ChatBoxMarkdown.format(item.text, codeBgColor = palette.toolChip)
            if (item.images == 0 && item.files == 0) {
                formatted
            } else {
                android.text.SpannableStringBuilder(formatted).apply {
                    repeat(item.images) {
                        if (isNotEmpty()) append(' ')
                        append(context.getString(R.string.chat_box_image))
                    }
                    repeat(item.files) {
                        if (isNotEmpty()) append(' ')
                        append(context.getString(R.string.chat_box_file))
                    }
                }
            }
        }
        is ChatBoxItem.ToolChip -> rawTextOf(item)
        is ChatBoxItem.RequestSecretCard -> ""
    }

    private fun newRowView(kind: Int, maxBubble: Int): View = when (kind) {
        KIND_REQUEST_SECRET -> RequestSecretCardViewHolder().root
        else -> newRow(kind, maxBubble)
    }

    private fun newRow(kind: Int, maxBubble: Int): TextView = TextView(context).apply {
        tag = kind
        val p = palette
        when (kind) {
            KIND_USER -> {
                setTextColor(0xFFFFFFFF.toInt())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setLineSpacing(dp(1.5f).toFloat(), 1f)
                typeface = chatTypeface ?: Typeface.DEFAULT
                maxWidth = maxBubble
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = GradientDrawable(
                    GradientDrawable.Orientation.TL_BR,
                    intArrayOf(ChatBoxPalette.USER_BUBBLE_START, ChatBoxPalette.USER_BUBBLE_END),
                ).apply { cornerRadii = corners(14f, 14f, 4f, 14f) }
            }
            KIND_AI -> {
                setTextColor(p.aiText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setLineSpacing(dp(1.5f).toFloat(), 1f)
                typeface = chatTypeface ?: Typeface.DEFAULT
                maxWidth = maxBubble
                setPadding(dp(10), dp(7), dp(10), dp(7))
                background = GradientDrawable().apply {
                    setColor(p.aiBubble)
                    cornerRadii = corners(14f, 14f, 14f, 4f)
                }
            }
            else -> {
                setTextColor(p.toolText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                maxWidth = maxBubble
                setPadding(dp(9), dp(3), dp(9), dp(3))
                background = rounded(p.toolChip, dp(9).toFloat())
            }
        }
    }

    private fun rowParams(kind: Int) = LinearLayout.LayoutParams(
        if (kind == KIND_REQUEST_SECRET) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
        ViewGroup.LayoutParams.WRAP_CONTENT,
    ).apply {
        gravity = if (kind == KIND_USER) Gravity.END else Gravity.START
        topMargin = dp(7)
    }

    private inner class RequestSecretCardViewHolder {
        private val cardRoot = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            tag = KIND_REQUEST_SECRET
            setTag(R.id.chat_box_row_holder, this@RequestSecretCardViewHolder)
        }

        val root: View get() = cardRoot

        // --- Settled View (denied or answered) ---
        private val settledView = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(palette.toolChip, dp(12).toFloat())
            visibility = View.GONE
        }
        private val settledIcon = IconView(context, IconView.Kind.CHECK, palette.accent)
        private val settledText = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }

        // --- Form View (pending or waiting) ---
        private val formView = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = GradientDrawable().apply {
                setColor(palette.aiBubble)
                cornerRadius = dp(14).toFloat()
                setStroke(dp(1), palette.inputBorder)
            }
        }

        // Title row: Lock icon + "Secure input"
        private val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        private val lockIcon = IconView(context, IconView.Kind.LOCK, palette.accent)
        private val titleText = TextView(context).apply {
            setText(R.string.chat_message_tool_request_secret_title)
            setTextColor(palette.title)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.DEFAULT_BOLD
            setSingleLine(true)
            ellipsize = TextUtils.TruncateAt.END
        }

        // Prompt
        private val promptText = TextView(context).apply {
            setTextColor(palette.aiText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setLineSpacing(dp(1.5f).toFloat(), 1f)
            typeface = chatTypeface ?: Typeface.DEFAULT
        }

        // Waiting label (shown if !isPending)
        private val waitingText = TextView(context).apply {
            setText(R.string.chat_interactive_card_waiting)
            setTextColor(palette.subtitle)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }

        // Form content container (shown if isPending)
        private val formInputs = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        // Name & overwrite label
        private val nameLabel = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
        }

        // Hint label
        private val hintLabel = TextView(context).apply {
            setText(R.string.chat_message_tool_request_secret_hint)
            setTextColor(palette.subtitle)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
        }

        private val purposeInput = EditText(context).apply {
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setTextColor(palette.inputText)
            setHintTextColor(palette.hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setHint(R.string.secret_purpose_label)
            setSingleLine(true)
            filters = arrayOf(InputFilter.LengthFilter(SECRET_PURPOSE_MAX_LENGTH))
            background = rounded(palette.inputBg, dp(8).toFloat()).apply {
                setStroke(dp(1), palette.inputBorder)
            }
        }

        // Value EditText
        private val valueInput = EditText(context).apply {
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setTextColor(palette.inputText)
            setHintTextColor(palette.hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setHint(R.string.chat_message_tool_request_secret_value_label)
            background = rounded(palette.inputBg, dp(8).toFloat()).apply {
                setStroke(dp(1), palette.inputBorder)
            }
        }

        // Confirm EditText
        private val confirmInput = EditText(context).apply {
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setTextColor(palette.inputText)
            setHintTextColor(palette.hint)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setHint(R.string.chat_message_tool_request_secret_confirm_label)
            background = rounded(palette.inputBg, dp(8).toFloat()).apply {
                setStroke(dp(1), palette.inputBorder)
            }
        }

        // Toggle show/hide plaintext button
        private val toggleShowBtn = TextView(context).apply {
            setText(R.string.chat_message_tool_request_secret_show)
            setTextColor(palette.accent)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            isClickable = true
            isFocusable = true
            setPadding(dp(2), dp(4), dp(2), dp(4))
        }

        // Error message
        private val errorText = TextView(context).apply {
            setTextColor(palette.stopText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            visibility = View.GONE
        }

        // Buttons row
        private val buttonsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }

        private val cancelBtn = TextView(context).apply {
            setText(R.string.chat_interactive_card_cancel)
            setTextColor(palette.subtitle)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            isClickable = true
            isFocusable = true
        }

        private val storeBtn = TextView(context).apply {
            setText(R.string.chat_message_tool_request_secret_store)
            setTextColor(0xFFFFFFFF.toInt())
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = rounded(palette.accent, dp(14).toFloat())
            isClickable = true
            isFocusable = true
        }

        private var boundToolCallId: String? = null
        private var showPlain: Boolean = false
        private var inFlight: Boolean = false
        private var currentItem: ChatBoxItem.RequestSecretCard? = null

        init {
            cardRoot.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) {
                    clearPlaintext()
                }
            })

            // Settled view layout
            val iconLp = LinearLayout.LayoutParams(dp(14), dp(14)).apply {
                rightMargin = dp(6)
            }
            settledView.addView(settledIcon, iconLp)
            settledView.addView(
                settledText,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            cardRoot.addView(
                settledView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            // Form view layout
            titleRow.addView(
                lockIcon,
                LinearLayout.LayoutParams(dp(15), dp(15)).apply {
                    rightMargin = dp(6)
                },
            )
            titleRow.addView(
                titleText,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
            formView.addView(
                titleRow,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            val promptLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            formView.addView(promptText, promptLp)

            val waitingLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            formView.addView(waitingText, waitingLp)

            // Form inputs
            val nameLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            formInputs.addView(nameLabel, nameLp)

            val hintLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
            formInputs.addView(hintLabel, hintLp)

            val purposeLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            formInputs.addView(purposeInput, purposeLp)
            formInputs.addView(TextView(context).apply {
                setPadding(dp(2), dp(3), dp(2), 0)
                setText(R.string.secret_purpose_hint)
                setTextColor(palette.subtitle)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            })

            val valLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            formInputs.addView(valueInput, valLp)

            val confLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
            formInputs.addView(confirmInput, confLp)

            val toggleLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
            formInputs.addView(toggleShowBtn, toggleLp)

            val errLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
            formInputs.addView(errorText, errLp)

            // Buttons
            val cancelLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { rightMargin = dp(8) }
            buttonsRow.addView(cancelBtn, cancelLp)
            buttonsRow.addView(
                storeBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            val btnRowLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
            formInputs.addView(buttonsRow, btnRowLp)

            val formInputsLp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
            formView.addView(formInputs, formInputsLp)

            cardRoot.addView(
                formView,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            setupListeners()
        }

        private fun setupListeners() {
            val watcher = object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    errorText.text = null
                    errorText.visibility = View.GONE
                    updateStoreButtonState()
                }
                override fun afterTextChanged(s: Editable?) {}
            }
            purposeInput.addTextChangedListener(watcher)
            valueInput.addTextChangedListener(watcher)
            confirmInput.addTextChangedListener(watcher)

            toggleShowBtn.setOnClickListener {
                showPlain = !showPlain
                toggleShowBtn.setText(
                    if (showPlain) R.string.chat_message_tool_request_secret_hide
                    else R.string.chat_message_tool_request_secret_show,
                )
                updateTransformation()
            }

            confirmInput.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    storeBtn.performClick()
                    true
                } else false
            }

            cancelBtn.setOnClickListener {
                if (inFlight) return@setOnClickListener
                val item = currentItem ?: return@setOnClickListener
                inFlight = true
                clearPlaintext()
                callbacks.onToolApproval(
                    item.toolCallId,
                    false,
                    INTERACTIVE_CANCEL_REASON,
                    ChatService.ApprovalScope.Once,
                    item.toolName,
                )
            }

            storeBtn.setOnClickListener {
                if (inFlight) return@setOnClickListener
                val item = currentItem ?: return@setOnClickListener
                val store = AgentSecretsStore(context)
                val isPrivateKey = item.kind == "private_key"
                val nameValid = store.isValidName(item.secretName)
                val vText = valueInput.text?.toString().orEmpty()
                val cText = confirmInput.text?.toString().orEmpty()
                val purpose = purposeInput.text?.toString().orEmpty()

                when {
                    !nameValid -> showError("Invalid vault name")
                    vText.isEmpty() -> showError("Value required")
                    !isPrivateKey && vText != cText -> showError("Values do not match")
                    else -> {
                        inFlight = true
                        val ok = store.set(item.secretName, vText, purpose)
                        clearPlaintext()
                        if (!ok) {
                            inFlight = false
                            showError("Failed to store secret")
                            return@setOnClickListener
                        }
                        val answerPayload = buildJsonObject {
                            put("stored", true)
                            put("name", item.secretName)
                            put("kind", item.kind)
                        }
                        callbacks.onToolAnswer(item.toolCallId, answerPayload.toString())
                    }
                }
            }
        }

        private fun clearPlaintext() {
            valueInput.setText("")
            confirmInput.setText("")
            imm().hideSoftInputFromWindow(cardRoot.windowToken, 0)
        }

        private fun showError(msg: String) {
            errorText.text = msg
            errorText.visibility = View.VISIBLE
        }

        private fun updateTransformation() {
            val item = currentItem ?: return
            val isPrivateKey = item.kind == "private_key"
            val show = showPlain || isPrivateKey
            valueInput.transformationMethod = if (show) null else PasswordTransformationMethod.getInstance()
            confirmInput.transformationMethod = if (showPlain) null else PasswordTransformationMethod.getInstance()
            valueInput.setSelection(valueInput.length())
            confirmInput.setSelection(confirmInput.length())
        }

        private fun updateStoreButtonState() {
            val item = currentItem ?: return
            val isPrivateKey = item.kind == "private_key"
            val store = AgentSecretsStore(context)
            val nameValid = store.isValidName(item.secretName)
            val vText = valueInput.text?.toString().orEmpty()
            val cText = confirmInput.text?.toString().orEmpty()
            val enabled = !inFlight && nameValid && !purposeInput.text.isNullOrBlank() &&
                vText.isNotEmpty() && (isPrivateKey || cText.isNotEmpty())
            storeBtn.isEnabled = enabled
            storeBtn.alpha = if (enabled) 1.0f else 0.5f
            cancelBtn.isEnabled = !inFlight
            cancelBtn.alpha = if (!inFlight) 1.0f else 0.5f
        }

        fun bind(item: ChatBoxItem.RequestSecretCard) {
            currentItem = item
            if (item.isDenied || item.isAnswered) {
                purposeInput.setText("")
                clearPlaintext()
                inFlight = false
                formView.visibility = View.GONE
                settledView.visibility = View.VISIBLE
                if (item.isDenied) {
                    settledIcon.setKind(IconView.Kind.CROSS)
                    settledIcon.setIconColor(palette.subtitle)
                    settledText.setText(R.string.chat_interactive_card_cancelled)
                    settledText.setTextColor(palette.subtitle)
                } else {
                    settledIcon.setKind(IconView.Kind.CHECK)
                    settledIcon.setIconColor(palette.accent)
                    val sName = item.storedName?.ifBlank { item.secretName } ?: item.secretName
                    settledText.text = context.getString(R.string.chat_message_tool_request_secret_stored, sName)
                    settledText.setTextColor(palette.accent)
                }
                return
            }

            settledView.visibility = View.GONE
            formView.visibility = View.VISIBLE

            promptText.text = if (item.prompt.isNotBlank()) item.prompt else {
                context.getString(R.string.chat_message_tool_request_secret_default_prompt, item.secretName.ifBlank { "…" })
            }

            if (!item.isPending) {
                waitingText.visibility = View.VISIBLE
                formInputs.visibility = View.GONE
                return
            }

            waitingText.visibility = View.GONE
            formInputs.visibility = View.VISIBLE

            val store = AgentSecretsStore(context)
            if (boundToolCallId != item.toolCallId) {
                boundToolCallId = item.toolCallId
                purposeInput.setText(item.suggestedPurpose ?: store.purpose(item.secretName).orEmpty())
                valueInput.setText("")
                confirmInput.setText("")
                showPlain = false
                inFlight = false
                errorText.text = null
                errorText.visibility = View.GONE
                toggleShowBtn.setText(R.string.chat_message_tool_request_secret_show)
            }

            val isPrivateKey = item.kind == "private_key"
            val nameValid = store.isValidName(item.secretName)
            val existsAlready = nameValid && store.has(item.secretName)

            val baseNameLabel = context.getString(R.string.chat_message_tool_request_secret_name_label, item.secretName.ifBlank { "—" })
            if (existsAlready) {
                nameLabel.text = "$baseNameLabel · " + context.getString(R.string.chat_message_tool_request_secret_overwrite)
                nameLabel.setTextColor(palette.accent)
            } else {
                nameLabel.text = baseNameLabel
                nameLabel.setTextColor(palette.subtitle)
            }

            if (isPrivateKey) {
                confirmInput.visibility = View.GONE
                toggleShowBtn.visibility = View.GONE
                valueInput.isSingleLine = false
                valueInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                valueInput.minLines = 3
                valueInput.maxLines = 8
            } else {
                confirmInput.visibility = View.VISIBLE
                toggleShowBtn.visibility = View.VISIBLE
                valueInput.isSingleLine = true
                valueInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                valueInput.minLines = 1
                valueInput.maxLines = 1
                confirmInput.isSingleLine = true
                confirmInput.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }

            updateTransformation()
            updateStoreButtonState()
        }
    }

    /** Corner radii in dp: top-left, top-right, bottom-right, bottom-left. */
    private fun corners(tl: Float, tr: Float, br: Float, bl: Float): FloatArray {
        val a = dp(tl).toFloat()
        val b = dp(tr).toFloat()
        val c = dp(br).toFloat()
        val d = dp(bl).toFloat()
        return floatArrayOf(a, a, b, b, c, c, d, d)
    }

    private fun isNearBottom(): Boolean {
        val child = scroll.getChildAt(0) ?: return true
        return scroll.scrollY + scroll.height >= child.height - dp(48)
    }

    private fun scrollToBottom() {
        scroll.post {
            val child = scroll.getChildAt(0) ?: return@post
            scroll.scrollTo(0, (child.height - scroll.height).coerceAtLeast(0))
        }
    }

    private fun toolName(raw: String): String = TaskCardToolNames.displayName(context, raw)

    private fun submitInput() {
        val text = input.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        callbacks.onSend(text)
    }

    // ---- Window: glass / fallback background and placement ----

    private fun blurAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && runCatching { wm.isCrossWindowBlurEnabled }.getOrDefault(false)

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerBlurListener() {
        val listener = Consumer<Boolean> { enabled ->
            if (dialog != null) handler.post {
                if (dialog == null || enabled == glass) return@post
                glass = enabled
                rebuild()
            }
        }
        runCatching { wm.addCrossWindowBlurEnabledListener(listener) }
            .onSuccess { blurListener = listener }
            .onFailure { Log.w(TAG, "blur listener failed", it) }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun unregisterBlurListener() {
        val listener = blurListener ?: return
        runCatching { wm.removeCrossWindowBlurEnabledListener(listener) }
            .onSuccess { blurListener = null }
            .onFailure { Log.w(TAG, "blur listener removal failed (reference retained)", it) }
    }

    private fun applyBackground() {
        val w = dialog?.window ?: return
        val p = palette
        val radius = dp(CORNER_DP).toFloat()
        val bg: Drawable = if (glass) {
            // The blurred region takes the bounds and rounded corners of this drawable.
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radius
                setColor(p.surface)
                setStroke(dp(1), p.rim)
            }
        } else {
            PointerCardBackground(p.surface, p.rim, dp(1).toFloat(), radius, dp(POINTER_DP).toFloat())
        }
        windowBackground = bg
        w.setBackgroundDrawable(bg)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { w.setBackgroundBlurRadius(if (glass && !com.clma.app.powersave.PowerSaving.isOn) dp(BLUR_DP) else 0) }
        }
    }

    /**
     * Window bounds from [anchor]: ~88% of the screen wide and ~55% tall; below a top bar,
     * beside a side bar (vertically centred on it, kept on screen). With the keyboard up the
     * box moves up so its bottom stays above the keyboard.
     */
    private fun place() {
        val d = dialog ?: return
        val w = d.window ?: return
        val a = anchor ?: return
        val margin = dp(MARGIN_DP)
        val gap = dp(GAP_DP)
        val pad = dp(PADDING_DP)
        val pointer = if (glass) 0 else dp(POINTER_DP)
        val pillThin = dp(EdgeBarLook.BAR_WIDTH_DP)
        val barCenterX = a.barLeft + a.barWidth / 2
        val barCenterY = a.barTop + a.barHeight / 2
        val usableTop = a.topInset + margin
        val usableBottom = a.screenHeight - a.bottomInset - margin

        var side = when (a.edge) {
            EdgeBarLook.Edge.TOP -> PointerCardBackground.Side.TOP
            EdgeBarLook.Edge.RIGHT -> PointerCardBackground.Side.RIGHT
            EdgeBarLook.Edge.LEFT -> PointerCardBackground.Side.LEFT
        }
        val cardWidth: Int
        val cardHeight = (a.screenHeight * HEIGHT_FRACTION).toInt()
            .coerceAtMost(usableBottom - usableTop - pointer)
        val x: Int
        var y: Int
        when (a.edge) {
            EdgeBarLook.Edge.TOP -> {
                cardWidth = (a.screenWidth * WIDTH_FRACTION).toInt().coerceAtMost(a.screenWidth - 2 * margin)
                x = (barCenterX - cardWidth / 2).coerceIn(margin, (a.screenWidth - margin - cardWidth).coerceAtLeast(margin))
                y = a.barTop + pillThin + gap
            }
            EdgeBarLook.Edge.RIGHT -> {
                val right = a.screenWidth - pillThin - gap
                cardWidth = (a.screenWidth * WIDTH_FRACTION).toInt().coerceAtMost(right - margin - pointer)
                x = right - cardWidth - pointer
                y = (barCenterY - cardHeight / 2).coerceIn(usableTop, (usableBottom - cardHeight).coerceAtLeast(usableTop))
            }
            EdgeBarLook.Edge.LEFT -> {
                cardWidth = (a.screenWidth * WIDTH_FRACTION).toInt()
                    .coerceAtMost(a.screenWidth - pillThin - gap - margin - pointer)
                x = pillThin + gap
                y = (barCenterY - cardHeight / 2).coerceIn(usableTop, (usableBottom - cardHeight).coerceAtLeast(usableTop))
            }
        }
        val winWidth = cardWidth + if (side == PointerCardBackground.Side.TOP) 0 else pointer
        val winHeight = cardHeight + if (side == PointerCardBackground.Side.TOP) pointer else 0

        // Keyboard: keep the box's bottom above it (and drop the pointer, it no longer lines up).
        if (imeBottom > 0) {
            val limit = a.screenHeight - imeBottom - margin
            if (y + winHeight > limit) {
                y = (limit - winHeight).coerceAtLeast(usableTop)
                side = PointerCardBackground.Side.NONE
            }
        }

        root.setPadding(
            pad + if (side == PointerCardBackground.Side.LEFT) pointer else 0,
            pad - dp(2) + if (side == PointerCardBackground.Side.TOP) pointer else 0,
            pad + if (side == PointerCardBackground.Side.RIGHT) pointer else 0,
            pad - dp(4),
        )
        (windowBackground as? PointerCardBackground)?.let { bg ->
            bg.side = if (pointer == 0) PointerCardBackground.Side.NONE else side
            bg.pointerAt = when (side) {
                PointerCardBackground.Side.TOP -> (barCenterX - x).toFloat()
                PointerCardBackground.Side.LEFT, PointerCardBackground.Side.RIGHT -> (barCenterY - y).toFloat()
                PointerCardBackground.Side.NONE -> 0f
            }
            bg.inset = pointer.toFloat()
            bg.anchorSide = when (a.edge) {
                EdgeBarLook.Edge.TOP -> PointerCardBackground.Side.TOP
                EdgeBarLook.Edge.RIGHT -> PointerCardBackground.Side.RIGHT
                EdgeBarLook.Edge.LEFT -> PointerCardBackground.Side.LEFT
            }
        }

        val lp = w.attributes
        val gravity = Gravity.TOP or Gravity.LEFT
        // Writing the attributes re-lays out the whole window. The box is re-placed on every
        // state update (~once a second), and re-laying out an overlay window with unchanged
        // bounds makes the card blink on some ROMs, so skip it when nothing moved.
        val moved = lp.gravity != gravity || lp.x != x || lp.y != y ||
            lp.width != winWidth || lp.height != winHeight
        lp.gravity = gravity
        lp.x = x
        lp.y = y
        lp.width = winWidth
        lp.height = winHeight
        lp.dimAmount = 0f
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) lp.setFitInsetsTypes(0)
        lp.title = "EdgeBarChatBox"
        if (!moved) return
        w.attributes = lp
    }

    /** Starts the keyboard-measuring window described in [imeProbe]. */
    private fun addImeProbe() {
        if (imeProbe != null) return
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            alpha = 0f
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) setFitInsetsTypes(0)
            title = "EdgeBarChatBoxIme"
        }
        val probe = View(context)
        ViewCompat.setOnApplyWindowInsetsListener(probe) { _, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            if (ime != imeBottom) {
                imeBottom = ime
                place()
            }
            insets
        }
        imeProbe = probe // Retain ownership even if addView only partly succeeds.
        if (!runCatching { wm.addView(probe, lp) }.isSuccess) {
            Log.w(TAG, "ime probe add failed")
            removeImeProbe()
        }
    }

    private fun removeImeProbe() {
        val released = releaseOverlayResource(
            resource = imeProbe,
            quiesce = { probe ->
                ViewCompat.setOnApplyWindowInsetsListener(probe, null)
                probe.visibility = View.GONE
            },
            remove = { probe ->
                try {
                    wm.removeViewImmediate(probe)
                } catch (e: IllegalArgumentException) {
                    if (probe.isAttachedToWindow || probe.parent != null) throw e
                }
            },
            onFailure = {
                FunctionalDiagnostics.failure("edgebar.ime.remove_failed")
                Log.w(TAG, "ime probe remove failed (reference retained)", it)
            },
        )
        if (released) imeProbe = null
    }

    private fun collapseKind(): IconView.Kind = when (anchor?.edge) {
        EdgeBarLook.Edge.RIGHT -> IconView.Kind.CHEVRON_RIGHT
        EdgeBarLook.Edge.LEFT -> IconView.Kind.CHEVRON_LEFT
        else -> IconView.Kind.CHEVRON_UP
    }

    private fun imm(): InputMethodManager =
        context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private fun iconButton(kind: IconView.Kind, label: Int, filled: Boolean, onClick: () -> Unit): View =
        FrameLayout(context).apply {
            if (filled) background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.control)
            }
            contentDescription = context.getString(label)
            isClickable = true
            isFocusable = true
            val iconColor = if (filled) palette.controlIcon else palette.subtitle
            addView(IconView(context, kind, iconColor), FrameLayout.LayoutParams(dp(14), dp(14), Gravity.CENTER))
            setOnClickListener { onClick() }
        }

    private fun appIconView(): ImageView = ImageView(context).apply {
        val icon = runCatching { context.packageManager.getApplicationIcon(context.packageName) }.getOrNull()
        if (icon != null) setImageDrawable(icon) else setImageDrawable(ColorDrawable(palette.accent))
        scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setOval(0, 0, view.width, view.height)
            }
        }
        clipToOutline = true
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun rounded(color: Int, radius: Float) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = radius
        setColor(color)
    }

    /** Small stroked icons: plus, open (↗), chevrons, send arrow, lock, check, cross. */
    private class IconView(context: Context, private var kind: Kind, color: Int) : View(context) {
        enum class Kind { PLUS, OPEN, CHEVRON_UP, CHEVRON_LEFT, CHEVRON_RIGHT, SEND, LOCK, CHECK, CROSS }

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = 2.2f * context.resources.displayMetrics.density
        }
        private val path = Path()

        init {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun setIconColor(newColor: Int) {
            paint.color = newColor
            invalidate()
        }

        fun setKind(newKind: Kind) {
            kind = newKind
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            path.reset()
            when (kind) {
                Kind.PLUS -> {
                    path.moveTo(w / 2, h * 0.12f); path.lineTo(w / 2, h * 0.88f)
                    path.moveTo(w * 0.12f, h / 2); path.lineTo(w * 0.88f, h / 2)
                }
                Kind.OPEN -> {
                    path.moveTo(w * 0.55f, h * 0.12f); path.lineTo(w * 0.88f, h * 0.12f); path.lineTo(w * 0.88f, h * 0.45f)
                    path.moveTo(w * 0.88f, h * 0.12f); path.lineTo(w * 0.45f, h * 0.55f)
                    path.moveTo(w * 0.75f, h * 0.6f); path.lineTo(w * 0.75f, h * 0.88f); path.lineTo(w * 0.12f, h * 0.88f)
                    path.lineTo(w * 0.12f, h * 0.25f); path.lineTo(w * 0.4f, h * 0.25f)
                }
                Kind.CHEVRON_UP -> {
                    path.moveTo(w * 0.2f, h * 0.65f); path.lineTo(w / 2, h * 0.35f); path.lineTo(w * 0.8f, h * 0.65f)
                }
                Kind.CHEVRON_RIGHT -> {
                    path.moveTo(w * 0.35f, h * 0.2f); path.lineTo(w * 0.65f, h / 2); path.lineTo(w * 0.35f, h * 0.8f)
                }
                Kind.CHEVRON_LEFT -> {
                    path.moveTo(w * 0.65f, h * 0.2f); path.lineTo(w * 0.35f, h / 2); path.lineTo(w * 0.65f, h * 0.8f)
                }
                Kind.SEND -> {
                    path.moveTo(w / 2, h * 0.85f); path.lineTo(w / 2, h * 0.15f)
                    path.moveTo(w * 0.22f, h * 0.42f); path.lineTo(w / 2, h * 0.15f); path.lineTo(w * 0.78f, h * 0.42f)
                }
                Kind.LOCK -> {
                    path.moveTo(w * 0.3f, h * 0.45f)
                    path.lineTo(w * 0.3f, h * 0.28f)
                    val arcRect = RectF(w * 0.3f, h * 0.12f, w * 0.7f, h * 0.44f)
                    path.arcTo(arcRect, 180f, 180f, false)
                    path.lineTo(w * 0.7f, h * 0.45f)
                    path.moveTo(w * 0.22f, h * 0.45f)
                    path.lineTo(w * 0.78f, h * 0.45f)
                    path.lineTo(w * 0.78f, h * 0.85f)
                    path.lineTo(w * 0.22f, h * 0.85f)
                    path.close()
                }
                Kind.CHECK -> {
                    path.moveTo(w * 0.18f, h * 0.52f)
                    path.lineTo(w * 0.42f, h * 0.76f)
                    path.lineTo(w * 0.82f, h * 0.26f)
                }
                Kind.CROSS -> {
                    path.moveTo(w * 0.25f, h * 0.25f); path.lineTo(w * 0.75f, h * 0.75f)
                    path.moveTo(w * 0.75f, h * 0.25f); path.lineTo(w * 0.25f, h * 0.75f)
                }
            }
            canvas.drawPath(path, paint)
        }
    }

    /**
     * Fallback (no blur) background: a rounded card with a thin rim and a small triangular
     * pointer toward the bar. The window is [inset] px larger than the card on the bar's side
     * ([anchorSide]); the pointer is drawn there at [pointerAt] (along that side), unless
     * [side] is NONE (keyboard up), in which case that strip stays empty.
     */
    private class PointerCardBackground(
        color: Int,
        rimColor: Int,
        private val rimWidth: Float,
        private val radius: Float,
        private val pointerSize: Float,
    ) : Drawable() {
        enum class Side { NONE, TOP, LEFT, RIGHT }

        var side: Side = Side.NONE
            set(value) { field = value; invalidateSelf() }
        var anchorSide: Side = Side.NONE
            set(value) { field = value; invalidateSelf() }
        var pointerAt: Float = 0f
            set(value) { field = value; invalidateSelf() }
        var inset: Float = 0f
            set(value) { field = value; invalidateSelf() }

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.FILL }
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = rimColor
            style = Paint.Style.STROKE
            strokeWidth = rimWidth
        }
        private val body = RectF()
        private val path = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            body.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            when (anchorSide) {
                Side.TOP -> body.top += inset
                Side.LEFT -> body.left += inset
                Side.RIGHT -> body.right -= inset
                Side.NONE -> Unit
            }
            path.reset()
            path.addRoundRect(body, radius, radius, Path.Direction.CW)
            val half = pointerSize
            if (side != Side.NONE && inset > 0f) {
                val tri = Path()
                when (side) {
                    Side.TOP -> {
                        val c = pointerAt.coerceIn(body.left + radius + half, body.right - radius - half)
                        tri.moveTo(c - half, body.top + 1f); tri.lineTo(c, body.top - inset); tri.lineTo(c + half, body.top + 1f)
                    }
                    Side.LEFT -> {
                        val c = pointerAt.coerceIn(body.top + radius + half, body.bottom - radius - half)
                        tri.moveTo(body.left + 1f, c - half); tri.lineTo(body.left - inset, c); tri.lineTo(body.left + 1f, c + half)
                    }
                    Side.RIGHT -> {
                        val c = pointerAt.coerceIn(body.top + radius + half, body.bottom - radius - half)
                        tri.moveTo(body.right - 1f, c - half); tri.lineTo(body.right + inset, c); tri.lineTo(body.right - 1f, c + half)
                    }
                    Side.NONE -> Unit
                }
                tri.close()
                path.op(tri, Path.Op.UNION)
            }
            canvas.drawPath(path, fill)
            canvas.drawPath(path, rim)
        }

        override fun getOutline(outline: Outline) {
            outline.setRoundRect(
                body.left.toInt(), body.top.toInt(), body.right.toInt(), body.bottom.toInt(), radius,
            )
        }

        override fun setAlpha(alpha: Int) {
            fill.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fill.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private companion object {
        const val TAG = "EdgeBarChatBox"
        const val TICK_MS = 1000L
        const val KIND_USER = 1
        const val KIND_AI = 2
        const val KIND_TOOL = 3
        const val KIND_REQUEST_SECRET = 4
        const val INTERACTIVE_CANCEL_REASON = "User cancelled"
        const val MARGIN_DP = 10f
        const val GAP_DP = 4f
        const val PADDING_DP = 14f
        const val POINTER_DP = 8f
        const val CORNER_DP = 24f
        const val BLUR_DP = 30f
        const val WIDTH_FRACTION = 0.88f
        const val HEIGHT_FRACTION = 0.55f
    }
}
