package com.example.myjarvisapp

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var rootLayout: LinearLayout
    private lateinit var headerTitle: TextView
    private lateinit var themeSubtitle: TextView
    private lateinit var statusBarText: TextView
    private lateinit var chatScroll: ScrollView
    private lateinit var chatContainer: LinearLayout
    private lateinit var inputField: EditText
    private lateinit var micBtn: Button
    private lateinit var sendBtn: Button
    private lateinit var gymBtn: Button
    private lateinit var visionBtn: Button
    private lateinit var modesBtn: Button
    private lateinit var voiceToggleBtn: Button

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    private var isVoiceOutputEnabled = true
    private var isBossModeActive = false
    private var studyTimer: CountDownTimer? = null

    private var currentPrimaryHex = "#00E676"
    private var currentAccentHex = "#FFD700"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val prefs by lazy { getSharedPreferences("JarvisMegaPrefs", Context.MODE_PRIVATE) }

    private val cameraVisionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val bmp = result.data?.extras?.get("data") as? Bitmap
            if (bmp != null) {
                analyzeImageWithMarkVIIVision(bmp)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        checkAndResetDailyTrackers()
        buildUI()
        applySavedTheme()
        checkPermissions()
        startFloatingBubbleIfAllowed()

        tts = TextToSpeech(this, this)
        setupSpeechRecognizer()

        val savedKey = getApiKey()
        if (savedKey.isEmpty()) {
            showApiKeyDialog()
        } else {
            val daysLeft = getDaysUntilMay2027Exam()
            addMessage("JARVIS", "All 25 Protocols Online, Het.\nCA May 2027: $daysLeft days left | ${getTodayGymSplit()}")
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("FROM_BUBBLE", false) == true) {
            Handler(Looper.getMainLooper()).postDelayed({
                if (!isListening) toggleVoiceListening()
            }, 350)
        }
    }

    private fun startFloatingBubbleIfAllowed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Enable Floating Arc Reactor Bubble")
                .setMessage("Allow 'Display over other apps' so the round J.A.R.V.I.S. icon stays accessible on all screens.")
                .setPositiveButton("Allow") { _, _ ->
                    val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                    startActivity(intent)
                }
                .setNegativeButton("Later", null)
                .show()
        } else {
            val serviceIntent = Intent(this, JarvisOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        }
    }

    private fun getApiKey(): String = (prefs.getString("gemini_api_key", "") ?: "").trim()

    private fun checkAndResetDailyTrackers() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        if (prefs.getString("tracker_date", "") != today) {
            prefs.edit()
                .putString("tracker_date", today)
                .putBoolean("creatine_done", false)
                .putBoolean("protein_done", false)
                .putFloat("water_liters", 0f)
                .putInt("daily_protein_g", 0)
                .apply()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun buildUI() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 32, 24, 20)
        }

        // Header Row
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        headerTitle = TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            letterSpacing = 0.12f
        }

        themeSubtitle = TextView(this).apply {
            text = "● DOOMSDAY PROTOCOL"
            textSize = 11f
            typeface = Typeface.MONOSPACE
        }

        titleCol.addView(headerTitle)
        titleCol.addView(themeSubtitle)

        val bubbleBtn = Button(this).apply {
            text = "⚛️"
            textSize = 14f
            setOnClickListener { startFloatingBubbleIfAllowed() }
        }

        voiceToggleBtn = Button(this).apply {
            text = "🔊"
            textSize = 14f
            setOnClickListener {
                isVoiceOutputEnabled = !isVoiceOutputEnabled
                text = if (isVoiceOutputEnabled) "🔊" else "🔇"
                if (!isVoiceOutputEnabled) tts?.stop()
            }
        }

        val keyBtn = Button(this).apply {
            text = "🔑"
            textSize = 14f
            setOnClickListener { showApiKeyDialog() }
        }

        topRow.addView(titleCol)
        topRow.addView(bubbleBtn)
        topRow.addView(voiceToggleBtn)
        topRow.addView(keyBtn)
        rootLayout.addView(topRow)

        // Status Bar
        statusBarText = TextView(this).apply {
            textSize = 11f
            typeface = Typeface.MONOSPACE
            setPadding(18, 12, 18, 12)
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 12, 0, 10)
            layoutParams = lp
        }
        updateStatusBar()
        rootLayout.addView(statusBarText)

        // Quick Action Hub Row
        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            val lp = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, 10)
            layoutParams = lp
        }

        gymBtn = Button(this).apply {
            text = "💪 Gym Hub"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showGymSupplementDialog() }
        }

        visionBtn = Button(this).apply {
            text = "👁️ Vision"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { launchMarkVIIVision() }
        }

        modesBtn = Button(this).apply {
            text = "⚡ Protocols"
            textSize = 11.5f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showProtocolsMenu() }
        }

        quickRow.addView(gymBtn)
        quickRow.addView(visionBtn)
        quickRow.addView(modesBtn)
        rootLayout.addView(quickRow)

        // Chat Scroll
        chatScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        chatScroll.addView(chatContainer)
        rootLayout.addView(chatScroll)

        // Input Row
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 12, 0, 4)
        }

        inputField = EditText(this).apply {
            hint = "Command, theme, gym, CA quiz, call..."
            setHintTextColor(Color.parseColor("#8899A6"))
            setTextColor(Color.WHITE)
            textSize = 14.5f
            setPadding(22, 18, 22, 18)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        micBtn = Button(this).apply {
            text = "🎙️"
            textSize = 17f
            setOnClickListener { toggleVoiceListening() }
        }

        sendBtn = Button(this).apply {
            text = "➤"
            textSize = 17f
            setOnClickListener {
                val query = inputField.text.toString().trim()
                if (query.isNotEmpty()) {
                    inputField.setText("")
                    handleUserCommand(query)
                }
            }
        }

        inputRow.addView(inputField)
        inputRow.addView(micBtn)
        inputRow.addView(sendBtn)
        rootLayout.addView(inputRow)

        setContentView(rootLayout)
    }

    private fun updateStatusBar() {
        checkAndResetDailyTrackers()
        val cr = if (prefs.getBoolean("creatine_done", false)) "✅" else "❌"
        val pr = if (prefs.getBoolean("protein_done", false)) "✅" else "❌"
        val wt = String.format(Locale.US, "%.1f", prefs.getFloat("water_liters", 0f))
        val bodyWt = prefs.getString("current_weight", "60.1")
        val protG = prefs.getInt("daily_protein_g", 0)
        statusBarText.text = "Cr:$cr | Shake:$pr | H2O:${wt}/4L | Prot:${protG}g | Wt:${bodyWt}kg"
    }

    private fun showGymSupplementDialog() {
        checkAndResetDailyTrackers()
        val lastPr = prefs.getString("last_workout", "No PR logged yet.")
        val items = arrayOf(
            "Toggle Wellcore Creatine (${if (prefs.getBoolean("creatine_done", false)) "Done ✅" else "Pending ❌"})",
            "Toggle Homemade Protein Shake (+28g Protein) (${if (prefs.getBoolean("protein_done", false)) "Done ✅" else "Pending ❌"})",
            "Add +0.5L Water (Current: ${prefs.getFloat("water_liters", 0f)}L / 4.0L)",
            "View Last Workout PR:\n$lastPr"
        )
        AlertDialog.Builder(this)
            .setTitle("All-in-One Gym & Supplement Hub")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val cur = !prefs.getBoolean("creatine_done", false)
                        prefs.edit().putBoolean("creatine_done", cur).apply()
                        updateStatusBar()
                        val m = if (cur) "Wellcore Micronised Creatine logged." else "Creatine reset."
                        addMessage("JARVIS", m); speak(m)
                    }
                    1 -> {
                        val cur = !prefs.getBoolean("protein_done", false)
                        val curProt = prefs.getInt("daily_protein_g", 0)
                        prefs.edit()
                            .putBoolean("protein_done", cur)
                            .putInt("daily_protein_g", if (cur) curProt + 28 else maxOf(0, curProt - 28))
                            .apply()
                        updateStatusBar()
                        val m = if (cur) "Homemade chana-soya-makhana shake (+28g protein) logged." else "Shake reset."
                        addMessage("JARVIS", m); speak(m)
                    }
                    2 -> {
                        val w = prefs.getFloat("water_liters", 0f) + 0.5f
                        prefs.edit().putFloat("water_liters", w).apply()
                        updateStatusBar()
                        val m = "Water updated: ${String.format(Locale.US, "%.1f", w)}L / 4.0L."
                        addMessage("JARVIS", m); speak(m)
                    }
                    3 -> addMessage("JARVIS", "Last Workout Record:\n$lastPr")
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showProtocolsMenu() {
        val options = arrayOf(
            "📚 CA Law Quick Quiz (30s)",
            "😈 AI Devil's Advocate (CA Case Cross-Exam)",
            "⏱️ Start 50-10 Pomodoro Study Timer",
            "🛡️ Boss Mode: Clean Slate (Fake CA Notes)",
            "🔥 Gym Beast Mode (Max Power)",
            "📈 IPO & Market Watch Notes",
            "📝 Saved Voice Notes"
        )
        AlertDialog.Builder(this)
            .setTitle("J.A.R.V.I.S. Command Protocols")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> handleUserCommand("Ask me 1 quick CA Foundation Law section or case law quiz question in English with a brief answer.")
                    1 -> handleUserCommand("Act as a strict CA Foundation examiner (Devil's Advocate). Give me a tricky Indian Contract Act scenario and ask me to defend my answer.")
                    2 -> startPomodoroStudyTimer()
                    3 -> activateBossModeCleanSlate()
                    4 -> activateGymBeastMode()
                    5 -> handleUserCommand("Remind me of the key checklist before applying for an Indian IPO (GMP, QIB subscription, financials) and current market discipline.")
                    6 -> {
                        val notes = prefs.getString("voice_notes", "No voice notes saved yet. Say 'Note: ...' to save.")
                        addMessage("JARVIS", "Saved Voice Notes:\n$notes")
                    }
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun handleUserCommand(rawInput: String) {
        addMessage("HET", rawInput)
        val lower = rawInput.lowercase(Locale.getDefault()).trim()

        // Boss Mode ("Clean Slate")
        if (lower.contains("clean slate") || lower.contains("boss mode")) {
            activateBossModeCleanSlate()
            return
        }

        // Gym Beast Mode ("Max Power")
        if (lower.contains("max power") || lower.contains("beast mode")) {
            activateGymBeastMode()
            return
        }

        // Mark VII Vision Camera
        if (lower.contains("vision") || lower.contains("scan") || lower.contains("camera")) {
            launchMarkVIIVision()
            return
        }

        // 1-2 Second Direct Call
        if (lower.startsWith("call ")) {
            val name = rawInput.substring(5).trim()
            if (name.isNotEmpty()) { makeDirectCall(name); return }
        }

        // WhatsApp Draft
        if (lower.startsWith("whatsapp ")) {
            val rest = rawInput.substring(9).trim()
            val parts = rest.split(" ", limit = 2)
            openWhatsAppChat(parts[0], if (parts.size > 1) parts[1] else "")
            return
        }

        // Voice Notes Saver
        if (lower.startsWith("note:") || lower.startsWith("note ") || lower.startsWith("save note")) {
            val noteText = rawInput.substringAfter(" ").trim()
            val stamp = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date())
            val existing = prefs.getString("voice_notes", "") ?: ""
            val updated = "• [$stamp] $noteText\n$existing"
            prefs.edit().putString("voice_notes", updated).apply()
            val r = "Voice note saved securely."
            addMessage("JARVIS", r); speak(r)
            return
        }

        // Gym & Supplement Instant Logging
        if (lower.contains("creatine done") || lower.contains("creatine lidhu")) {
            prefs.edit().putBoolean("creatine_done", true).apply()
            updateStatusBar()
            val r = "Wellcore Creatine logged."
            addMessage("JARVIS", r); speak(r); return
        }
        if (lower.contains("protein done") || lower.contains("shake done") || lower.contains("protein lidhu")) {
            val curProt = prefs.getInt("daily_protein_g", 0)
            prefs.edit().putBoolean("protein_done", true).putInt("daily_protein_g", curProt + 28).apply()
            updateStatusBar()
            val r = "Homemade protein shake (+28g) logged."
            addMessage("JARVIS", r); speak(r); return
        }
        if (lower.contains("water") && (lower.contains("done") || lower.contains("liter") || lower.contains("litre") || lower.contains("pani"))) {
            val num = Regex("(\\d+(\\.\\d+)?)").find(lower)?.value?.toFloatOrNull() ?: 1.0f
            val total = prefs.getFloat("water_liters", 0f) + num
            prefs.edit().putFloat("water_liters", total).apply()
            updateStatusBar()
            val r = "Water logged: ${String.format(Locale.US, "%.1f", total)}L / 4.0L."
            addMessage("JARVIS", r); speak(r); return
        }
        if (lower.startsWith("log weight") || lower.startsWith("weight ")) {
            val wt = Regex("(\\d+(\\.\\d+)?)").find(lower)?.value
            if (wt != null) {
                prefs.edit().putString("current_weight", wt).apply()
                updateStatusBar()
                val r = "Weight updated to $wt kg. Target: 62-67 kg."
                addMessage("JARVIS", r); speak(r); return
            }
        }
        if (lower.startsWith("log workout") || lower.contains("bench press") || lower.contains("squat") || lower.contains("deadlift") || lower.contains("bicep")) {
            val stamp = SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date())
            prefs.edit().putString("last_workout", "[$stamp] $rawInput").apply()
            val r = "Workout PR saved: $rawInput."
            addMessage("JARVIS", r); speak(r); return
        }

        // System Controls
        if (lower.contains("bluetooth")) {
            startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            addMessage("JARVIS", "Opening Bluetooth for OnePlus Nord Buds 3r."); return
        }
        if (lower.contains("wifi") || lower.contains("wi-fi")) {
            startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
            addMessage("JARVIS", "Opening Wi-Fi settings."); return
        }
        if (lower.startsWith("play ")) {
            val song = rawInput.substring(5).trim()
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_quer
