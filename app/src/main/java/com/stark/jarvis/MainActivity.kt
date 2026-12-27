package com.stark.jarvis

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.*
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*
import kotlin.concurrent.thread
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var statusText: TextView
    private lateinit var clockText: TextView
    private lateinit var batteryText: TextView
    private lateinit var ramText: TextView
    private lateinit var aiBadge: TextView
    private lateinit var accBadge: TextView
    private lateinit var chatContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var inputBox: EditText
    private lateinit var reactorView: ArcReactorView
    private lateinit var stopVoiceBtn: Button

    private val prefs by lazy { getSharedPreferences("stark_jarvis_v4_prefs", Context.MODE_PRIVATE) }
    private val uiHandler = Handler(Looper.getMainLooper())
    private val conversationHistory = JSONArray()
    private var isTorchOn = false
    private var isTtsReady = false
    private var isMuted = false

    private val telemetryRunnable = object : Runnable {
        override fun run() {
            updateTelemetry()
            uiHandler.postDelayed(this, 3000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                runOnUiThread {
                    reactorView.setMode(ArcReactorView.Mode.SPEAKING)
                    statusText.text = "● J.A.R.V.I.S. GAPIRMOQDA..."
                    stopVoiceBtn.visibility = View.VISIBLE
                }
            }

            override fun onDone(utteranceId: String?) {
                runOnUiThread {
                    reactorView.setMode(ArcReactorView.Mode.IDLE)
                    statusText.text = "● TIZIM TAYYOR • BUYRUQ KUTILMOQDA"
                    stopVoiceBtn.visibility = View.GONE
                }
            }

            override fun onError(utteranceId: String?) {
                runOnUiThread {
                    reactorView.setMode(ArcReactorView.Mode.IDLE)
                    stopVoiceBtn.visibility = View.GONE
                }
            }
        })

        buildStarkUI()
        loadSavedHistory()
        uiHandler.post(telemetryRunnable)

        if (intent?.getBooleanExtra("AUTO_LISTEN", false) == true) {
            uiHandler.postDelayed({ startVoiceInput() }, 400)
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("AUTO_LISTEN", false) == true) {
            startVoiceInput()
        }
    }

    private fun buildStarkUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(
                    Color.parseColor("#010308"),
                    Color.parseColor("#061224"),
                    Color.parseColor("#020712"),
                    Color.parseColor("#010308")
                )
            )
            setPadding(22, 34, 22, 18)
        }

        // === 1. TOP HUD HEADER ===
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(4, 0, 4, 8)
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 23f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor("#00E5FF"))
            letterSpacing = 0.16f
        }
        val subtitle = TextView(this).apply {
            text = "STARK-OS v4.0 • MARK LXXXV CORE"
            textSize = 9f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#4FC3F7"))
            letterSpacing = 0.10f
        }
        titleCol.addView(title)
        titleCol.addView(subtitle)

        val islandBtn = makeHudChip("ISLAND", "#00E5FF") { toggleStarkIsland() }
        val clearBtn = makeHudChip("🗑", "#FF6B6B") { confirmClearChat() }
        val settingsBtn = makeHudChip("⚙", "#FFD700") { showSettingsDialog() }

        header.addView(titleCol)
        header.addView(islandBtn)
        header.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(8, 1) })
        header.addView(clearBtn)
        header.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(8, 1) })
        header.addView(settingsBtn)
        root.addView(header)

        // === 2. LIVE TELEMETRY HUD BAR ===
        val telemetryBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(18, 10, 18, 10)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#091526"))
                cornerRadius = 18f
                setStroke(1, Color.parseColor("#183A5A"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 4, 0, 8) }
        }

        val row1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        clockText = makeTelemetryText("CLK --:--", "#00E5FF", Gravity.START)
        batteryText = makeTelemetryText("PWR --%", "#7CFF9B", Gravity.CENTER)
        ramText = makeTelemetryText("RAM --/--", "#38BDF8", Gravity.END)
        row1.addView(clockText)
        row1.addView(batteryText)
        row1.addView(ramText)

        val row2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 6, 0, 0)
        }
        aiBadge = makeTelemetryText("AI: CHECKING", "#FFD700", Gravity.START)
        accBadge = makeTelemetryText("VISION: OFF", "#FF6B6B", Gravity.END)
        row2.addView(aiBadge)
        row2.addView(accBadge)

        telemetryBox.addView(row1)
        telemetryBox.addView(row2)
        root.addView(telemetryBox)

        // === 3. 5-LAYER HOLOGRAPHIC ARC REACTOR ===
        val reactorSize = (resources.displayMetrics.widthPixels * 0.50f).toInt().coerceIn(280, 480)
        reactorView = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(reactorSize, reactorSize).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 2, 0, 2)
            }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                startVoiceInput()
            }
            setOnLongClickListener {
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                runSystemDiagnostics()
                true
            }
        }
        root.addView(reactorView)

        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        statusText = TextView(this).apply {
            text = "● TIZIM TAYYOR • GAPIRING YOKI YOZING"
            textSize = 10f
            typeface = Typeface.MONOSPACE
            letterSpacing = 0.08f
            setTextColor(Color.parseColor("#7CEEFF"))
            gravity = Gravity.CENTER
        }
        stopVoiceBtn = makeHudChip("■ TO‘XTAT", "#FF3D71") {
            tts.stop()
            reactorView.setMode(ArcReactorView.Mode.IDLE)
            statusText.text = "● OVOZ TO‘XTATILDI"
            stopVoiceBtn.visibility = View.GONE
        }.apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(12, 0, 0, 0) }
        }
        statusRow.addView(statusText)
        statusRow.addView(stopVoiceBtn)
        root.addView(statusRow)

        // === 4. QUICK ACTION COMMAND CHIPS ===
        val quickScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 10) }
        }
        val quickRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val quickItems = listOf(
            "💡 Fonar" to { toggleTorch(!isTorchOn); respond(if (isTorchOn) "Fonar yoqildi, janob." else "Fonar o‘chirildi.") },
            "🩺 Diagnostika" to { runSystemDiagnostics() },
            "👁 Ekran tahlili" to { processUserCommand("Hozir ekranda nima bor? Qisqacha tushuntirib ber.") },
            "▶️ YouTube" to { openApp("com.google.android.youtube", "YouTube") },
            "✈️ Telegram" to { openApp("org.telegram.messenger", "Telegram") },
            "🎬 CapCut" to { openApp("com.lemon.lvoverseas", "CapCut") },
            "🌐 Chrome" to { openApp("com.android.chrome", "Chrome") },
            "📸 Kamera" to { openCamera() },
            "🔊 Ovoz +" to { adjustVolume(AudioManager.ADJUST_RAISE) },
            "🔉 Ovoz -" to { adjustVolume(AudioManager.ADJUST_LOWER) },
            "📶 Wi-Fi" to { openSystemScreen(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi sozlamalari") }
        )
        quickItems.forEach { (label, action) ->
            quickRow.addView(makeHudChip(label, "#38BDF8") {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                action()
            }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 8, 0) }
            })
        }
        quickScroll.addView(quickRow)
        root.addView(quickScroll)

        // === 5. GLASSMORPHISM NEON CHAT PANEL ===
        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#050C18"))
                cornerRadius = 22f
                setStroke(1, Color.parseColor("#183654"))
            }
            setPadding(14, 14, 14, 14)
        }
        chatContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scrollView.addView(chatContainer)
        root.addView(scrollView)

        // === 6. BOTTOM INPUT & CONTROLS BAR ===
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 12, 0, 4)
        }

        inputBox = EditText(this).apply {
            hint = "Buyruq yoki savol yozing..."
            setHintTextColor(Color.parseColor("#546E8A"))
            setTextColor(Color.WHITE)
            textSize = 14f
            maxLines = 3
            setPadding(24, 18, 24, 18)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0C192C"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#1D446B"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val sendBtn = makeCircleBtn("➤", "#00E5FF") {
            val txt = inputBox.text.toString().trim()
            if (txt.isNotEmpty()) {
                inputBox.text.clear()
                processUserCommand(txt)
            }
        }
        val micBtn = makeCircleBtn("🎤", "#FF3D71") {
            startVoiceInput()
        }

        bottomBar.addView(inputBox)
        bottomBar.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(8, 1) })
        bottomBar.addView(sendBtn)
        bottomBar.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(8, 1) })
        bottomBar.addView(micBtn)
        root.addView(bottomBar)

        setContentView(root)
        updateTelemetry()
    }

    private fun makeTelemetryText(text: String, colorHex: String, gravity: Int): TextView {
        return TextView(this).apply {
            this.text = text
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(colorHex))
            this.gravity = gravity
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
    }

    private fun makeHudChip(label: String, colorHex: String, onClick: (View) -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 10f
            isAllCaps = false
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(Color.parseColor(colorHex))
            setPadding(20, 10, 20, 10)
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0A172A"))
                cornerRadius = 20f
                setStroke(1, Color.parseColor(colorHex))
            }
            setOnClickListener { onClick(it) }
        }
    }

    private fun makeCircleBtn(label: String, colorHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 15f
            setTextColor(Color.parseColor(colorHex))
            layoutParams = LinearLayout.LayoutParams(94, 94)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#0C1B30"))
                setStroke(2, Color.parseColor(colorHex))
            }
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                onClick()
            }
        }
    }

    private fun updateTelemetry() {
        // Time
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        clockText.text = "CLK $timeStr"

        // Battery + Charging + Temp
        val bStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val temp = (bStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
        val status = bStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val icon = if (charging) "⚡" else ""
        batteryText.text = "PWR $icon$level% ${temp}°C"
        batteryText.setTextColor(
            when {
                level <= 20 -> Color.parseColor("#FF4D6D")
                level <= 50 -> Color.parseColor("#FFD700")
                else -> Color.parseColor("#7CFF9B")
            }
        )

        // RAM
        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val availGb = String.format(Locale.US, "%.1f", mi.availMem / (1024.0 * 1024.0 * 1024.0))
        val totalGb = String.format(Locale.US, "%.1f", mi.totalMem / (1024.0 * 1024.0 * 1024.0))
        ramText.text = "RAM ${availGb}/${totalGb}G"

        // AI & Accessibility status
        val hasKey = !(prefs.getString("gemini_api_key", "") ?: "").isBlank()
        val model = prefs.getString("gemini_model", "gemini-2.0-flash") ?: "gemini-2.0-flash"
        aiBadge.text = if (hasKey) "AI: ONLINE ($model)" else "AI: KALIT YO‘Q"
        aiBadge.setTextColor(Color.parseColor(if (hasKey) "#00E5FF" else "#FFD700"))

        val accOn = JarvisAccessibilityService.instance != null
        accBadge.text = if (accOn) "VISION: FAOL" else "VISION: O‘CHIQ"
        accBadge.setTextColor(Color.parseColor(if (accOn) "#7CFF9B" else "#FF6B6B"))
    }

    private fun runSystemDiagnostics() {
        val bStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = bStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val temp = (bStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0

        val am = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        val availGb = String.format(Locale.US, "%.2f", mi.availMem / (1024.0 * 1024.0 * 1024.0))

        val accOn = if (JarvisAccessibilityService.instance != null) "Faol" else "O‘chiq"
        val apiStatus = if ((prefs.getString("gemini_api_key", "") ?: "").isNotBlank()) "Ulangan" else "Kiritilmagan"
        val userName = prefs.getString("user_name", "Adhamjon") ?: "Adhamjon"

        val report = """
            Tizim diagnostikasi tugadi, $userName:
            • Qurilma: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})
            • Batareya: $level% (Harorat: ${temp}°C)
            • Bo‘sh operativ xotira: $availGb GB
            • AI Miya: $apiStatus
            • Ekranni ko‘rish (Accessibility): $accOn
            Barcha asosiy modullar barqaror ishlayapti.
        """.trimIndent()
        respond(report)
    }

    private fun addMessage(sender: String, text: String, save: Boolean = true) {
        val isJarvis = sender == "J.A.R.V.I.S."
        val timeStr = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 14, 20, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isJarvis) "#0B1E30" else "#162640"))
                cornerRadius = 18f
                setStroke(1, Color.parseColor(if (isJarvis) "#00E5FF" else "#3B5980"))
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(if (isJarvis) 0 else 44, 6, if (isJarvis) 44 else 0, 10)
            }
            setOnLongClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("jarvis_msg", text))
                Toast.makeText(this@MainActivity, "Matn nusxalandi", Toast.LENGTH_SHORT).show()
                true
            }
        }

        val headerTv = TextView(this).apply {
            this.text = if (isJarvis) "J.A.R.V.I.S. • $timeStr" else "SIZ • $timeStr"
            textSize = 9.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor(if (isJarvis) "#00E5FF" else "#94A3B8"))
        }

        val bodyTv = TextView(this).apply {
            this.text = text
            textSize = 13.5f
            setLineSpacing(5f, 1f)
            setTextColor(if (isJarvis) Color.parseColor("#E0F7FA") else Color.WHITE)
            setPadding(0, 4, 0, 0)
        }

        card.addView(headerTv)
        card.addView(bodyTv)
        chatContainer.addView(card)
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }

        if (save) {
            saveMessageToHistory(sender, text)
        }
    }

    private fun saveMessageToHistory(sender: String, text: String) {
        val role = if (sender == "J.A.R.V.I.S.") "model" else "user"
        val obj = JSONObject().apply {
            put("role", role)
            put("text", text)
        }
        conversationHistory.put(obj)
        while (conversationHistory.length() > 30) {
            conversationHistory.remove(0)
        }
        prefs.edit().putString("chat_history", conversationHistory.toString()).apply()
    }

    private fun loadSavedHistory() {
        val saved = prefs.getString("chat_history", null)
        if (saved.isNullOrBlank()) {
            val userName = prefs.getString("user_name", "Adhamjon") ?: "Adhamjon"
            addMessage(
                "J.A.R.V.I.S.",
                "Salom, $userName! Stark-OS v4.0 (Mark LXXXV Core) to‘liq ishga tushdi. Buyrug‘ingizni kutaman."
            )
            return
        }
        try {
            val arr = JSONArray(saved)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val role = obj.getString("role")
                val text = obj.getString("text")
                conversationHistory.put(obj)
                addMessage(if (role == "model") "J.A.R.V.I.S." else "Siz", text, save = false)
            }
        } catch (_: Exception) {}
    }

    private fun confirmClearChat() {
        AlertDialog.Builder(this)
            .setTitle("Tarixni tozalash")
            .setMessage("Barcha suhbat tarixi o‘chirilsinmi?")
            .setPositiveButton("Ha, tozalash") { _, _ ->
                while (conversationHistory.length() > 0) conversationHistory.remove(0)
                prefs.edit().remove("chat_history").apply()
                chatContainer.removeAllViews()
                respond("Suhbat xotirasi tozalandi, janob.")
            }
            .setNegativeButton("Bekor qilish", null)
            .show()
    }

    private fun startVoiceInput() {
        tts.stop()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "J.A.R.V.I.S. eshitmoqda...")
        }
        try {
            statusText.text = "● ESHITMOQDA..."
            reactorView.setMode(ArcReactorView.Mode.LISTENING)
            startActivityForResult(intent, 1001)
        } catch (_: Exception) {
            statusText.text = "● OVOZ TANISH XIZMATI TOPILMADI"
            reactorView.setMode(ArcReactorView.Mode.IDLE)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        reactorView.setMode(ArcReactorView.Mode.IDLE)
        statusText.text = "● TIZIM TAYYOR"
        if (requestCode == 1001 && resultCode == RESULT_OK) {
            val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() ?: return
            processUserCommand(text)
        }
    }

    private fun processUserCommand(command: String) {
        addMessage("Siz", command)
        val lower = command.lowercase(Locale.getDefault())

        // === OFFLINE TIZIM BUYRUQLARI ===
        when {
            lower.contains("diagnostika") || lower.contains("tizim holati") -> {
                runSystemDiagnostics(); return
            }
            lower.contains("fonar") && (lower.contains("yoq") || lower.contains("och")) -> {
                toggleTorch(true); respond("Fonar yoqildi, janob."); return
            }
            lower.contains("fonar") && (lower.contains("o'chir") || lower.contains("ochir")) -> {
                toggleTorch(false); respond("Fonar o‘chirildi."); return
            }
            lower.contains("zaryad") || lower.contains("batareya") -> {
                val bStatus = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = bStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val temp = (bStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10.0
                respond("Telefon zaryadi $level foiz, batareya harorati $temp daraja."); return
            }
            lower.contains("soat necha") || lower.contains("vaqt") -> {
                val now = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                respond("Hozir soat $now."); return
            }
            lower.contains("sana") || lower.contains("bugun") -> {
                val date = SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date())
                respond("Bugungi sana: $date."); return
            }
            lower.contains("ovozni ko'tar") || lower.contains("baland") -> {
                adjustVolume(AudioManager.ADJUST_RAISE); return
            }
            lower.contains("ovozni pasaytir") || lower.contains("past") -> {
                adjustVolume(AudioManager.ADJUST_LOWER); return
            }
            lower.contains("jim qil") || lower.contains("ovozni o'chir") -> {
                val am = getSystemService(AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_MUSIC, 0, AudioManager.FLAG_SHOW_UI)
                respond("Media ovozi o‘chirildi."); return
            }
            lower.contains("telegram") -> { openApp("org.telegram.messenger", "Telegram"); return }
            lower.contains("youtube") -> { openApp("com.google.android.youtube", "YouTube"); return }
            lower.contains("capcut") -> { openApp("com.lemon.lvoverseas", "CapCut"); return }
            lower.contains("chrome") || lower.contains("brauzer") -> { openApp("com.android.chrome", "Chrome"); return }
            lower.contains("instagram") -> { openApp("com.instagram.android", "Instagram"); return }
            lower.contains("tiktok") -> { openApp("com.zhiliaoapp.musically", "TikTok"); return }
            lower.contains("kamera") -> { openCamera(); return }
            lower.contains("wifi") || lower.contains("wi-fi") -> {
                openSystemScreen(Settings.ACTION_WIFI_SETTINGS, "Wi-Fi sozlamalari"); return
            }
            lower.contains("bluetooth") -> {
                openSystemScreen(Settings.ACTION_BLUETOOTH_SETTINGS, "Bluetooth sozlamalari"); return
            }
            lower.contains("budilnik") || lower.contains("soat") -> {
                openSystemScreen(AlarmClock.ACTION_SHOW_ALARMS, "Budilnik"); return
            }
            lower.startsWith("qidir ") -> {
                val q = command.substringAfter(" ").trim()
                val uri = Uri.parse("https://www.google.com/search?q=${Uri.encode(q)}")
                startActivity(Intent(Intent.ACTION_VIEW, uri))
                respond("$q bo‘yicha Google qidiruvi ochildi."); return
            }
            lower.startsWith("telefon qil ") -> {
                val num = command.filter { it.isDigit() || it == '+' }
                if (num.isNotBlank()) {
                    startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$num")))
                    respond("$num raqamiga terish oynasi ochildi.")
                    return
                }
            }
            lower.contains("eslatma saqla ") -> {
                val note = command.substringAfter("saqla ").trim()
                val old = prefs.getString("notes", "") ?: ""
                prefs.edit().putString("notes", "$old\n• $note".trim()).apply()
                respond("Eslatma saqlandi: $note"); return
            }
            lower.contains("eslatmalar") -> {
                val notes = prefs.getString("notes", "") ?: ""
                respond(if (notes.isBlank()) "Hozircha saqlangan eslatmalar yo‘q." else "Eslatmalaringiz:\n$notes")
                return
            }
            lower.contains("island") -> { toggleStarkIsland(); return }
            lower.contains("tarixni tozal") -> { confirmClearChat(); return }
        }

        // === GEMINI AI MIYA ===
        val apiKey = prefs.getString("gemini_api_key", "") ?: ""
        if (apiKey.isBlank()) {
            respond("Gemini API kaliti kiritilmagan. Yuqoridagi ⚙ tugmasini bosib kalitni kiriting.")
            return
        }

        statusText.text = "● NEURAL CORE FIKRLAMOQDA..."
        reactorView.setMode(ArcReactorView.Mode.THINKING)
        thread {
            val reply = askGeminiWithContext(apiKey, command)
            runOnUiThread {
                reactorView.setMode(ArcReactorView.Mode.IDLE)
                statusText.text = "● TIZIM TAYYOR"
                respond(reply)
            }
        }
    }

    private fun askGeminiWithContext(apiKey: String, prompt: String): String {
        return try {
            val userName = prefs.getString("user_name", "Adhamjon") ?: "Adhamjon"
            val model = prefs.getString("gemini_model", "gemini-2.0-flash") ?: "gemini-2.0-flash"
            val screenInfo = JarvisAccessibilityService.lastScreenText.ifBlank { "Hozir boshqa ilova matni olinmagan" }
            val notes = prefs.getString("notes", "") ?: ""

            val systemInstruction = """
                Sen Tony Stark yaratgan J.A.R.V.I.S. (Mark LXXXV) sun'iy intellektisan.
                Foydalanuvchi ismi: $userName. U HONOR 400 Lite 5G smartfonidan foydalanadi va YouTube kanallar (ClaSHlab3D va ZYNcars) yuritadi.
                Qoidalar:
                - Faqat o'zbek tilida, aniq, aqlli, do'stona va ixcham javob ber.
                - Foydalanuvchi ekranida hozir ko'rinib turgan matn: $screenInfo
                - Foydalanuvchi eslatmalari: $notes
            """.trimIndent()

            val contents = JSONArray()
            val startIdx = (conversationHistory.length() - 10).coerceAtLeast(0)
            for (i in startIdx until conversationHistory.length()) {
                val item = conversationHistory.getJSONObject(i)
                contents.put(JSONObject().apply {
                    put("role", item.getString("role"))
                    put("parts", JSONArray().put(JSONObject().put("text", item.getString("text"))))
                })
            }

            if (contents.length() == 0) {
                contents.put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                })
            }

            val body = JSONObject().apply {
                put("system_instruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", systemInstruction)))
                })
                put("contents", contents)
            }

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 20000
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true

            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val responseText = stream.bufferedReader().use { it.readText() }

            if (code !in 200..299) {
                return "API xatolik ($code): Kalitni yoki model nomini tekshiring."
            }

            val json = JSONObject(responseText)
            json.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        } catch (e: Exception) {
            "Ulanishda xatolik: ${e.localizedMessage ?: "Internetni tekshiring"}"
        }
    }

    private fun respond(text: String) {
        addMessage("J.A.R.V.I.S.", text)
        if (!isMuted && isTtsReady) {
            val clean = text.replace("*", "").replace("#", "")
            tts.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply_${System.currentTimeMillis()}")
        }
    }

    private fun adjustVolume(dir: Int) {
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
        respond(if (dir == AudioManager.ADJUST_RAISE) "Ovoz balandligi oshirildi." else "Ovoz pasaytirildi.")
    }

    private fun toggleTorch(enable: Boolean) {
        try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            cm.setTorchMode(cm.cameraIdList[0], enable)
            isTorchOn = enable
        } catch (_: Exception) {
            respond("Fonar bilan ishlashda xatolik yuz berdi.")
        }
    }

    private fun openApp(pkg: String, name: String) {
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            startActivity(intent)
            respond("$name ochilmoqda.")
        } else {
            respond("$name ilovasi telefoningizda topilmadi.")
        }
    }

    private fun openCamera() {
        try {
            startActivity(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            respond("Kamera ishga tushirilmoqda.")
        } catch (_: Exception) {
            respond("Kamerani ochib bo‘lmadi.")
        }
    }

    private fun openSystemScreen(action: String, title: String) {
        try {
            startActivity(Intent(action))
            respond("$title ochildi.")
        } catch (_: Exception) {
            respond("$title ni ochib bo‘lmadi.")
        }
    }

    private fun toggleStarkIsland() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            Toast.makeText(this, "Old kamera HUD uchun ruxsat bering", Toast.LENGTH_LONG).show()
            return
        }
        val serviceIntent = Intent(this, StarkIslandService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
        else startService(serviceIntent)
        respond("Stark Island old kamera HUD faollashtirildi.")
    }

    private fun showSettingsDialog() {
        val scroll = ScrollView(this)
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(42, 24, 42, 16)
        }

        val nameInput = EditText(this).apply {
            hint = "Ismingiz"
            setText(prefs.getString("user_name", "Adhamjon"))
        }
        val apiInput = EditText(this).apply {
            hint = "Gemini API kaliti (AIzaSy...)"
            setText(prefs.getString("gemini_api_key", ""))
        }
        val modelInput = EditText(this).apply {
            hint = "Model (gemini-2.0-flash)"
            setText(prefs.getString("gemini_model", "gemini-2.0-flash"))
        }
        val rateSeek = SeekBar(this).apply {
            max = 15
            progress = ((prefs.getFloat("tts_rate", 1.0f) - 0.5f) * 10).toInt().coerceIn(0, 15)
        }
        val muteSwitch = Switch(this).apply {
            text = "Ovozli javobni o‘chirish (Jim rejim)"
            isChecked = prefs.getBoolean("is_muted", false)
        }
        val accBtn = Button(this).apply {
            text = "Ekranni ko‘rish ruxsati (Accessibility)"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        val overlayBtn = Button(this).apply {
            text = "Stark Island ruxsati (Overlay)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        }

        layout.addView(TextView(this).apply { text = "Foydalanuvchi ismi:" })
        layout.addView(nameInput)
        layout.addView(TextView(this).apply { text = "\nGemini API Key:" })
        layout.addView(apiInput)
        layout.addView(TextView(this).apply { text = "\nGemini Model:" })
        layout.addView(modelInput)
        layout.addView(TextView(this).apply { text = "\nOvoz tezligi:" })
        layout.addView(rateSeek)
        layout.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 12) })
        layout.addView(muteSwitch)
        layout.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 16) })
        layout.addView(accBtn)
        layout.addView(overlayBtn)

        scroll.addView(layout)

        AlertDialog.Builder(this)
            .setTitle("Stark-OS v4.0 Sozlamalari")
            .setView(scroll)
            .setPositiveButton("Saqlash") { _, _ ->
                val rate = 0.5f + (rateSeek.progress / 10f)
                isMuted = muteSwitch.isChecked
                prefs.edit()
                    .putString("user_name", nameInput.text.toString().trim().ifBlank { "Adhamjon" })
                    .putString("gemini_api_key", apiInput.text.toString().trim())
                    .putString("gemini_model", modelInput.text.toString().trim().ifBlank { "gemini-2.0-flash" })
                    .putFloat("tts_rate", rate)
                    .putBoolean("is_muted", isMuted)
                    .apply()
                tts.setSpeechRate(rate)
                updateTelemetry()
                Toast.makeText(this, "Sozlamalar saqlandi!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Bekor qilish", null)
            .show()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("uz", "UZ")
            tts.setSpeechRate(prefs.getFloat("tts_rate", 1.0f))
            isMuted = prefs.getBoolean("is_muted", false)
            isTtsReady = true
        }
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(telemetryRunnable)
        tts.stop()
        tts.shutdown()
        super.onDestroy()
    }
}

