package com.stark.jarvis

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.concurrent.thread

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var tts: TextToSpeech
    private lateinit var statusText: TextView
    private lateinit var chatContainer: LinearLayout
    private lateinit var scrollView: ScrollView
    private lateinit var inputBox: EditText
    private lateinit var reactorView: ArcReactorView

    private val prefs by lazy { getSharedPreferences("stark_jarvis_prefs", Context.MODE_PRIVATE) }
    private var isTorchOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)
        buildStarkUI()

        if (intent?.getBooleanExtra("AUTO_LISTEN", false) == true) {
            startVoiceInput()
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
            setBackgroundColor(Color.parseColor("#05070D"))
            setPadding(24, 48, 24, 24)
        }

        // Yuqori Header (Ism + Sozlamalar + Stark Island)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(8, 0, 8, 16)
        }

        val title = TextView(this).apply {
            text = "J.A.R.V.I.S. v2.0"
            textSize = 20f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor("#00E5FF"))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val islandBtn = makeNeonButton("ISLAND", "#00E5FF") { toggleStarkIsland() }
        val settingsBtn = makeNeonButton("SOZLAMA", "#FFD700") { showSettingsDialog() }

        header.addView(title)
        header.addView(islandBtn)
        header.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(12, 1) })
        header.addView(settingsBtn)
        root.addView(header)

        // Markaziy Arc Reactor
        reactorView = ArcReactorView(this).apply {
            layoutParams = LinearLayout.LayoutParams(220, 220).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setMargins(0, 12, 0, 8)
            }
            setOnClickListener { startVoiceInput() }
        }
        root.addView(reactorView)

        statusText = TextView(this).apply {
            text = "TAYYOR • GAPIRING YOKI YOZING"
            textSize = 11f
            setTextColor(Color.parseColor("#7CEEFF"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 16)
        }
        root.addView(statusText)

        // Chat tarixi
        scrollView = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
            setBackgroundColor(Color.parseColor("#0A0F1A"))
            setPadding(16, 16, 16, 16)
        }
        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scrollView.addView(chatContainer)
        root.addView(scrollView)

        // Pastki yozuv va mikrofon paneli
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 16, 0, 8)
        }

        inputBox = EditText(this).apply {
            hint = "Buyruq yozing..."
            setHintTextColor(Color.parseColor("#6B7C93"))
            setTextColor(Color.WHITE)
            textSize = 14f
            setPadding(24, 20, 24, 20)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111A2E"))
                cornerRadius = 28f
                setStroke(2, Color.parseColor("#1E3A5F"))
            }
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val sendBtn = makeNeonButton("➤", "#00E5FF") {
            val txt = inputBox.text.toString().trim()
            if (txt.isNotEmpty()) {
                inputBox.text.clear()
                processUserCommand(txt)
            }
        }

        val micBtn = makeNeonButton("🎤", "#FF3D71") { startVoiceInput() }

        bottomBar.addView(inputBox)
        bottomBar.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(10, 1) })
        bottomBar.addView(sendBtn)
        bottomBar.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(10, 1) })
        bottomBar.addView(micBtn)
        root.addView(bottomBar)

        setContentView(root)

        val userName = prefs.getString("user_name", "Adhamjon") ?: "Adhamjon"
        addMessage("J.A.R.V.I.S.", "Salom, $userName! Stark-OS tizimi to‘liq ishga tushdi. Buyrug‘ingizni kutaman.")
    }

    private fun makeNeonButton(label: String, colorHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(colorHex))
            setPadding(24, 14, 24, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#0D1526"))
                cornerRadius = 20f
                setStroke(2, Color.parseColor(colorHex))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun addMessage(sender: String, text: String) {
        val isJarvis = sender == "J.A.R.V.I.S."
        val msgView = TextView(this).apply {
            this.text = "$sender:\n$text"
            textSize = 14f
            setTextColor(if (isJarvis) Color.parseColor("#E0F7FA") else Color.WHITE)
            setPadding(20, 14, 20, 14)
            background = GradientDrawable().apply {
                setColor(Color.parseColor(if (isJarvis) "#0F2233" else "#1D263B"))
                cornerRadius = 18f
            }
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                setMargins(0, 6, 0, 10)
            }
        }
        chatContainer.addView(msgView)
        scrollView.post { scrollView.fullScroll(View.FOCUS_DOWN) }
    }

    private fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "uz-UZ")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "J.A.R.V.I.S. eshitmoqda...")
        }
        try {
            statusText.text = "ESHITMOQDA..."
            reactorView.setActive(true)
            startActivityForResult(intent, 1001)
        } catch (e: Exception) {
            statusText.text = "Ovoz tanish xizmati topilmadi"
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        reactorView.setActive(false)
        statusText.text = "TAYYOR"
        if (requestCode == 1001 && resultCode == RESULT_OK) {
            val matches = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val text = matches?.firstOrNull() ?: return
            processUserCommand(text)
        }
    }

    private fun processUserCommand(command: String) {
        addMessage("Siz", command)
        val lower = command.lowercase(Locale.getDefault())

        // Tezkor tizim buyruqlari (Offline ham ishlaydi)
        when {
            lower.contains("fonar") && (lower.contains("yoq") || lower.contains("och")) -> {
                toggleTorch(true)
                respond("Fonar yoqildi, janob.")
                return
            }
            lower.contains("fonar") && lower.contains("o'chir") || lower.contains("ochir") -> {
                toggleTorch(false)
                respond("Fonar o‘chirildi.")
                return
            }
            lower.contains("zaryad") || lower.contains("batareya") -> {
                val bm = getSystemService(BATTERY_SERVICE) as BatteryManager
                val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                respond("Telefon zaryadi hozir $level foiz.")
                return
            }
            lower.contains("telegram") && lower.contains("och") -> {
                openApp("org.telegram.messenger", "Telegram")
                return
            }
            lower.contains("youtube") && lower.contains("och") -> {
                openApp("com.google.android.youtube", "YouTube")
                return
            }
            lower.contains("ovozni ko'tar") || lower.contains("baland") -> {
                val am = getSystemService(AUDIO_SERVICE) as AudioManager
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                respond("Ovoz balandligi oshirildi.")
                return
            }
            lower.contains("ovozni pasaytir") -> {
                val am = getSystemService(AUDIO_SERVICE) as AudioManager
                am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                respond("Ovoz pasaytirildi.")
                return
            }
        }

        // Gemini AI Miya orqali javob
        val apiKey = prefs.getString("gemini_api_key", "") ?: ""
        if (apiKey.isBlank()) {
            respond("Gemini API kaliti kiritilmagan. Yuqoridagi 'SOZLAMA' tugmasini bosib kalitni kiriting.")
            return
        }

        statusText.text = "FIKRLAMOQDA..."
        reactorView.setActive(true)
        thread {
            val reply = askGemini(apiKey, command)
            runOnUiThread {
                reactorView.setActive(false)
                statusText.text = "TAYYOR"
                respond(reply)
            }
        }
    }

    private fun askGemini(apiKey: String, prompt: String): String {
        return try {
            val userName = prefs.getString("user_name", "Adhamjon") ?: "Adhamjon"
            val screenInfo = JarvisAccessibilityService.lastScreenText
            val systemContext = """
                Sen J.A.R.V.I.S. (Tony Stark kabi) sun'iy intellektsan. 
                Foydalanuvchi ismi: $userName. U YouTube kanallari (ClaSHlab3D va ZYNcars) yuritadi va HONOR 400 Lite 5G ishlatadi.
                Har doim qisqa, aniq, do'stona va o'zbek tilida javob ber.
                Ekrandagi joriy matn: $screenInfo
                Foydalanuvchi buyrug'i: $prompt
            """.trimIndent()

            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=$apiKey")
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.doOutput = true

            val body = JSONObject().apply {
                put("contents", JSONArray().apply {
                    put(JSONObject().apply {
                        put("parts", JSONArray().apply {
                            put(JSONObject().put("text", systemContext))
                        })
                    })
                })
            }

            OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
            val responseText = conn.inputStream.bufferedReader().use { it.readText() }
            val json = JSONObject(responseText)
            json.getJSONArray("candidates")
                .getJSONObject(0)
                .getJSONObject("content")
                .getJSONArray("parts")
                .getJSONObject(0)
                .getString("text")
        } catch (e: Exception) {
            "Ulanishda xatolik: ${e.localizedMessage ?: "Internet yoki API kalitini tekshiring"}"
        }
    }

    private fun respond(text: String) {
        addMessage("J.A.R.V.I.S.", text)
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
    }

    private fun toggleTorch(enable: Boolean) {
        try {
            val cm = getSystemService(CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList[0]
            cm.setTorchMode(cameraId, enable)
            isTorchOn = enable
        } catch (_: Exception) {}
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

    private fun toggleStarkIsland() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
            Toast.makeText(this, "Old kamera HUD uchun ruxsat bering", Toast.LENGTH_LONG).show()
            return
        }
        val serviceIntent = Intent(this, StarkIslandService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(serviceIntent)
        } else {
            startService(serviceIntent)
        }
        respond("Stark Island old kamera HUD faollashtirildi.")
    }

    private fun showSettingsDialog() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 12)
        }

        val nameInput = EditText(this).apply {
            hint = "Ismingiz (masalan: Adhamjon)"
            setText(prefs.getString("user_name", "Adhamjon"))
        }

        val apiInput = EditText(this).apply {
            hint = "Gemini API kaliti (AIzaSy...)"
            setText(prefs.getString("gemini_api_key", ""))
        }

        val accBtn = Button(this).apply {
            text = "Ekranni ko‘rish ruxsati (Accessibility)"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
        }

        layout.addView(TextView(this).apply { text = "Foydalanuvchi ismi:" })
        layout.addView(nameInput)
        layout.addView(TextView(this).apply { text = "\nGemini API Key:" })
        layout.addView(apiInput)
        layout.addView(Space(this).apply { layoutParams = LinearLayout.LayoutParams(1, 20) })
        layout.addView(accBtn)

        AlertDialog.Builder(this)
            .setTitle("Stark-OS Sozlamalari")
            .setView(layout)
            .setPositiveButton("Saqlash") { _, _ ->
                prefs.edit()
                    .putString("user_name", nameInput.text.toString().trim())
                    .putString("gemini_api_key", apiInput.text.toString().trim())
                    .apply()
                Toast.makeText(this, "Saqlandi!", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Bekor qilish", null)
            .show()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = Locale("uz", "UZ")
        }
    }

    override fun onDestroy() {
        tts.stop()
        tts.shutdown()
        super.onDestroy()
    }
}

