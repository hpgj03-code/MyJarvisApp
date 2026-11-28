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
    private var studyTimer: CountDownTimer? = null
    private var currentPrimaryHex = "#00E676"
    private var currentAccentHex = "#FFD700"

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val prefs by lazy { getSharedPreferences("JarvisMegaPrefs", Context.MODE_PRIVATE) }

    private val cameraVisionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val bmp = result.data?.extras?.get("data") as? Bitmap
            if (bmp != null) analyzeImageWithMarkVIIVision(bmp)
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

        if (getApiKey().isEmpty()) {
            showApiKeyDialog()
        } else {
            val daysLeft = getDaysUntilMay2027Exam()
            addMessage("JARVIS", "All 25 Protocols Online, Het.\nCA May 2027: $daysLeft days left \vert{}${getTodayGymSplit()}")
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra("FROM_BUBBLE", false) == true) {
            Handler(Looper.getMainLooper()).postDelayed({ if (!isListening) toggleVoiceListening() }, 350)
        }
    }

    private fun startFloatingBubbleIfAllowed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Enable Floating Arc Reactor Bubble")
                .setMessage("Allow 'Display over other apps' so the round J.A.R.V.I.S. icon stays on all screens.")
                .setPositiveButton("Allow") { _, _ ->
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Later", null)
                .show()
        } else {
            val si = Intent(this, JarvisOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(si) else startService(si)
        }
    }

    private fun getApiKey(): String = (prefs.getString("gemini_api_key", "") ?: "").trim()

    private fun checkAndResetDailyTrackers() {
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
        if (prefs.getString("tracker_date", "") != today) {
            prefs.edit().putString("tracker_date", today).putBoolean("creatine_done", false)
                .putBoolean("protein_done", false).putFloat("water_liters", 0f).putInt("daily_protein_g", 0).apply()
        }
    }

    @SuppressLint("SetTextI18n")
    private fun buildUI() {
        rootLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 32, 24, 20) }
        val topRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        headerTitle = TextView(this).apply { text = "J.A.R.V.I.S."; textSize = 22f; typeface = Typeface.DEFAULT_BOLD; letterSpacing = 0.12f }
        themeSubtitle = TextView(this).apply { text = "● DOOMSDAY PROTOCOL"; textSize = 11f; typeface = Typeface.MONOSPACE }
        titleCol.addView(headerTitle); titleCol.addView(themeSubtitle)

        val bubbleBtn = Button(this).apply { text = "⚛️"; setOnClickListener { startFloatingBubbleIfAllowed() } }
        voiceToggleBtn = Button(this).apply {
            text = "🔊"
            setOnClickListener {
                isVoiceOutputEnabled = !isVoiceOutputEnabled
                text = if (isVoiceOutputEnabled) "🔊" else "🔇"
                if (!isVoiceOutputEnabled) tts?.stop()
            }
        }
        val keyBtn = Button(this).apply { text = "🔑"; setOnClickListener { showApiKeyDialog() } }
        topRow.addView(titleCol); topRow.addView(bubbleBtn); topRow.addView(voiceToggleBtn); topRow.addView(keyBtn)
        rootLayout.addView(topRow)

        statusBarText = TextView(this).apply {
            textSize = 11f; typeface = Typeface.MONOSPACE; setPadding(18, 12, 18, 12)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 12, 0, 10) }
        }
        updateStatusBar(); rootLayout.addView(statusBarText)

        val quickRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 0, 0, 10) }
        }
        gymBtn = Button(this).apply { text = "💪 Gym Hub"; textSize = 11.5f; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f); setOnClickListener { showGymSupplementDialog() } }
        visionBtn = Button(this).apply { text = "👁️ Vision"; textSize = 11.5f; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f); setOnClickListener { launchMarkVIIVision() } }
        modesBtn = Button(this).apply { text = "⚡ Protocols"; textSize = 11.5f; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f); setOnClickListener { showProtocolsMenu() } }
        quickRow.addView(gymBtn); quickRow.addView(visionBtn); quickRow.addView(modesBtn); rootLayout.addView(quickRow)

        chatScroll = ScrollView(this).apply { layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        chatContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        chatScroll.addView(chatContainer); rootLayout.addView(chatScroll)

        val inputRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 12, 0, 4) }
        inputField = EditText(this).apply {
            hint = "Command, theme, gym, CA quiz, call..."
            setHintTextColor(Color.parseColor("#8899A6")); setTextColor(Color.WHITE); textSize = 14.5f; setPadding(22, 18, 22, 18)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        micBtn = Button(this).apply { text = "🎙️"; textSize = 17f; setOnClickListener { toggleVoiceListening() } }
        sendBtn = Button(this).apply {
            text = "➤"; textSize = 17f
            setOnClickListener {
                val q = inputField.text.toString().trim()
                if (q.isNotEmpty()) { inputField.setText(""); handleUserCommand(q) }
            }
        }
        inputRow.addView(inputField); inputRow.addView(micBtn); inputRow.addView(sendBtn); rootLayout.addView(inputRow)
        setContentView(rootLayout)
    }

    private fun updateStatusBar() {
        checkAndResetDailyTrackers()
        val cr = if (prefs.getBoolean("creatine_done", false)) "✅" else "❌"
        val pr = if (prefs.getBoolean("protein_done", false)) "✅" else "❌"
        val wt = String.format(Locale.US, "%.1f", prefs.getFloat("water_liters", 0f))
        statusBarText.text = "Cr:$cr | Shake:$pr \vert{} H2O:${wt}/4L | Prot:${prefs.getInt("daily_protein_g", 0)}g \vert{} Wt:${prefs.getString("current_weight", "60.1")}kg"
    }

    private fun showGymSupplementDialog() {
        checkAndResetDailyTrackers()
        val lastPr = prefs.getString("last_workout", "No PR logged yet.")
        val items = arrayOf(
            "Toggle Wellcore Creatine (${if (prefs.getBoolean("creatine_done", false)) "Done ✅" else "Pending ❌"})",
            "Toggle Homemade Protein Shake (+28g) (${if (prefs.getBoolean("protein_done", false)) "Done ✅" else "Pending ❌"})",
            "Add +0.5L Water (Now: ${prefs.getFloat("water_liters", 0f)}L)",
            "Last Workout PR:\n$lastPr"
        )
        AlertDialog.Builder(this).setTitle("Gym & Supplement Hub").setItems(items) { _, w ->
            when (w) {
                0 -> { val c = !prefs.getBoolean("creatine_done", false); prefs.edit().putBoolean("creatine_done", c).apply(); updateStatusBar(); val m = if (c) "Creatine logged." else "Creatine reset."; addMessage("JARVIS", m); speak(m) }
                1 -> { val c = !prefs.getBoolean("protein_done", false); val p = prefs.getInt("daily_protein_g", 0); prefs.edit().putBoolean("protein_done", c).putInt("daily_protein_g", if (c) p + 28 else maxOf(0, p - 28)).apply(); updateStatusBar(); val m = if (c) "Homemade shake (+28g) logged." else "Shake reset."; addMessage("JARVIS", m); speak(m) }
                2 -> { val wt = prefs.getFloat("water_liters", 0f) + 0.5f; prefs.edit().putFloat("water_liters", wt).apply(); updateStatusBar(); val m = "Water: ${String.format(Locale.US, "%.1f", wt)}L / 4.0L."; addMessage("JARVIS", m); speak(m) }
                3 -> addMessage("JARVIS", "Last Workout:\n$lastPr")
            }
        }.setNegativeButton("Close", null).show()
    }
        private fun showProtocolsMenu() {
        val options = arrayOf(
            "📚 CA Law Quick Quiz (30s)",
            "😈 AI Devil's Advocate (CA Cross-Exam)",
            "⏱️ 50-10 Pomodoro Study Timer",
            "🛡️ Boss Mode: Clean Slate (CA Notes)",
            "🔥 Gym Beast Mode (Max Power)",
            "📈 IPO & Market Watch Checklist",
            "📝 Saved Voice Notes"
        )
        AlertDialog.Builder(this).setTitle("J.A.R.V.I.S. Protocols").setItems(options) { _, w ->
            when (w) {
                0 -> handleUserCommand("Ask me 1 quick CA Foundation Law section or case law quiz question in English with a brief answer.")
                1 -> handleUserCommand("Act as a strict CA Foundation examiner (Devil's Advocate). Give me a tricky Indian Contract Act scenario and ask me to defend my answer.")
                2 -> startPomodoroStudyTimer()
                3 -> activateBossModeCleanSlate()
                4 -> activateGymBeastMode()
                5 -> handleUserCommand("Give me a crisp Indian IPO checklist (GMP, QIB subscription, valuation) for smart applying.")
                6 -> addMessage("JARVIS", "Saved Notes:\n${prefs.getString("voice_notes", "None yet. Say 'Note: ...'")}")
            }
        }.setNegativeButton("Close", null).show()
    }

    private fun handleUserCommand(rawInput: String) {
        addMessage("HET", rawInput)
        val lower = rawInput.lowercase(Locale.getDefault()).trim()

        if (lower.contains("clean slate") || lower.contains("boss mode")) { activateBossModeCleanSlate(); return }
        if (lower.contains("max power") || lower.contains("beast mode")) { activateGymBeastMode(); return }
        if (lower.contains("vision") || lower.contains("scan") || lower.contains("camera")) { launchMarkVIIVision(); return }
        if (lower.startsWith("call ")) { val n = rawInput.substring(5).trim(); if (n.isNotEmpty()) { makeDirectCall(n); return } }
        if (lower.startsWith("whatsapp ")) { val p = rawInput.substring(9).trim().split(" ", limit = 2); openWhatsAppChat(p[0], if (p.size > 1) p[1] else ""); return }

        if (lower.startsWith("note:") || lower.startsWith("note ") || lower.startsWith("save note")) {
            val txt = rawInput.substringAfter(" ").trim()
            val stamp = SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date())
            prefs.edit().putString("voice_notes", "• [$stamp] $txt\n${prefs.getString("voice_notes", "")}").apply()
            addMessage("JARVIS", "Note saved."); speak("Note saved."); return
        }
        if (lower.contains("creatine done") || lower.contains("creatine lidhu")) { prefs.edit().putBoolean("creatine_done", true).apply(); updateStatusBar(); addMessage("JARVIS", "Creatine logged."); speak("Creatine logged."); return }
        if (lower.contains("protein done") || lower.contains("shake done") || lower.contains("protein lidhu")) { prefs.edit().putBoolean("protein_done", true).putInt("daily_protein_g", prefs.getInt("daily_protein_g", 0) + 28).apply(); updateStatusBar(); addMessage("JARVIS", "Protein shake logged."); speak("Protein shake logged."); return }
        if (lower.contains("water") && (lower.contains("done") || lower.contains("liter") || lower.contains("litre") || lower.contains("pani"))) {
            val num = Regex("(\\d+(\\.\\d+)?)").find(lower)?.value?.toFloatOrNull() ?: 1.0f
            val tot = prefs.getFloat("water_liters", 0f) + num
            prefs.edit().putFloat("water_liters", tot).apply(); updateStatusBar()
            val r = "Water: ${String.format(Locale.US, "%.1f", tot)}L / 4.0L."; addMessage("JARVIS", r); speak(r); return
        }
        if (lower.startsWith("log weight") || lower.startsWith("weight ")) {
            val wt = Regex("(\\d+(\\.\\d+)?)").find(lower)?.value
            if (wt != null) { prefs.edit().putString("current_weight", wt).apply(); updateStatusBar(); val r = "Weight updated to $wt kg."; addMessage("JARVIS", r); speak(r); return }
        }
        if (lower.startsWith("log workout") || lower.contains("bench press") || lower.contains("squat") || lower.contains("deadlift") || lower.contains("bicep")) {
            val stamp = SimpleDateFormat("dd MMM", Locale.getDefault()).format(Date())
            prefs.edit().putString("last_workout", "[$stamp] $rawInput").apply()
            val r = "Workout saved: $rawInput."; addMessage("JARVIS", r); speak(r); return
        }
        if (lower.contains("bluetooth")) { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)); addMessage("JARVIS", "Opening Bluetooth for OnePlus Nord Buds 3r."); return }
        if (lower.contains("wifi") || lower.contains("wi-fi")) { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)); addMessage("JARVIS", "Opening Wi-Fi."); return }
        if (lower.startsWith("play ")) { val s = rawInput.substring(5).trim(); startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=${Uri.encode(s)}"))); addMessage("JARVIS", "Playing '$s'."); return }

        val key = getApiKey()
        if (key.isEmpty()) { addMessage("JARVIS", "Tap 🔑 above to add your Gemini API Key."); return }
        askGemini(rawInput, key)
    }

    private fun activateBossModeCleanSlate() {
        chatContainer.removeAllViews()
        applyThemeColors("CA LAW REVISION NOTES", "#0D1117", "#58A6FF", "#8B949E")
        addMessage("CA NOTES", "INDIAN CONTRACT ACT, 1872:\n• Sec 2(h): Agreement enforceable by law.\n• Sec 10: Free consent, competent parties, lawful consideration & object.\n• Balfour v. Balfour (1919): Domestic agreements lack legal intention.")
    }

    private fun activateGymBeastMode() {
        applyAndSaveTheme("BEAST MODE: MAX POWER", "#140404", "#FF1744", "#FFD700", false)
        val r = "Max Power engaged, Het! Push hard on ${getTodayGymSplit()} toward your 65 kg goal!"
        addMessage("JARVIS", r); speak(r)
    }

    private fun startPomodoroStudyTimer() {
        studyTimer?.cancel()
        addMessage("JARVIS", "50-Minute CA Foundation Focus Timer started."); speak("50 minute study session started.")
        studyTimer = object : CountDownTimer(50 * 60 * 1000L, 60 * 1000L) {
            override fun onTick(ms: Long) { themeSubtitle.text = "● STUDY TIMER: ${ms / 60000}m LEFT" }
            override fun onFinish() { themeSubtitle.text = "● BREAK (10m)"; addMessage("JARVIS", "50 minutes done! Take a 10-min break."); speak("50 minutes done. Take a break.") }
        }.start()
    }

    private fun launchMarkVIIVision() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) { checkPermissions(); return }
        cameraVisionLauncher.launch(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
    }

    private fun analyzeImageWithMarkVIIVision(bitmap: Bitmap) {
        val key = getApiKey(); if (key.isEmpty()) { addMessage("JARVIS", "Set Gemini API Key first."); return }
        val thinking = addMessage("JARVIS", "Mark VII Vision scanning...")
        val stream = ByteArrayOutputStream(); bitmap.compress(Bitmap.CompressFormat.JPEG, 80, stream)
        val b64 = Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
        val parts = JSONArray().apply {
            put(JSONObject().put("text", "You are JARVIS Mark VII Vision for Het (CA student & vegetarian gym trainee). Explain/solve study pages or estimate vegetarian protein & calories for food."))
            put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", b64)))
        }
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$key")
            .post(JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", parts))).toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { runOnUiThread { thinking.text = "JARVIS: Vision error." } }
            override fun onResponse(call: Call, response: Response) {
                val res = response.body?.string() ?: ""
                runOnUiThread {
                    try {
                        val txt = JSONObject(res).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
                        thinking.text = "JARVIS [Vision]: $txt"; speak(txt)
                    } catch (_: Exception) { thinking.text = "JARVIS: Could not analyze image." }
                }
            }
        })
    }

    private fun askGemini(userPrompt: String, apiKey: String) {
        val thinking = addMessage("JARVIS", "Processing...")
        val sys = "You are J.A.R.V.I.S. for Het Ukani (18, CA Foundation May 2027 English medium, Ahmedabad hostel, vegetarian gym trainee 60.1kg->65kg). Keep replies sharp (3-4 sentences). Calculate mess food protein if mentioned, polish 'Ghost reply:' texts, and if user asks for ANY theme/movie/protocol color, append JSON at end: {\"theme_title\":\"TITLE\",\"bg\":\"#DARKHEX\",\"primary\":\"#BRIGHTHEX\",\"accent\":\"#ACCENTHEX\"}"
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "$sys\n\nUser: $userPrompt")))))
        val req = Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey")
            .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType())).build()
        client.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { runOnUiThread { thinking.text = "JARVIS: Network offline." } }
            override fun onResponse(call: Call, response: Response) {
                val resStr = response.body?.string() ?: ""
                runOnUiThread {
                    try {
                        val json = JSONObject(resStr)
                        if (json.has("error")) { thinking.text = "JARVIS: ${json.getJSONObject("error").optString("message")}"; return@runOnUiThread }
                        var reply = json.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text").trim()
                        val match = Regex("\\{\\s*\"theme_title\"[\\s\\S]*?\\}").find(reply)
                        if (match != null) {
                            try {
                                val t = JSONObject(match.value)
                                applyAndSaveTheme(t.optString("theme_title", "PROTOCOL"), t.optString("bg", "#07120E"), t.optString("primary", "#00E676"), t.optString("accent", "#FFD700"), true)
                            } catch (_: Exception) {}
                            reply = reply.replace(match.value, "").replace("```json", "").replace("```", "").trim()
                        }
                        thinking.text = "JARVIS: $reply"; speak(reply)
                    } catch (_: Exception) { thinking.text = "JARVIS: Error. Try again." }
                }
            }
        })
    }

    private fun applyAndSaveTheme(title: String, bgHex: String, primaryHex: String, accentHex: String, syncWall: Boolean) {
        prefs.edit().putString("theme_title", title).putString("theme_bg", bgHex).putString("theme_primary", primaryHex).putString("theme_accent", accentHex).apply()
        applyThemeColors(title, bgHex, primaryHex, accentHex)
        if (syncWall) generateAndSetWallpaper(title, bgHex, primaryHex, accentHex)
    }

    private fun applySavedTheme() {
        applyThemeColors(prefs.getString("theme_title", "DOOMSDAY PROTOCOL")!!, prefs.getString("theme_bg", "#07120E")!!, prefs.getString("theme_primary", "#00E676")!!, prefs.getString("theme_accent", "#FFD700")!!)
    }

    private fun applyThemeColors(title: String, bgHex: String, primaryHex: String, accentHex: String) {
        try {
            val bg = Color.parseColor(bgHex); val pri = Color.parseColor(primaryHex); val acc = Color.parseColor(accentHex)
            currentPrimaryHex = primaryHex; currentAccentHex = accentHex
            rootLayout.setBackgroundColor(bg); headerTitle.setTextColor(pri); themeSubtitle.text = "● $title"; themeSubtitle.setTextColor(acc)
            statusBarText.background = GradientDrawable().apply { setColor(Color.argb(38, Color.red(pri), Color.green(pri), Color.blue(pri))); setStroke(2, pri); cornerRadius = 16f }
            statusBarText.setTextColor(acc)
            inputField.background = GradientDrawable().apply { setColor(Color.argb(28, 255, 255, 255)); setStroke(2, pri); cornerRadius = 22f }
            sendBtn.setTextColor(pri); micBtn.setTextColor(acc); gymBtn.setTextColor(pri); visionBtn.setTextColor(acc); modesBtn.setTextColor(pri)
        } catch (_: Exception) {}
    }

    private fun generateAndSetWallpaper(title: String, bgHex: String, primaryHex: String, accentHex: String) {
        Thread {
            try {
                val bmp = Bitmap.createBitmap(1080, 2400, Bitmap.Config.ARGB_8888); val c = Canvas(bmp)
                val bg = Color.parseColor(bgHex); val pri = Color.parseColor(primaryHex); val acc = Color.parseColor(accentHex)
                c.drawRect(0f, 0f, 1080f, 2400f, Paint().apply { shader = LinearGradient(0f, 0f, 1080f, 2400f, intArrayOf(bg, Color.BLACK, bg), null, Shader.TileMode.CLAMP) })
                val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = pri; strokeWidth = 8f }
                c.drawCircle(540f, 1050f, 250f, ring); ring.color = acc; ring.strokeWidth = 4f; c.drawCircle(540f, 1050f, 300f, ring)
                val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = acc; textSize = 44f; typeface = Typeface.MONOSPACE; textAlign = Paint.Align.CENTER }
                c.drawText("J.A.R.V.I.S.", 540f, 1030f, txt); txt.color = pri; txt.textSize = 30f; c.drawText(title, 540f, 1100f, txt)
                WallpaperManager.getInstance(applicationContext).setBitmap(bmp, null, true, WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK)
            } catch (_: Exception) {}
        }.start()
    }

    @SuppressLint("Range")
    private fun makeDirectCall(nameQuery: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) { checkPermissions(); return }
        val c = contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, null, "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$nameQuery%"), null)
        if (c != null && c.moveToFirst()) {
            val exact = c.getString(c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME))
            val num = c.getString(c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)); c.close()
            addMessage("JARVIS", "Calling $exact..."); speak("Calling $exact")
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:${Uri.encode(num)}")))
        } else { c?.close(); addMessage("JARVIS", "Contact '$nameQuery' not found.") }
    }

    @SuppressLint("Range")
    private fun openWhatsAppChat(nameQuery: String, message: String) {
        val c = contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, null, "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$nameQuery%"), null)
        var phone = ""
        if (c != null && c.moveToFirst()) { phone = c.getString(c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)).replace(" ", "").replace("+", "").replace("-", ""); if (phone.length == 10) phone = "91$phone" }
        c?.close()
        val url = if (phone.isNotEmpty()) "https://api.whatsapp.com/send?phone=$phone&text=${Uri.encode(message)}" else "https://api.whatsapp.com/send?text=${Uri.encode(message)}"
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))); addMessage("JARVIS", "Opening WhatsApp for $nameQuery.")
    }

    private fun getTodayGymSplit(): String = when (Calendar.getInstance().get(Calendar.DAY_OF_WEEK)) {
        Calendar.MONDAY, Calendar.THURSDAY -> "Chest & Triceps"
        Calendar.TUESDAY, Calendar.FRIDAY -> "Back & Biceps"
        Calendar.WEDNESDAY, Calendar.SATURDAY -> "Shoulders, Legs & Abs"
        else -> "Active Recovery"
    }

    private fun getDaysUntilMay2027Exam(): Long {
        val exam = Calendar.getInstance().apply { set(2027, Calendar.MAY, 15) }
        return maxOf(0L, (exam.timeInMillis - System.currentTimeMillis()) / 86400000L)
    }

    private fun addMessage(sender: String, text: String): TextView {
        val tv = TextView(this).apply {
            this.text = "$sender: $text"; textSize = 14f; setPadding(20, 14, 20, 14)
            setTextColor(if (sender == "HET") Color.WHITE else Color.parseColor(currentPrimaryHex))
            background = GradientDrawable().apply { setColor(if (sender == "HET") Color.argb(42, 255, 255, 255) else Color.argb(28, 0, 230, 118)); cornerRadius = 18f }
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { setMargins(0, 6, 0, 6) }
        }
        chatContainer.addView(tv); chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }; return tv
    }

    private fun showApiKeyDialog() {
        val input = EditText(this).apply { hint = "Paste Gemini API Key (AIza...)"; setText(getApiKey()); inputType = InputType.TYPE_CLASS_TEXT }
        AlertDialog.Builder(this).setTitle("J.A.R.V.I.S. AI Core Key").setView(input)
            .setPositiveButton("Activate") { _, _ -> prefs.edit().putString("gemini_api_key", input.text.toString().trim()).apply(); addMessage("JARVIS", "API Key saved!") }
            .setNegativeButton("Cancel", null).show()
    }

    private fun setupSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) { micBtn.text = "🛑" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(r: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() { micBtn.text = "🎙️"; isListening = false }
                override fun onError(e: Int) { micBtn.text = "🎙️"; isListening = false }
                override fun onResults(r: Bundle?) { val m = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION); if (!m.isNullOrEmpty()) handleUserCommand(m[0]) }
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
        }
    }

    private fun toggleVoiceListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) { checkPermissions(); return }
        if (isListening) { speechRecognizer?.stopListening(); isListening = false; micBtn.text = "🎙️" }
        else {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply { putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM); putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN") }
            speechRecognizer?.startListening(i); isListening = true
        }
    }

    private fun speak(text: String) { if (isVoiceOutputEnabled && tts != null) tts?.speak(text.replace("*", "").replace("#", ""), TextToSpeech.QUEUE_FLUSH, null, "JARVIS_TTS") }

    override fun onInit(status: Int) { if (status == TextToSpeech.SUCCESS) { tts?.language = Locale("en", "IN"); tts?.setPitch(0.95f); tts?.setSpeechRate(1.05f) } }

   