/**
 * 5 qatlamli holografik Arc Reactor (Mark LXXXV uslubida)
 */
class ArcReactorView(context: Context) : View(context) {
    enum class Mode { IDLE, LISTENING, THINKING, SPEAKING }

    private var mode = Mode.IDLE
    private var a1 = 0f
    private var a2 = 0f
    private var a3 = 0f
    private var pulse = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val triPath = Path()

    fun setMode(newMode: Mode) {
        mode = newMode
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val maxR = (min(width, height) / 2f) - 10f

        val primary = when (mode) {
            Mode.IDLE -> Color.parseColor("#00E5FF")
            Mode.LISTENING -> Color.parseColor("#FF3D71")
            Mode.THINKING -> Color.parseColor("#FFD700")
            Mode.SPEAKING -> Color.parseColor("#00FFA3")
        }
        val rCol = Color.red(primary)
        val gCol = Color.green(primary)
        val bCol = Color.blue(primary)

        // Ambient radial glow
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx, cy, maxR,
            intArrayOf(
                Color.argb(105, rCol, gCol, bCol),
                Color.argb(28, rCol, gCol, bCol),
                Color.TRANSPARENT
            ),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR, paint)
        paint.shader = null

        // 1-qatlam: Tashqi nozik chegara va 4 ta burchak qavslar
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2f
        paint.color = Color.argb(110, rCol, gCol, bCol)
        canvas.drawCircle(cx, cy, maxR * 0.96f, paint)