class ArcReactorView(context: Context) : View(context) {
    private var active = false
    private var angle = 0f

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.STROKE
        strokeWidth = 8f
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#00E5FF")
        style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#3300E5FF")
        style = Paint.Style.FILL
    }

    fun setActive(state: Boolean) {
        active = state
        ringPaint.color = if (active) Color.parseColor("#FF3D71") else Color.parseColor("#00E5FF")
        corePaint.color = if (active) Color.parseColor("#FF3D71") else Color.parseColor("#00E5FF")
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = (Math.min(width, height) / 2f) - 16f

        canvas.drawCircle(cx, cy, radius, glowPaint)
        canvas.drawCircle(cx, cy, radius - 6f, ringPaint)

        canvas.save()
        canvas.rotate(angle, cx, cy)
        ringPaint.strokeWidth = 4f
        canvas.drawArc(
            cx - radius + 18f, cy - radius + 18f,
            cx + radius - 18f, cy + radius - 18f,
            0f, 120f, false, ringPaint
        )
        canvas.drawArc(
            cx - radius + 18f, cy - radius + 18f,
            cx + radius - 18f, cy + radius - 18f,
            180f, 120f, false, ringPaint
        )
        canvas.restore()

        canvas.drawCircle(cx, cy, radius * 0.28f, corePaint)

        angle += if (active) 6f else 1.5f
        if (angle >= 360f) angle = 0f
        postInvalidateDelayed(30)
    }
}
