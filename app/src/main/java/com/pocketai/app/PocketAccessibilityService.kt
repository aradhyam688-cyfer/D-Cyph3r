package com.pocketai.app

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.view.Display
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class PocketAccessibilityService : AccessibilityService() {

    private val nodeMap = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, AccessibilityNodeInfo>>()
    private var overlayView: View? = null
    @Volatile var lastExternalScreenText: String = ""
        private set
    @Volatile var lastExternalPackage: String = ""
        private set
    private var lastCacheTime = 0L

    private fun startForegroundCompat() {
        runCatching {
            val chId = "dcypher_acc"
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm.getNotificationChannel(chId) == null) {
                nm.createNotificationChannel(android.app.NotificationChannel(chId, "D-Cyph3r Accessibility", android.app.NotificationManager.IMPORTANCE_MIN))
            }
            val n = android.app.Notification.Builder(this, chId)
                .setContentTitle("D-Cyph3r Active")
                .setContentText("Accessibility automation ready")
                .setSmallIcon(android.R.drawable.ic_menu_compass)
                .setOngoing(true)
                .build()
            if (Build.VERSION.SDK_INT >= 34) startForeground(101, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            else startForeground(101, n)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        startForegroundCompat()
    }

    @Volatile var lastScreenEventMs: Long = 0L

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        lastScreenEventMs = System.currentTimeMillis()
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == "com.pocketai.app" || pkg == "com.android.systemui") return
        lastExternalPackage = pkg
        val now = System.currentTimeMillis()
        if (now - lastCacheTime > 3000L) {
            lastCacheTime = now
            kotlin.concurrent.thread(isDaemon = true) {
                runCatching {
                    val txt = readFullScreenText(1400)
                    if (txt.length > 30) lastExternalScreenText = txt
                }
            }
        }
    }

    private var floatOverlayView: View? = null
    private var lastFloatQuery: String = ""
    private var lastFloatAnswer: String = ""

    fun setFloatingOverlayEnabled(enabled: Boolean) {
        Handler(Looper.getMainLooper()).post {
            runCatching { floatOverlayView?.let { (getSystemService(Context.WINDOW_SERVICE) as WindowManager).removeView(it) }; floatOverlayView = null }
            if (!enabled) return@post
            val uiSp = getSharedPreferences("pocketai_ui", Context.MODE_PRIVATE)
            val accent = uiSp.getLong("hudC1", getSharedPreferences("pocketai_cloud", Context.MODE_PRIVATE).getLong("themeAccent", 0xFFA855F7L)).toInt()
            val secHex = uiSp.getLong("hudC2", uiSp.getLong("secHex", 0xFFEC4899L)).toInt()
            val glassA = (uiSp.getFloat("hudAlpha", 0.95f).coerceIn(0.75f, 0.98f) * 255).toInt()
            val hudGlow = uiSp.getFloat("hudGlow", 0.65f).coerceIn(0f, 1f)
            val hudBorderA = (uiSp.getFloat("hudBorder", 0.35f).coerceIn(0.10f, 0.85f) * 255).toInt()
            val cardFill = Color.argb(glassA, 16, 15, 22)
            val innerFill = Color.argb((glassA * 0.72f).toInt(), 10, 9, 15)
            val pillFill = Color.parseColor("#201D2A")
            val topBorder = Color.parseColor("#32FFFFFF")
            val mutedTxt = Color.parseColor("#A6A1B2")
            val primaryTxt = Color.parseColor("#F5F3FA")
            val dp = resources.displayMetrics.density

            fun glassBg(fill: Int, stroke: Int, r: Float, sw: Int = 2) = android.graphics.drawable.GradientDrawable().apply {
                setColor(fill); cornerRadius = r; setStroke(sw, stroke)
            }
            fun gradBg(c1: Int, c2: Int, r: Float) = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(c1, c2)
            ).apply { cornerRadius = r }
            fun hudPanelBg(r: Float) = object : android.graphics.drawable.Drawable() {
                private val bgP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = cardFill }
                private val hazeP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                private val strokeP = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    style = android.graphics.Paint.Style.STROKE; strokeWidth = 1.3f * dp
                }
                override fun draw(canvas: android.graphics.Canvas) {
                    val b = android.graphics.RectF(bounds)
                    val path = android.graphics.Path().apply { addRoundRect(b, r, r, android.graphics.Path.Direction.CW) }
                    canvas.save(); canvas.clipPath(path)
                    canvas.drawRect(b, bgP)
                    hazeP.shader = android.graphics.RadialGradient(b.centerX(), b.bottom - 10f * dp, b.width() * 0.72f,
                        intArrayOf(Color.argb((185 * hudGlow).toInt(), 255, 255, 255), Color.argb((160 * hudGlow).toInt(), Color.red(accent), Color.green(accent), Color.blue(accent)), Color.TRANSPARENT),
                        floatArrayOf(0f, 0.42f, 1f), android.graphics.Shader.TileMode.CLAMP)
                    canvas.drawRect(b, hazeP)
                    canvas.restore()
                    strokeP.shader = android.graphics.LinearGradient(0f, b.top, 0f, b.bottom,
                        Color.argb(hudBorderA, 255, 255, 255), Color.argb((hudBorderA * 1.4f).toInt().coerceAtMost(230), Color.red(accent), Color.green(accent), Color.blue(accent)),
                        android.graphics.Shader.TileMode.CLAMP)
                    val inset = 1f * dp
                    canvas.drawRoundRect(android.graphics.RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset), r, r, strokeP)
                }
                override fun setAlpha(a: Int) {}
                override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
                @Deprecated("Deprecated") override fun getOpacity() = PixelFormat.TRANSLUCENT
            }

            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.END; x = 22; y = 260 }

            var showPanelRef: (() -> Unit)? = null
            var lastHudQuery = ""
            var lastHudAnswer = ""
            fun makeDraggable(v: View, onTap: () -> Unit) {
                var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
                v.setOnTouchListener { _, ev ->
                    when (ev.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = ev.rawX; ty = ev.rawY; moved = false; true }
                        android.view.MotionEvent.ACTION_MOVE -> {
                            val dx = (ev.rawX - tx).toInt(); val dy = (ev.rawY - ty).toInt()
                            if (kotlin.math.abs(dx) > 10 || kotlin.math.abs(dy) > 10) moved = true
                            lp.x = sx - dx; lp.y = sy + dy
                            runCatching { wm.updateViewLayout(wrap, lp) }
                            true
                        }
                        android.view.MotionEvent.ACTION_UP -> { if (!moved) onTap(); true }
                        else -> false
                    }
                }
            }

            fun showPill() {
                wrap.removeAllViews()
                lp.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                lp.width = WindowManager.LayoutParams.WRAP_CONTENT
                val pill = TextView(this).apply {
                    text = "✦ D-Cyph3r"; setTextColor(primaryTxt); textSize = 13f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    background = glassBg(cardFill, topBorder, 28f * dp, (1.2f * dp).toInt())
                    setPadding((16 * dp).toInt(), (9 * dp).toInt(), (16 * dp).toInt(), (9 * dp).toInt())
                }
                makeDraggable(pill) { showPanelRef?.invoke() }
                wrap.addView(pill)
                runCatching { wm.updateViewLayout(wrap, lp) }
            }

            fun showPanel() {
                wrap.removeAllViews()
                lp.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
                lp.width = (resources.displayMetrics.widthPixels * 0.92f).toInt()
                val panel = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    background = hudPanelBg(22f * dp)
                    setPadding((14 * dp).toInt(), (12 * dp).toInt(), (14 * dp).toInt(), (14 * dp).toInt())
                }
                val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(2, 0, 2, (10 * dp).toInt()) }
                val spark = TextView(this).apply { text = "✦"; setTextColor(accent); textSize = 15f; setPadding(0, 0, (6 * dp).toInt(), 0) }
                val title = TextView(this).apply {
                    text = "D-Cyph3r HUD"; setTextColor(primaryTxt); textSize = 14.5f; setTypeface(null, android.graphics.Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val clrChip = TextView(this).apply {
                    text = "Clear"; setTextColor(mutedTxt); textSize = 11.5f; background = glassBg(pillFill, topBorder, 16f * dp, 2)
                    setPadding((11 * dp).toInt(), (5 * dp).toInt(), (11 * dp).toInt(), (5 * dp).toInt())
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, (6 * dp).toInt(), 0) }
                }
                val minChip = TextView(this).apply {
                    text = "Hide"; setTextColor(mutedTxt); textSize = 11.5f; background = glassBg(pillFill, topBorder, 16f * dp, 2)
                    setPadding((11 * dp).toInt(), (5 * dp).toInt(), (11 * dp).toInt(), (5 * dp).toInt())
                    setOnClickListener { showPill() }
                }
                header.addView(spark); header.addView(title); header.addView(clrChip); header.addView(minChip)

                val chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, (8 * dp).toInt()) }
                val cmdBar = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = glassBg(Color.parseColor("#CC14131D"), topBorder, 24f * dp, 2)
                    setPadding((14 * dp).toInt(), (4 * dp).toInt(), (5 * dp).toInt(), (4 * dp).toInt())
                }
                val input = android.widget.EditText(this).apply {
                    hint = "Ask about screen or /command..."; setTextColor(primaryTxt); setHintTextColor(mutedTxt); textSize = 13f
                    isSingleLine = true; background = null
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    if (lastHudQuery.isNotBlank()) setText(lastHudQuery)
                }
                val askBtn = TextView(this).apply {
                    text = "Ask"; setTextColor(Color.WHITE); textSize = 12.5f; setTypeface(null, android.graphics.Typeface.BOLD)
                    gravity = Gravity.CENTER; background = gradBg(accent, secHex, 20f * dp)
                    setPadding((16 * dp).toInt(), (7 * dp).toInt(), (16 * dp).toInt(), (7 * dp).toInt())
                }
                cmdBar.addView(input); cmdBar.addView(askBtn)

                val ansContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding((12 * dp).toInt(), (10 * dp).toInt(), (12 * dp).toInt(), (10 * dp).toInt()) }
                fun cleanHudMath(t: String): String {
                    var r = t.replace("$$", "").replace("$", "").replace("---", "")
                        .replace("### ", "").replace("## ", "").replace("#", "").replace("**", "")
                        .replace("\\left", "").replace("\\right", "").replace("\\{", "{").replace("\\}", "}")
                        .replace("\\tau", "τ").replace("\\omega", "ω").replace("\\theta", "θ")
                        .replace("\\pi", "π").replace("\\cdot", "·").replace("\\times", "×").replace("\\div", "÷")
                        .replace("\\in ", "∈ ").replace("\\infty", "∞").replace("\\ge", "≥").replace("\\le", "≤").replace("\\implies", "⇒")
                        .replace("^{2}", "²").replace("^{3}", "³").replace("^2", "²").replace("^3", "³")
                        .replace(Regex("\\text\\{([^}]*)\\}"), "$1").replace(Regex("\\sqrt\\{([^}]*)\\}"), "√($1)")
                    repeat(2) { r = r.replace(Regex("\\frac\\{([^}]*)\\}\\{([^}]*)\\}"), "($1)/($2)") }
                    return r.trim()
                }
                fun renderHudAnswer(raw: String) {
                    ansContainer.removeAllViews()
                    if (raw.isBlank()) {
                        ansContainer.addView(TextView(this).apply { text = "Tap Summarize, Reply, Extract, or ask anything."; setTextColor(mutedTxt); textSize = 13f })
                        return
                    }
                    val ms = Regex("```([a-zA-Z0-9_+.-]*)\\s*\\n([\\s\\S]*?)```").findAll(raw).toList()
                    var cur = 0
                    fun addProse(pTxt: String) { if (pTxt.isNotBlank()) ansContainer.addView(TextView(this).apply { text = cleanHudMath(pTxt); setTextColor(primaryTxt); textSize = 13f; setPadding(2, 2, 2, 6) }) }
                    for (m in ms) {
                        addProse(raw.substring(cur, m.range.first))
                        val lang = m.groupValues[1].ifBlank { "code" }; val code = m.groupValues[2].trimEnd()
                        val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = glassBg(Color.parseColor("#FF08070D"), topBorder, 14f * dp, 2); setPadding(14, 10, 14, 10) }
                        val hd = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                        hd.addView(TextView(this).apply { text = lang; setTextColor(accent); textSize = 11f; typeface = android.graphics.Typeface.MONOSPACE; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) })
                        hd.addView(TextView(this).apply {
                            text = "Copy"; setTextColor(primaryTxt); textSize = 11f; background = glassBg(pillFill, topBorder, 10f * dp, 1); setPadding(14, 4, 14, 4)
                            setOnClickListener { (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("D-Cyph3r Code", code)); android.widget.Toast.makeText(this@PocketAccessibilityService, "Code copied!", android.widget.Toast.LENGTH_SHORT).show() }
                        })
                        card.addView(hd); card.addView(android.widget.HorizontalScrollView(this).apply { addView(TextView(this@PocketAccessibilityService).apply { text = code; setTextColor(Color.parseColor("#E2E8F0")); textSize = 11.5f; typeface = android.graphics.Typeface.MONOSPACE; setPadding(0, 8, 0, 4) }) })
                        ansContainer.addView(card); cur = m.range.last + 1
                    }
                    addProse(raw.substring(cur))
                }
                renderHudAnswer(lastHudAnswer)
                val scroll = android.widget.ScrollView(this).apply {
                    background = glassBg(innerFill, Color.parseColor("#24FFFFFF"), 16f * dp, 2)
                    addView(ansContainer)
                    layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, (resources.displayMetrics.heightPixels * 0.25f).toInt())
                }
                clrChip.setOnClickListener { lastHudQuery = ""; lastHudAnswer = ""; input.setText(""); renderHudAnswer("") }
                fun runHudQuery(q: String) {
                    lastHudQuery = q
                    val cb = onFloatingQuery ?: run { renderHudAnswer("Open D-Cyph3r once to activate."); return }
                    wrap.visibility = View.GONE
                    Handler(Looper.getMainLooper()).postDelayed({
                        cb.invoke(q) { res -> Handler(Looper.getMainLooper()).post { wrap.visibility = View.VISIBLE; lastHudAnswer = res; renderHudAnswer(res) } }
                        Handler(Looper.getMainLooper()).postDelayed({ if (wrap.visibility != View.VISIBLE) { wrap.visibility = View.VISIBLE; renderHudAnswer("Thinking...") } }, 1800L)
                    }, 220L)
                }
                askBtn.setOnClickListener { runHudQuery(input.text.toString().trim().ifBlank { "summarise this screen" }) }

                listOf("≡ Summarize" to "summarise this screen", "↩ Reply" to "suggest 3 short replies to this chat", "⌕ Extract" to "extract key dates, links, numbers, and names from this screen").forEach { (lbl, qCmd) ->
                    chipRow.addView(TextView(this).apply {
                        text = android.text.SpannableString(lbl).apply { setSpan(android.text.style.ForegroundColorSpan(accent), 0, 1, 0) }
                        setTextColor(primaryTxt); textSize = 12f; isSingleLine = true; gravity = Gravity.CENTER
                        background = glassBg(pillFill, topBorder, 10f * dp, 2)
                        setPadding((8 * dp).toInt(), (7 * dp).toInt(), (8 * dp).toInt(), (7 * dp).toInt())
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), 0) }
                        setOnClickListener { runHudQuery(qCmd) }
                    })
                }

                val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, (8 * dp).toInt(), 0, (10 * dp).toInt()) }
                fun actionPill(lbl: String, onClick: () -> Unit) = TextView(this).apply {
                    text = lbl; setTextColor(primaryTxt); textSize = 12f; isSingleLine = true; gravity = Gravity.CENTER
                    background = glassBg(pillFill, topBorder, 10f * dp, 2)
                    layoutParams = LinearLayout.LayoutParams(0, (38 * dp).toInt(), 1f).apply { setMargins((3 * dp).toInt(), 0, (3 * dp).toInt(), 0) }
                    setOnClickListener { onClick() }
                }
                btnRow.addView(actionPill("⧉ Copy") {
                    (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("D-Cyph3r", lastHudAnswer))
                    android.widget.Toast.makeText(this@PocketAccessibilityService, "Copied!", android.widget.Toast.LENGTH_SHORT).show()
                })
                btnRow.addView(actionPill("⎘ Paste") {
                    if (lastHudAnswer.isBlank()) return@actionPill
                    showPill()
                    Handler(Looper.getMainLooper()).postDelayed({
                        val res = pasteIntoActiveField(lastHudAnswer)
                        android.widget.Toast.makeText(this@PocketAccessibilityService, res.take(40), android.widget.Toast.LENGTH_SHORT).show()
                    }, 280L)
                })
                btnRow.addView(actionPill("+ Project") {
                    if (lastHudAnswer.isBlank()) { android.widget.Toast.makeText(this@PocketAccessibilityService, "Ask a question first", android.widget.Toast.LENGTH_SHORT).show(); return@actionPill }
                    val cb = onSaveToProject ?: run { android.widget.Toast.makeText(this@PocketAccessibilityService, "Open D-Cyph3r once", android.widget.Toast.LENGTH_SHORT).show(); return@actionPill }
                    cb.invoke(lastHudQuery.ifBlank { "HUD Note" }, lastHudQuery.ifBlank { "Screen query" }, lastHudAnswer)
                    android.widget.Toast.makeText(this@PocketAccessibilityService, "Saved to New Project!", android.widget.Toast.LENGTH_SHORT).show()
                })

                panel.addView(header); panel.addView(chipRow); panel.addView(cmdBar); panel.addView(btnRow); panel.addView(scroll)
                wrap.addView(panel)
                runCatching { wm.updateViewLayout(wrap, lp) }
            }
            showPanelRef = { showPanel() }
            showPill()
            floatOverlayView = wrap
            runCatching { wm.addView(wrap, lp) }
        }
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        runCatching { setFloatingOverlayEnabled(false); stopForeground(STOP_FOREGROUND_REMOVE) }
        instance = null
        return super.onUnbind(intent)
    }


    fun showFloatingChoices(
        choices: List<UiElement>,
        onPick: (UiElement) -> Unit,
        onCancel: () -> Unit
    ) {
        Handler(Looper.getMainLooper()).post {
            removeFloatingChoices()
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.parseColor("#F0121019")); cornerRadius = 40f; setStroke(3, getSharedPreferences("pocketai_cloud", Context.MODE_PRIVATE).getLong("themeAccent", 0xFFA855F7L).toInt()) }
                setPadding(36, 28, 36, 28)
            }
            val title = TextView(this).apply {
                text = "D-Cyph3r: Pick one"
                setTextColor(Color.WHITE)
                textSize = 16f
                setPadding(0, 0, 0, 16)
            }
            box.addView(title)
            for (el in choices) {
                val btn = Button(this).apply { isAllCaps = false; setTextColor(Color.parseColor("#F5F3FA")); background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.parseColor("#1A1726")); cornerRadius = 28f; setStroke(2, Color.parseColor("#30FFFFFF")) }; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 6, 0, 6) }
                    text = el.displayLabel.take(45)
                    setOnClickListener {
                        removeFloatingChoices()
                        onPick(el)
                    }
                }
                box.addView(btn)
            }
            val cancelBtn = Button(this).apply {
                text = "Cancel"
                setOnClickListener {
                    removeFloatingChoices()
                    onCancel()
                }
            }
            box.addView(cancelBtn)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.CENTER
            }
            overlayView = box
            wm.addView(box, params)
        }
    }

    fun removeFloatingChoices() {
        val v = overlayView ?: return
        overlayView = null
        try {
            val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
            wm.removeView(v)
        } catch (_: Exception) {}
    }

    override fun onDestroy() {
        removeFloatingChoices()
        instance = null
        super.onDestroy()
    }

    private fun norm(s: String) = s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun collectText(node: AccessibilityNodeInfo, depth: Int = 0): String {
        if (node.isPassword || depth > 5) return ""
        val ownRaw = (node.text ?: node.contentDescription ?: "").toString().trim()
        val isAvatar = node.className?.toString()?.endsWith("ImageView") == true && ownRaw.lowercase().endsWith("picture")
        val own = if (isAvatar) "" else ownRaw
        if (own.isNotEmpty()) return own
        val parts = mutableListOf<String>()
        for (i in 0 until node.childCount) {
            node.getChild(i)?.let {
                val t = collectText(it, depth + 1)
                if (t.isNotEmpty()) parts.add(t)
            }
        }
        return parts.joinToString(" ").take(220)
    }


    fun readFullScreenText(maxChars: Int = 2500): String {
        val root = rootInActiveWindow ?: return ""
        val sb = StringBuilder()
        fun walk(node: AccessibilityNodeInfo) {
            if (sb.length >= maxChars || node.isPassword) return
            val t = (node.text ?: node.contentDescription ?: "").toString().trim()
            if (t.isNotEmpty() && !isNoiseOrLink(t)) {
                sb.append(t).append("\n")
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { walk(it) }
            }
        }
        walk(root)
        return sb.toString().trim().take(maxChars)
    }

    fun isOnAppHome(pkg: String? = null): Boolean {
        val obs = observeScreen(120)
        val p = pkg ?: obs.packageName
        val labels = obs.elements.map { it.displayLabel.lowercase() }
        val hasBackArrow = labels.any { it == "navigate up" || it == "back" }
        return when {
            p.contains("whatsapp") -> {
                val h = resources.displayMetrics.heightPixels; val hasBottomInput = obs.elements.any { it.isEditable && it.bounds.bottom > h * 0.45f }
                val hasTopSearch = obs.elements.any { it.isEditable && it.bounds.top < h * 0.25f }
                !hasBottomInput && !hasTopSearch && !hasBackArrow
            }
            p.contains("youtube") -> {
                val hasTabs = labels.any { it == "home" } && labels.any { it == "shorts" }
                hasTabs && !hasBackArrow
            }
            p.contains("chrome") || p.contains("googlequicksearchbox") -> {
                !hasBackArrow && obs.elements.any { it.isEditable || it.displayLabel.contains("search", ignoreCase = true) }
            }
            else -> !hasBackArrow
        }
    }

    fun goToAppHome(context: Context, targetApp: String = ""): String {
        val obs = observeScreen(45)
        val p = obs.packageName
        if (isOnAppHome(p)) return "Already on home screen ($p)"

        // 1. Try direct Home / Chats tab tap
        val tab = obs.elements.firstOrNull {
            val l = it.displayLabel.lowercase()
            it.isClickable && (l == "home" || l == "chats" || l == "home tab")
        }
        if (tab != null) {
            tap(tab.id)
            return "Tapped ${tab.displayLabel} tab"
        }

        // 2. Bounded Back loop
        for (i in 1..4) {
            pressBack()
            Thread.sleep(550L)
            val now = observeScreen(120)
            if (now.packageName != p) break
            if (isOnAppHome(now.packageName)) return "Returned to home screen after $i back(s)"
        }

        // 3. Relaunch if backed out completely
        val pkgToLaunch = if (targetApp.isNotBlank()) targetApp else p
        context.packageManager.getLaunchIntentForPackage(pkgToLaunch)?.let {
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            context.startActivity(it)
            return "Relaunched $pkgToLaunch home"
        }
        return "Could not return to home screen"
    }

    fun observeScreen(maxNodes: Int = 40): ScreenObservation {
        val root = rootInActiveWindow ?: return ScreenObservation("unavailable", elements = emptyList())
        nodeMap.clear()
        val list = mutableListOf<UiElement>()
        var nextId = 1
        val rect = Rect()

        fun walk(node: AccessibilityNodeInfo) {
            if (nextId > maxNodes) return
            if (node.isPassword) return
            val isInteractive = node.isClickable || node.isEditable
            if (isInteractive) {
                val label = collectText(node)
                if (label.isNotEmpty() || node.isEditable) {
                    val id = nextId++
                    nodeMap[id] = label to node
                    node.getBoundsInScreen(rect)
                    list.add(
                        UiElement(
                            id = id,
                            className = node.className?.toString()?.substringAfterLast('.') ?: "View",
                            text = (node.text ?: "").toString().trim().ifBlank { label },
                            contentDescription = (node.contentDescription ?: "").toString().trim(),
                            bounds = Rect(rect),
                            isClickable = node.isClickable,
                            isEditable = node.isEditable,
                            isScrollable = node.isScrollable
                        )
                    )
                    return
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { walk(it) }
            }
        }

        walk(root)
        return ScreenObservation(root.packageName?.toString() ?: "unknown", elements = list)
    }

    fun getCompressedScreen(maxNodes: Int = 35): String {
        val obs = observeScreen(maxNodes)
        return if (obs.packageName == "unavailable") "Screen: unavailable" else obs.toCompressedText()
    }

    private fun isNoiseOrLink(label: String): Boolean {
        val l = label.lowercase().trim()
        return l.contains("'s status") ||
            l.contains("new update") ||
            l == "status" || l == "updates" || l == "links" ||
            l.startsWith("http://") ||
            l.startsWith("https://") ||
            l.startsWith("www.")
    }


    fun findPdfDocuments(dateFilter: String = ""): List<UiElement> {
        val obs = observeScreen(140)
        val w = resources.displayMetrics.widthPixels
        val range = findDateDividerBounds(w, dateFilter)
        if (dateFilter.isNotBlank() && range == null) return emptyList()
        return obs.elements.filter { el ->
            val l = el.displayLabel.lowercase()
            val leftM = el.bounds.left; val rightM = w - el.bounds.right
            val isWideCard = el.bounds.width() > w * 0.30
            val isIncoming = leftM < w * 0.30 && rightM > leftM + 8
            !el.isEditable && isWideCard && isIncoming &&
                !l.contains("forward") &&
                (l.contains(".pdf") || Regex("""(?i)\b(?:kb|mb|pages?)\s*•\s*pdf\b""").containsMatchIn(l)) && (range == null || (el.bounds.top >= range.first && el.bounds.bottom <= range.second))
        }.sortedByDescending { it.bounds.bottom }
    }
    private fun findPdfDocumentsLegacyUnused(): List<UiElement> {
        val obs = observeScreen(maxNodes = 50)
        val nonPdf = Regex("""(?i)\.(?:jpg|jpeg|png|webp|mp4|mkv|mp3|ogg|opus|doc|docx|xlsx|zip)\b""")
        val timeRegex = Regex("""\b(\d{1,2}):(\d{2})\s*(am|pm)?\b""", RegexOption.IGNORE_CASE)

        fun timeScore(label: String): Int {
            val m = timeRegex.find(label) ?: return -1
            var h = m.groupValues[1].toIntOrNull() ?: return -1
            val min = m.groupValues[2].toIntOrNull() ?: return -1
            val ampm = m.groupValues[3].lowercase()
            if (ampm == "pm" && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
            return h * 60 + min
        }

        return obs.elements
            .filter { el ->
                val l = el.displayLabel
                el.isClickable && !el.isEditable &&
                    !isNoiseOrLink(l) &&
                    !nonPdf.containsMatchIn(l) &&
                    (l.contains(".pdf", ignoreCase = true) || Regex("""(?i)\bpdf\b""").containsMatchIn(l))
            }
            .sortedWith(
                compareByDescending<UiElement> { it.bounds.bottom }
                    .thenByDescending { timeScore(it.displayLabel) }
            )
    }

    fun checkFileStatusMessage(): String? {
        val obs = observeScreen(maxNodes = 35)
        for (el in obs.elements) {
            val l = el.displayLabel.lowercase()
            when {
                l == "download" || l.startsWith("download ") -> return "DOWNLOAD:${el.id}"
                l.contains("doesn't exist") || l.contains("not found") || l.contains("unavailable") || l.contains("can't open") -> {
                    return "UNAVAILABLE:${el.displayLabel}"
                }
            }
        }
        return null
    }

    fun findMatchingElements(target: String, skipEditable: Boolean = true): List<UiElement> {
        val obs = observeScreen()
        val tNorm = norm(target)
        val pool = (if (skipEditable) obs.elements.filter { !it.isEditable } else obs.elements).filter { !isNoiseOrLink(it.displayLabel) }
        val direct = pool.filter { norm(it.displayLabel).contains(tNorm) }
        if (direct.isNotEmpty()) return direct.distinctBy { norm(it.displayLabel) }.take(4)

        val tokens = target.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        if (tokens.isEmpty()) return emptyList()
        return pool.mapNotNull { el ->
            val l = el.displayLabel.lowercase()
            val score = tokens.count { l.contains(it) }
            if (score > 0) el to score else null
        }.sortedByDescending { it.second }.map { it.first }.distinctBy { norm(it.displayLabel) }.take(4)
    }

    private fun clickNodeOrGesture(node: AccessibilityNodeInfo): Boolean {
        runCatching { node.refresh() }; if (node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
        var cur = node.parent
        repeat(4) {
            if (cur != null) {
                if (cur!!.isClickable && cur!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                cur = cur!!.parent
            }
        }
        val r = android.graphics.Rect()
        node.getBoundsInScreen(r)
        if (r.isEmpty) return false
        val path = Path().apply { moveTo(r.centerX().toFloat(), r.centerY().toFloat()) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 50L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    fun tap(id: Int): String {
        val entry = nodeMap[id] ?: return "Error: element [$id] not found"
        val ok = clickNodeOrGesture(entry.second)
        return if (ok) "Tapped [$id] \"${entry.first}\"" else "Failed to tap [$id]"
    }

    fun findAndTapByText(target: String, skipEditable: Boolean = false, excludeText: String = ""): String? {
        val tNorm = norm(target)
        val exNorm = norm(excludeText)
        val pool = (if (skipEditable) nodeMap.entries.filter { runCatching { !it.value.second.isEditable }.getOrDefault(false) } else nodeMap.entries)
            .filter { !isNoiseOrLink(it.value.first) }
            .filter { exNorm.isEmpty() || norm(it.value.first) != exNorm }
        val exact = pool.firstOrNull { norm(it.value.first).contains(tNorm) }
        val tokens = target.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
        val chosen = exact ?: if (tokens.isNotEmpty()) {
            pool
                .map { entry ->
                    val labelLower = entry.value.first.lowercase()
                    val score = tokens.count { labelLower.contains(it) }
                    entry to score
                }
                .filter { it.second > 0 }
                .maxByOrNull { it.second }
                ?.first
        } else null
        val match = chosen ?: return null
        val ok = clickNodeOrGesture(match.value.second)
        return if (ok) "Tapped [${match.key}] \"${match.value.first.take(40)}\"" else "Failed to tap \"${match.value.first.take(40)}\""
    }

    fun tapOrdinal(oneBasedIndex: Int, seen: MutableSet<String>? = null): String? {
        val rect = Rect()
        val dm = resources.displayMetrics
        val minW = (dm.widthPixels * 0.70f).toInt()
        val cards = mutableListOf<Triple<String, AccessibilityNodeInfo, String>>()
        val localDedup = HashSet<String>()
        for ((_, pair) in nodeMap) {
            val (label, node) = pair
            node.getBoundsInScreen(rect)
            if (!node.isEditable && label.length >= 15 && rect.height() >= 140 && rect.width() >= minW && rect.top >= 320) {
                val key = label.take(28).lowercase().trim()
                if (localDedup.add(key)) cards.add(Triple(label, node, key))
            }
        }
        val targetEntry = if (seen != null) {
            cards.forEach { seen.add(it.third) }
            if (seen.size < oneBasedIndex) return null
            val targetKey = seen.elementAt(oneBasedIndex - 1)
            cards.firstOrNull { it.third == targetKey } ?: return null
        } else cards.getOrNull(oneBasedIndex - 1) ?: return null
        val ok = targetEntry.second.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        val preview = targetEntry.first.take(35)
        return if (ok) "Tapped #$oneBasedIndex \"$preview\"" else "Failed to tap #$oneBasedIndex"
    }



    fun isShortsAd(): Boolean {
        val root = rootInActiveWindow ?: return false
        var found = false
        val adRegex = Regex("""(?i)^(?:sponsored|ad|skip ads?)(?:\b.*)?$""")
        fun walk(node: AccessibilityNodeInfo) {
            if (found) return
            val t = (node.text ?: "").toString().trim()
            val d = (node.contentDescription ?: "").toString().trim()
            if ((t.isNotEmpty() && adRegex.matches(t)) || (d.isNotEmpty() && adRegex.matches(d))) {
                found = true
                return
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { walk(it) }
            }
        }
        walk(root)
        return found
    }

    fun getShortsProgress(): Float? {
        val root = rootInActiveWindow ?: return null
        var progress: Float? = null
        val timePair = Regex("""(\d+):(\d{2})\s*(?:/|of)\s*(\d+):(\d{2})""")
        fun walk(node: AccessibilityNodeInfo) {
            if (progress != null) return
            val range = node.rangeInfo
            if (range != null && range.max > range.min) {
                progress = ((range.current - range.min) / (range.max - range.min)).coerceIn(0f, 1f)
                return
            }
            val txt = "${node.text ?: ""} ${node.contentDescription ?: ""}"
            val m = timePair.find(txt)
            if (m != null) {
                val cur = m.groupValues[1].toFloat() * 60f + m.groupValues[2].toFloat()
                val tot = m.groupValues[3].toFloat() * 60f + m.groupValues[4].toFloat()
                if (tot > 0f) {
                    progress = (cur / tot).coerceIn(0f, 1f)
                    return
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { walk(it) }
            }
        }
        walk(root)
        return progress
    }


    suspend fun getShortsBarProgress(): Float? {
        getShortsProgress()?.let { return it }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return suspendCancellableCoroutine { cont ->
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    var ratio: Float? = null
                    try {
                        val hw = Bitmap.wrapHardwareBuffer(result.hardwareBuffer, result.colorSpace)
                        val bmp = hw?.copy(Bitmap.Config.ARGB_8888, false)
                        hw?.recycle()
                        if (bmp != null) {
                            val w = bmp.width
                            val h = bmp.height
                            val yStart = (h * 0.88f).toInt()
                            val yEnd = (h * 0.94f).toInt()
                            for (y in yStart..yEnd step 2) {
                                // Check if row starts bright (white or YT red) at x=10..30
                                var startBright = 0
                                for (x in 8..32 step 4) {
                                    val c = bmp.getPixel(x, y)
                                    val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                                    if ((r > 190 && g > 190 && b > 190) || (r > 190 && g < 80 && b < 80)) startBright++
                                }
                                if (startBright >= 4) {
                                    var lastX = 0
                                    for (x in 0 until w step 6) {
                                        val c = bmp.getPixel(x, y)
                                        val r = Color.red(c); val g = Color.green(c); val b = Color.blue(c)
                                        if ((r > 190 && g > 190 && b > 190) || (r > 190 && g < 80 && b < 80)) {
                                            lastX = x
                                        } else if (x > lastX + 36) {
                                            break
                                        }
                                    }
                                    if (lastX > 20) {
                                        ratio = (lastX.toFloat() / w.toFloat()).coerceIn(0f, 1f)
                                        break
                                    }
                                }
                            }
                            bmp.recycle()
                        }
                    } catch (_: Exception) {
                    } finally {
                        result.hardwareBuffer.close()
                    }
                    if (cont.isActive) cont.resume(ratio)
                }

                override fun onFailure(errorCode: Int) {
                    if (cont.isActive) cont.resume(null)
                }
            })
        }
    }


    fun typeIntoBottomInput(text: String): String? {
        val root = rootInActiveWindow ?: return null
        val editables = mutableListOf<Pair<Int, AccessibilityNodeInfo>>()
        val rect = Rect()
        fun walk(node: AccessibilityNodeInfo) {
            if (node.isEditable && !node.isPassword) {
                node.getBoundsInScreen(rect)
                editables.add(rect.bottom to node)
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { walk(it) }
            }
        }
        walk(root)
        val target = editables.maxByOrNull { it.first }?.second ?: return null
        target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val ok = target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        return if (ok) "Typed \"$text\" into chat" else null
    }


    fun findTopEditableId(): Int? {
        val obs = observeScreen(35)
        val h = resources.displayMetrics.heightPixels; return obs.elements.firstOrNull { it.isEditable && it.bounds.bottom < h * 0.42f }?.id
    }

    fun tapBottomNavTab(label: String): String? {
        val obs = observeScreen(45)
        val t = label.lowercase()
        val tab = obs.elements.firstOrNull {
            it.isClickable && it.bounds.bottom > resources.displayMetrics.heightPixels * 0.72f && it.displayLabel.lowercase() == t
        }
        return if (tab != null) tap(tab.id) else null
    }

    private fun findDateDividerBounds(widthPx: Int, dateFilter: String): Pair<Int, Int>? {
        if (dateFilter.isBlank()) return null
        val target = dateFilter.lowercase().trim()
        val days = listOf("sunday","monday","tuesday","wednesday","thursday","friday","saturday")
        val cal = java.util.Calendar.getInstance()
        val altTarget = when (target) {
            "yesterday" -> { cal.add(java.util.Calendar.DAY_OF_YEAR, -1); java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH).format(cal.time).lowercase() }
            in days -> {
                val want = days.indexOf(target) + 1
                var diff = (cal.get(java.util.Calendar.DAY_OF_WEEK) - want + 7) % 7
                if (diff == 0) diff = 7
                cal.add(java.util.Calendar.DAY_OF_YEAR, -diff)
                java.text.SimpleDateFormat("d MMMM", java.util.Locale.ENGLISH).format(cal.time).lowercase()
            }
            else -> ""
        }
        val divRe = Regex("""(?i)^(?:today|yesterday|monday|tuesday|wednesday|thursday|friday|saturday|sunday|\d{1,2}\s+[a-z]{3,9}(?:\s+\d{2,4})?|\d{1,2}/\d{1,2}/\d{2,4})$""")
        val found = mutableListOf<Pair<String, android.graphics.Rect>>()
        fun walk(n: android.view.accessibility.AccessibilityNodeInfo?) {
            if (n == null) return
            val t = n.text?.toString()?.trim().orEmpty()
            val r = android.graphics.Rect(); n.getBoundsInScreen(r)
            if (t.isNotEmpty() && !n.isEditable && r.left > widthPx * 0.2 && r.right < widthPx * 0.8 && divRe.matches(t)) found.add(t.lowercase() to r)
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(rootInActiveWindow)
        val dividers = found.distinctBy { it.first to it.second.top }.sortedBy { it.second.top }
        val idx = dividers.indexOfFirst { it.first.contains(target) || (altTarget.isNotBlank() && it.first.contains(altTarget)) }
        if (idx < 0) {
            if (target == "yesterday") { val tIdx = dividers.indexOfFirst { it.first == "today" }; if (tIdx >= 0) return 0 to dividers[tIdx].second.top }
            return null
        }
        return dividers[idx].second.bottom to (dividers.getOrNull(idx + 1)?.second?.top ?: Int.MAX_VALUE)
    }

    fun searchInChat(keyword: String): Boolean {
        val more = observeScreen(60).elements.firstOrNull {
            it.displayLabel.contains("More options", true) || it.displayLabel.contains("Search", true)
        } ?: return false
        tap(more.id); Thread.sleep(500L)
        if (!more.displayLabel.contains("Search", true)) {
            val sr = observeScreen(60).elements.firstOrNull { it.displayLabel.equals("Search", true) } ?: return false
            tap(sr.id); Thread.sleep(500L)
        }
        val box = observeScreen(60).elements.firstOrNull { it.isEditable } ?: return false
        typeText(box.id, keyword); return true
    }

    fun findLinksInChat(dateFilter: String = "", keywordFilter: String = ""): List<UiElement> {
        val obs = observeScreen(150)
        val w = resources.displayMetrics.widthPixels
        val range = findDateDividerBounds(w, dateFilter)
        if (dateFilter.isNotBlank() && range == null) return emptyList()
        val urlRegex = Regex("""(?i)(?:https?://|www\.|youtube\.com|youtu\.be|instagram\.com|view on instagram|github\.com|facebook\.com|twitter\.com|x\.com|reddit\.com|spotify\.com|wa\.me/)""")
        val matches = obs.elements
            .filter { el ->
                val leftM = el.bounds.left; val rightM = w - el.bounds.right
                val isIncoming = leftM < w * 0.28 && rightM > leftM + 10 && !el.displayLabel.trimStart().startsWith("You ", true)
                !el.isEditable && isIncoming && urlRegex.containsMatchIn(el.displayLabel) &&
                    (range == null || (el.bounds.top >= range.first && el.bounds.bottom <= range.second))
            }
            .sortedByDescending { it.bounds.bottom }
        val kw = keywordFilter.trim().lowercase()
        return if (kw.isNotBlank()) matches.filter { it.displayLabel.lowercase().contains(kw) }.ifEmpty { matches } else matches
    }

    fun readIncomingMessages(dateFilter: String = "", senderFilter: String = ""): List<String> {
        val obs = observeScreen(140)
        val dm = resources.displayMetrics
        val w = dm.widthPixels
        val range = findDateDividerBounds(w, dateFilter)
        val timeRe = Regex("""^\d{1,2}:\d{2}(\s?[aApP][mM])?$""")
        val skipLabels = setOf("unread messages", "today", "yesterday", "delivered", "read", "sent", "forwarded")
        val incoming = obs.elements
            .filter { el ->
                val txt = el.displayLabel.trim()
                val leftMargin = el.bounds.left
                val rightMargin = w - el.bounds.right
                !el.isEditable && txt.length >= 2 &&
                    el.bounds.top > dm.heightPixels * 0.10f && el.bounds.bottom < dm.heightPixels * 0.88f &&
                    leftMargin < w * 0.22 && rightMargin > leftMargin + 24 &&
                    !timeRe.matches(txt) && txt.lowercase() !in skipLabels &&
                    (range == null || (el.bounds.top >= range.first && el.bounds.bottom <= range.second))
            }
            .sortedBy { it.bounds.top }

        val grouped = mutableListOf<String>()
        var i = 0
        while (i < incoming.size) {
            val cur = incoming[i]
            val next = incoming.getOrNull(i + 1)
            if (next != null && (next.bounds.top - cur.bounds.bottom) in 0..48 &&
                cur.displayLabel.length in 2..30 && !cur.displayLabel.contains(" ") ||
                (next != null && (next.bounds.top - cur.bounds.bottom) in 0..40 && cur.displayLabel.length <= 28 && next.displayLabel.length > cur.displayLabel.length)) {
                val combined = "${cur.displayLabel.trim()}: ${next.displayLabel.trim()}"
                grouped.add(combined)
                i += 2
            } else {
                grouped.add(cur.displayLabel.trim())
                i += 1
            }
        }
        val sf = senderFilter.trim().lowercase()
        return if (sf.isNotBlank()) grouped.filter { it.lowercase().contains(sf) }.ifEmpty { grouped } else grouped.distinct()
    }

    fun tapWhatsAppCallButton(): String {
        val obs = observeScreen(60)
        val w = resources.displayMetrics.widthPixels
        val btn = obs.elements.firstOrNull { el ->
            val l = el.displayLabel.lowercase()
            el.bounds.top < 350 && el.bounds.left > w * 0.50 &&
                (l.contains("voice call") || l == "call")
        } ?: return "WhatsApp call button not found"
        return tap(btn.id)
    }

    fun openOrClearSearchAndType(query: String): String? {
        findTopEditableId()?.let { return typeText(it, query, submit = true) }
        val obs = observeScreen(70)
        val w = resources.displayMetrics.widthPixels
        val trigger = obs.elements.firstOrNull {
            val l = it.displayLabel.lowercase()
            it.bounds.top < 420 && (l.contains("clear") || l == "search" || l.contains("search youtube") || l.contains("ask meta ai"))
        } ?: obs.elements.firstOrNull {
            !it.isEditable && it.bounds.top in 60..280 && it.bounds.left > 110 && it.bounds.right < w - 120 && it.displayLabel.isNotBlank()
        }
        if (trigger != null) {
            tap(trigger.id)
            Thread.sleep(450L)
            findTopEditableId()?.let { return typeText(it, query, submit = true) }
            val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) {
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, query) }
                if (focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
                    return "Searched \"$query\""
                }
            }
        }
        return null
    }

    private val ocrExec = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var lastShotMs = 0L

    fun captureScreenJpegBase64(): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val latch = java.util.concurrent.CountDownLatch(1)
        var b64: String? = null
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(sr: ScreenshotResult) {
                runCatching {
                    val raw = android.graphics.Bitmap.wrapHardwareBuffer(sr.hardwareBuffer, sr.colorSpace)?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    sr.hardwareBuffer.close()
                    if (raw != null) {
                        val sc = minOf(1f, 1280f / maxOf(raw.width, raw.height).coerceAtLeast(1))
                        val bmp = if (sc < 1f) android.graphics.Bitmap.createScaledBitmap(raw, (raw.width * sc).toInt().coerceAtLeast(1), (raw.height * sc).toInt().coerceAtLeast(1), true) else raw
                        val baos = java.io.ByteArrayOutputStream()
                        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, baos)
                        if (bmp !== raw) bmp.recycle(); raw.recycle()
                        b64 = android.util.Base64.encodeToString(baos.toByteArray(), android.util.Base64.NO_WRAP)
                    }
                }
                latch.countDown()
            }
            override fun onFailure(errorCode: Int) { latch.countDown() }
        })
        latch.await(6, java.util.concurrent.TimeUnit.SECONDS)
        return b64
    }


    fun waitForScreenSettle(maxMs: Long = 2200L) {
        val start = System.currentTimeMillis()
        val initial = lastScreenEventMs
        while (System.currentTimeMillis() - start < maxMs) {
            Thread.sleep(120L)
            val ev = lastScreenEventMs
            if (ev != initial && System.currentTimeMillis() - ev >= 260L) return
        }
    }

    fun longPressNormalized(nx: Float, ny: Float): Boolean {
        val dm = resources.displayMetrics
        val x = (nx.coerceIn(0.02f, 0.98f) * dm.widthPixels)
        val y = (ny.coerceIn(0.02f, 0.98f) * dm.heightPixels)
        val path = android.graphics.Path().apply { moveTo(x, y) }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, 650L)).build(), null, null)
    }

    fun swipeNormalized(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long = 320L): Boolean {
        val dm = resources.displayMetrics
        val path = android.graphics.Path().apply {
            moveTo(x1.coerceIn(0.02f, 0.98f) * dm.widthPixels, y1.coerceIn(0.02f, 0.98f) * dm.heightPixels)
            lineTo(x2.coerceIn(0.02f, 0.98f) * dm.widthPixels, y2.coerceIn(0.02f, 0.98f) * dm.heightPixels)
        }
        return dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs)).build(), null, null)
    }

    fun toggleQuickSetting(label: String): String {
        performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
        waitForScreenSettle(1100L)
        val hit = findAndTapByText(label, skipEditable = true)
        waitForScreenSettle(600L)
        pressBack()
        return hit ?: "Quick Setting '$label' not found"
    }

    fun pasteIntoActiveField(text: String): String {
        val id = findTopEditableId() ?: return "No editable input box found"
        return typeText(id, text, submit = false)
    }

    fun tapNormalized(nx: Float, ny: Float): Boolean {
        val dm = resources.displayMetrics
        val x = (nx.coerceIn(0.02f, 0.98f) * dm.widthPixels)
        val y = (ny.coerceIn(0.02f, 0.98f) * dm.heightPixels)
        val path = android.graphics.Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 60L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    fun captureScreenOcrBoxes(): List<OcrBox> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return emptyList()
        val latch = java.util.concurrent.CountDownLatch(1)
        var boxes = emptyList<OcrBox>()
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(sr: ScreenshotResult) {
                runCatching {
                    val bmp = android.graphics.Bitmap.wrapHardwareBuffer(sr.hardwareBuffer, sr.colorSpace)
                        ?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    sr.hardwareBuffer.close()
                    if (bmp != null) { boxes = OcrHelper.extractBoxes(bmp); bmp.recycle() }
                }
                latch.countDown()
            }
            override fun onFailure(errorCode: Int) { latch.countDown() }
        })
        latch.await(6, java.util.concurrent.TimeUnit.SECONDS)
        return boxes
    }

    fun captureScreenOcr(): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        val waitMs = 1150L - (System.currentTimeMillis() - lastShotMs)
        if (waitMs > 0) runCatching { Thread.sleep(waitMs) }
        val wasVis = floatOverlayView?.visibility == View.VISIBLE
        if (wasVis) {
            Handler(Looper.getMainLooper()).post { floatOverlayView?.visibility = View.GONE }
            runCatching { Thread.sleep(130L) }
        }
        val latch = java.util.concurrent.CountDownLatch(1)
        var text = ""
        lastShotMs = System.currentTimeMillis()
        takeScreenshot(android.view.Display.DEFAULT_DISPLAY, ocrExec, object : TakeScreenshotCallback {
            override fun onSuccess(sr: ScreenshotResult) {
                if (wasVis) Handler(Looper.getMainLooper()).post { floatOverlayView?.visibility = View.VISIBLE }
                runCatching {
                    val bmp = android.graphics.Bitmap.wrapHardwareBuffer(sr.hardwareBuffer, sr.colorSpace)
                        ?.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
                    sr.hardwareBuffer.close()
                    if (bmp != null) { text = OcrHelper.extractText(bmp); bmp.recycle() }
                }
                latch.countDown()
            }
            override fun onFailure(errorCode: Int) {
                if (wasVis) Handler(Looper.getMainLooper()).post { floatOverlayView?.visibility = View.VISIBLE }
                latch.countDown()
            }
        })
        latch.await(9, java.util.concurrent.TimeUnit.SECONDS)
        return text
    }

    fun tapTopEmailRow(): String? {
        val obs = observeScreen(80)
        val dm = resources.displayMetrics
        val row = obs.elements.firstOrNull { el ->
            !el.isEditable && el.bounds.top in 300..(dm.heightPixels / 2) &&
                el.bounds.width() > dm.widthPixels * 0.45 && el.displayLabel.length > 15 &&
                !el.displayLabel.lowercase().contains("search in mail")
        } ?: return null
        return tap(row.id)
    }

    fun readMultiPagePdfText(maxChars: Int = 2000): String {
        val pages = mutableListOf<String>()
        pages.add(readFullScreenText(1000))
        scroll("down")
        Thread.sleep(650L)
        pages.add(readFullScreenText(1000))
        return pages.flatMap { it.lines() }
            .map { it.trim() }
            .filter { it.length > 2 }
            .distinct()
            .joinToString("\n")
            .take(maxChars)
    }

    fun isInsideChat(): Boolean {
        val root = rootInActiveWindow ?: return false
        fun scan(n: AccessibilityNodeInfo): Boolean {
            if (n.isEditable) {
                val r = android.graphics.Rect(); n.getBoundsInScreen(r)
                if (r.bottom > resources.displayMetrics.heightPixels * 0.45f) return true
            }
            for (i in 0 until n.childCount) {
                val c = n.getChild(i) ?: continue
                if (scan(c)) return true
            }
            return false
        }
        return scan(root)
    }

    fun findEditableId(): Int? {
        return nodeMap.entries.firstOrNull { it.value.second.isEditable }?.key
    }

    fun scrollGentleUp(): String {
        val dm = resources.displayMetrics; val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
        val p = Path().apply { moveTo(w * 0.5f, h * 0.36f); lineTo(w * 0.5f, h * 0.68f) }
        val ok = dispatchGesture(GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0L, 340L)).build(), null, null)
        return if (ok) "Swiped up" else "Cannot scroll up"
    }

    fun scroll(direction: String): String {
        val dir = direction.lowercase().trim()
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val path = Path()
        when (dir) {
            "down" -> { path.moveTo(w * 0.5f, h * 0.72f); path.lineTo(w * 0.5f, h * 0.28f) }
            "up" -> { path.moveTo(w * 0.5f, h * 0.30f); path.lineTo(w * 0.5f, h * 0.74f) }
            "right" -> { path.moveTo(w * 0.80f, h * 0.5f); path.lineTo(w * 0.20f, h * 0.5f) }
            "left" -> { path.moveTo(w * 0.20f, h * 0.5f); path.lineTo(w * 0.80f, h * 0.5f) }
            else -> return "Cannot scroll $dir"
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 280L)
        val ok = dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        return if (ok) "Swiped $dir" else "Cannot scroll $dir"
    }


    fun pinchZoom(zoomIn: Boolean): String {
        val dm = resources.displayMetrics
        val w = dm.widthPixels.toFloat()
        val h = dm.heightPixels.toFloat()
        val p1 = Path()
        val p2 = Path()
        if (zoomIn) {
            p1.moveTo(w * 0.45f, h * 0.48f); p1.lineTo(w * 0.20f, h * 0.35f)
            p2.moveTo(w * 0.55f, h * 0.52f); p2.lineTo(w * 0.80f, h * 0.65f)
        } else {
            p1.moveTo(w * 0.20f, h * 0.35f); p1.lineTo(w * 0.45f, h * 0.48f)
            p2.moveTo(w * 0.80f, h * 0.65f); p2.lineTo(w * 0.55f, h * 0.52f)
        }
        val s1 = GestureDescription.StrokeDescription(p1, 0L, 300L)
        val s2 = GestureDescription.StrokeDescription(p2, 0L, 300L)
        val ok = dispatchGesture(GestureDescription.Builder().addStroke(s1).addStroke(s2).build(), null, null)
        return if (ok) (if (zoomIn) "Zoomed in" else "Zoomed out") else "Zoom gesture failed"
    }

    fun scrollDown(): String = scroll("down")

    fun typeText(id: Int, text: String, submit: Boolean = true): String {
        val entry = nodeMap[id] ?: return "Error: element [$id] not found"
        val node = entry.second
        node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        var targetNode = node
        var typed = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (!typed) {
            clickNodeOrGesture(node)
            Thread.sleep(350L)
            val root = rootInActiveWindow
            val focused = root?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
            if (focused != null && focused.isEditable) {
                targetNode = focused
                typed = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            }
        }
        if (!typed) {
            runCatching {
                (getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager)
                    .setPrimaryClip(android.content.ClipData.newPlainText("D-Cyph3r", text))
                targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                typed = targetNode.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            }
        }
        if (!typed) return "Failed to type into [$id]"

        if (submit && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val submitted = node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
            return if (submitted) "Typed \"$text\" and pressed Enter on [$id]"
            else "Typed \"$text\" into [$id] (IME enter unsupported)"
        }
        return "Typed \"$text\" into [$id]"
    }

    fun pressBack(): String {
        performGlobalAction(GLOBAL_ACTION_BACK)
        return "Pressed Back"
    }

    companion object {
        @Volatile var instance: PocketAccessibilityService? = null
            private set
        @Volatile var onSaveToProject: ((String, String, String) -> Unit)? = null
        var onFloatingQuery: ((String, (String) -> Unit) -> Unit)? = null
    }
}