        canvas.save()
        canvas.rotate(a1, cx, cy)
        paint.strokeWidth = 6f
        paint.color = primary
        val r1 = maxR * 0.91f
        for (i in 0 until 8) {
            canvas.drawArc(cx - r1, cy - r1, cx + r1, cy + r1, i * 45f, 26f, false, paint)
        }
        canvas.restore()

        // 2-qatlam: 36 ta radar tick chiziqlari
        canvas.save()
        canvas.rotate(-a2, cx, cy)
        paint.strokeWidth = 2.5f
        val r2in = maxR * 0.74f
        val r2out = maxR * 0.83f
        for (i in 0 until 36) {
            val rad = Math.toRadians(i * 10.0)
            val lenBonus = if (i % 3 == 0) 6f else 0f
            paint.color = Color.argb(if (i % 3 == 0) 240 else 110, rCol, gCol, bCol)
            canvas.drawLine(
                (cx + cos(rad) * r2in).toFloat(),
                (cy + sin(rad) * r2in).toFloat(),
                (cx + cos(rad) * (r2out + lenBonus)).toFloat(),
                (cy + sin(rad) * (r2out + lenBonus)).toFloat(),
                paint
            )
        }
        canvas.restore()

        // 3-qatlam: Qalin energiya yoylari
        canvas.save()
        canvas.rotate(a3, cx, cy)
        paint.strokeWidth = 9f
        paint.color = primary
        val r3 = maxR * 0.62f
        for (i in 0 until 3) {
            canvas.drawArc(cx - r3, cy - r3, cx + r3, cy + r3, i * 120f, 75f, false, paint)
        }
        canvas.restore()

        // 4-qatlam: Ichki uchburchak (Mark VI / LXXXV yadrosi)
        val rTri = maxR * 0.44f
        triPath.reset()
        for (i in 0 until 3) {
            val ang = Math.toRadians(90.0 + i * 120.0)
            val px = (cx + cos(ang) * rTri).toFloat()
            val py = (cy + sin(ang) * rTri).toFloat()
            if (i == 0) triPath.moveTo(px, py) else triPath.lineTo(px, py)
        }
        triPath.close()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 4f
        paint.color = Color.argb(210, rCol, gCol, bCol)
        canvas.drawPath(triPath, paint)

        // 5-qatlam: Pulsatsiya qiluvchi yadro
        val pScale = 1f + sin(pulse) * (if (mode == Mode.IDLE) 0.05f else 0.14f)
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(140, rCol, gCol, bCol)
        canvas.drawCircle(cx, cy, maxR * 0.24f * pScale, paint)
        paint.color = Color.WHITE
        canvas.drawCircle(cx, cy, maxR * 0.12f * pScale, paint)

        val spd = when (mode) {
            Mode.IDLE -> 0.9f
            Mode.LISTENING -> 3.8f
            Mode.THINKING -> 5.6f
            Mode.SPEAKING -> 2.8f
        }
        a1 = (a1 + spd) % 360f
        a2 = (a2 + spd * 0.65f) % 360f
        a3 = (a3 - spd * 1.4f + 360f) % 360f
        pulse += if (mode == Mode.IDLE) 0.08f else 0.2f

        postInvalidateDelayed(25)
    }
}
