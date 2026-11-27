package com.het.jarvis

import android.Manifest
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.*
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity(), TextToSpeech.OnInitListener {

    private lateinit var rootLayout: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var moodBadge: TextView
    private lateinit var chatScroll: ScrollView
    private lateinit var chatContainer: LinearLayout
    private lateinit var inputBox: EditText
    private lateinit var sendBtn: Button
    private lateinit var micBtn: Button
    private lateinit var voiceToggleBtn: Button

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isVoiceOutputEnabled = true
    private var currentPrimaryColor = Color.parseColor("#00F0FF")
    private var currentBgTop = Color.parseColor("#050B14")
    private var currentBgBottom = Color.parseColor("#0B192C")

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestAllPermissions()
        setupUI()
        tts = TextToSpeech(this, this)
        setupSpeechRecognizer()
        if (getApiKey().isEmpty()) {
            showApiKeyDialog()
        } else {
            addMessage("JARVIS", "System online, Het. Ready for commands via text or your OnePlus Nord Buds.", false)
        }
    }

    private fun setupUI() {
        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 32)
        }
        applyThemeColors("#00F0FF", "#050B14", "#0B192C", "ARC CYAN")

        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 24)
        }
        val titleCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val titleText = TextView(this).apply {
            text = "J.A.R.V.I.S."
            textSize = 24f
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(Color.WHITE)
            letterSpacing = 0.15f
        }
        statusText = TextView(this).apply {
            text = "● ONLINE • MOTOROLA G85 CORE"
            textSize = 11f
            setTextColor(currentPrimaryColor)
        }
        titleCol.addView(titleText)
        titleCol.addView(statusText)

        moodBadge = TextView(this).apply {
            text = "ARC CYAN"
            textSize = 11f
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(24, 10, 24, 10)
            background = GradientDrawable().apply {
                setColor(currentPrimaryColor)
                cornerRadius = 40f
            }
        }
        val keyBtn = Button(this).apply {
            text = "⚙"
            textSize = 16f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.TRANSPARENT)
            setOnClickListener { showApiKeyDialog() }
        }
        headerLayout.addView(titleCol)
        headerLayout.addView(moodBadge)
        headerLayout.addView(keyBtn)
        rootLayout.addView(headerLayout)

        chatScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        chatContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 8, 0, 16)
        }
        chatScroll.addView(chatContainer)
        rootLayout.addView(chatScroll)

        val modeBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 12, 0, 12)
        }
        voiceToggleBtn = Button(this).apply {
            text = "🎧 BUDS VOICE: ON"
            textSize = 11f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A2639"))
                cornerRadius = 30f
                setStroke(2, currentPrimaryColor)
            }
            setPadding(28, 8, 28, 8)
            setOnClickListener {
                isVoiceOutputEnabled = !isVoiceOutputEnabled
                text = if (isVoiceOutputEnabled) "🎧 BUDS VOICE: ON" else "🔇 SILENT TEXT MODE"
                if (!isVoiceOutputEnabled) tts?.stop()
            }
        }
        val wallBtn = Button(this).apply {
            text = "🎨 SYNC WALLPAPER"
            textSize = 11f
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#1A2639"))
                cornerRadius = 30f
            }
            setPadding(28, 8, 28, 8)
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = 16 }
            setOnClickListener {
                generateAndSetWallpaper(currentPrimaryColor, currentBgTop, currentBgBottom, moodBadge.text.toString())
            }
        }
        modeBar.addView(voiceToggleBtn)
        modeBar.addView(wallBtn)
        rootLayout.addView(modeBar)

        val inputBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(16, 12, 16, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#111D2E"))
                cornerRadius = 50f
                setStroke(2, Color.parseColor("#2A3F5F"))
            }
        }
        inputBox = EditText(this).apply {
            hint = "Command Jarvis or ask anything..."
            setHintTextColor(Color.parseColor("#7A8FA6"))
            setTextColor(Color.WHITE)
            textSize = 15f
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setPadding(20, 12, 12, 12)
        }
        micBtn = Button(this).apply {
            text = "🎙"
            textSize = 18f
            setBackgroundColor(Color.TRANSPARENT)
            layoutParams = LinearLayout.LayoutParams(110, 110)
            setOnClickListener { startVoiceListening() }
        }
        sendBtn = Button(this).apply {
            text = "➤"
            textSize = 18f
            setTextColor(Color.BLACK)
            background = GradientDrawable().apply {
                setColor(currentPrimaryColor)
                cornerRadius = 55f
            }
            layoutParams = LinearLayout.LayoutParams(110, 110)
            setOnClickListener {
                val query = inputBox.text.toString().trim()
                if (query.isNotEmpty()) {
                    inputBox.setText("")
                    processUserCommand(query)
                }
            }
        }
        inputBar.addView(inputBox)
        inputBar.addView(micBtn)
        inputBar.addView(sendBtn)
        rootLayout.addView(inputBar)
        setContentView(rootLayout)
    }

    private fun addMessage(sender: String, message: String, isUser: Boolean) {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = if (isUser) Gravity.END else Gravity.START
            setPadding(0, 10, 0, 10)
        }
        val bubble = TextView(this).apply {
            text = message
            textSize = 15f
            setTextColor(if (isUser) Color.BLACK else Color.WHITE)
            setPadding(32, 22, 32, 22)
            maxWidth = (resources.displayMetrics.widthPixels * 0.80).toInt()
            background = GradientDrawable().apply {
                if (isUser) {
                    setColor(currentPrimaryColor)
                } else {
                    setColor(Color.parseColor("#132238"))
                    setStroke(2, Color.parseColor("#243B55"))
                }
                cornerRadius = 36f
            }
        }
        wrapper.addView(bubble)
        chatContainer.addView(wrapper)
        chatScroll.post { chatScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun processUserCommand(userText: String) {
        addMessage("HET", userText, true)
        statusText.text = "● PROCESSING NEURAL CORE..."
        val apiKey = getApiKey().trim()
        if (apiKey.isEmpty()) {
            showApiKeyDialog()
            return
        }
        scope.launch {
            try {
                val responseJson = withContext(Dispatchers.IO) {
                    callGeminiBrain(apiKey, userText)
                }
                handleJarvisResponse(responseJson)
            } catch (e: Exception) {
                statusText.text = "● CONNECTION ERROR"
                addMessage("JARVIS", "Alert: ${e.message}", false)
            }
        }
    }

    private fun callGeminiBrain(apiKey: String, prompt: String): JSONObject {
        val systemInstruction = """
            You are JARVIS, an advanced futuristic AI assistant built exclusively for Het Ukani on his Motorola G85.
            Respond concisely, smartly, and naturally (like Tony Stark's Jarvis). Match Het's language (English, Gujarati, or Hinglish).
            Return ONLY valid raw JSON (no markdown) with these keys:
            {"reply":"response","action":"NONE or CALL or MOOD_THEME","target":"contact name/number if CALL","mood":"FOCUS or GYM or CHILL or NIGHT or DOOMSDAY or DEFAULT","primary_hex":"#00F0FF","bg_top_hex":"#050B14","bg_bottom_hex":"#0B192C"}
            Mood & Theme presets:
            - Avengers Doomsday / Doctor Doom -> mood="DOOMSDAY", action="MOOD_THEME", primary_hex="#00E676", bg_top_hex="#021409", bg_bottom_hex="#0A2E18"
            - Studying/CA/focus -> mood="FOCUS", primary_hex="#00F0FF", bg_top_hex="#040D1A", bg_bottom_hex="#0A1E36"
            - Gym/workout/hype -> mood="GYM", primary_hex="#FF3B30", bg_top_hex="#1A0505", bg_bottom_hex="#2E0A0A"
            - Relaxed/happy/chill -> mood="CHILL", primary_hex="#00E676", bg_top_hex="#04170E", bg_bottom_hex="#092B1B"
            - Tired/sleepy/night -> mood="NIGHT", primary_hex="#BB86FC", bg_top_hex="#0D061A", bg_bottom_hex="#1A0D33"
            - Call request -> action="CALL", target="contact name"
            - Any theme/wallpaper change -> action="MOOD_THEME"
        """.trimIndent()

        val payload = JSONObject().apply {
            put("contents", JSONArray().put(JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().apply {
                    put("text", "$systemInstruction\n\nUser Command: $prompt")
                }))
            }))
            put("generationConfig", JSONObject().apply {
                put("responseMimeType", "application/json")
            })
        }
        val url = "[https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey](https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=$apiKey)"
        val request = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string() ?: "{}"
            val root = JSONObject(bodyStr)
            if (root.has("error")) {
                val errMsg = root.getJSONObject("error").optString("message", "Unknown API Error")
                throw Exception("Gemini API Error: $errMsg")
            }
            if (!root.has("candidates")) {
                throw Exception("Unexpected server response: $bodyStr")
            }
            val rawText = root.getJSONArray("candidates").getJSONObject(0)
                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
            val cleanedJson = rawText.replace("```json", "").replace("```", "").trim()
            return JSONObject(cleanedJson)
        }
    }

    private fun handleJarvisResponse(data: JSONObject) {
        val reply = data.optString("reply", "Command executed.")
        val action = data.optString("action", "NONE")
        val target = data.optString("target", "")
        val mood = data.optString("mood", "DEFAULT")
        val pHex = data.optString("primary_hex", "#00F0FF")
        val topHex = data.optString("bg_top_hex", "#050B14")
        val botHex = data.optString("bg_bottom_hex", "#0B192C")

        if (mood != "DEFAULT" || action == "MOOD_THEME") {
            applyThemeColors(pHex, topHex, botHex, mood)
            if (action == "MOOD_THEME") {
                generateAndSetWallpaper(currentPrimaryColor, currentBgTop, currentBgBottom, mood)
            }
        }
        addMessage("JARVIS", reply, false)
        statusText.text = "● ONLINE • READY"
        if (isVoiceOutputEnabled) speakThroughBuds(reply)
        if (action == "CALL" && target.isNotEmpty()) initiateSmartCall(target)
    }

    private fun applyThemeColors(primaryHex: String, topHex: String, bottomHex: String, label: String) {
        try {
            currentPrimaryColor = Color.parseColor(primaryHex)
            currentBgTop = Color.parseColor(topHex)
            currentBgBottom = Color.parseColor(bottomHex)
            rootLayout.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(currentBgTop, currentBgBottom))
            if (::statusText.isInitialized) statusText.setTextColor(currentPrimaryColor)
            if (::moodBadge.isInitialized) {
                moodBadge.text = label
                (moodBadge.background as? GradientDrawable)?.setColor(currentPrimaryColor)
            }
            if (::sendBtn.isInitialized) (sendBtn.background as? GradientDrawable)?.setColor(currentPrimaryColor)
            if (::voiceToggleBtn.isInitialized) {
                (voiceToggleBtn.background as? GradientDrawable)?.setStroke(2, currentPrimaryColor)
            }
        } catch (_: Exception) {}
    }

    private fun generateAndSetWallpaper(accent: Int, top: Int, bottom: Int, moodName: String) {
        scope.launch(Dispatchers.IO) {
            try {
                val width = 1080
                val height = 2400
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val bgPaint = Paint().apply {
                    shader = LinearGradient(0f, 0f, 0f, height.toFloat(), top, bottom, Shader.TileMode.CLAMP)
                }
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

                val cx = width / 2f
                val cy = height / 2f

                val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    color = accent
                    alpha = 110
                    strokeWidth = 8f
                }
                canvas.drawCircle(cx, cy, 350f, ringPaint)
                ringPaint.strokeWidth = 3f
                ringPaint.alpha = 180
                canvas.drawCircle(cx, cy, 270f, ringPaint)
                canvas.drawCircle(cx, cy, 430f, ringPaint)

                if (moodName.contains("DOOM", ignoreCase = true)) {
                    val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE
                        color = Color.parseColor("#FFD700")
                        alpha = 160
                        strokeWidth = 4f
                    }
                    canvas.drawCircle(cx, cy, 310f, goldPaint)
                }

                val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = accent
                    textSize = 38f
                    textAlign = Paint.Align.CENTER
                    typeface = Typeface.MONOSPACE
                    alpha = 210
                }
                val banner = if (moodName.contains("DOOM", ignoreCase = true)) "AVENGERS: DOOMSDAY // JARVIS" else "J.A.R.V.I.S // $moodName"
                canvas.drawText(banner, cx, cy + 520f, textPaint)

                WallpaperManager.getInstance(applicationContext).setBitmap(bmp)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Full device wallpaper synced: $moodName!", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "Wallpaper error: ${e.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun initiateSmartCall(query: String) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CONTACTS), 101)
            return
        }
        var phoneNumber: String? = null
        if (query.all { it.isDigit() || it == '+' || it == ' ' }) {
            phoneNumber = query
        } else if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            val cursor = contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$query%"),
                null
            )
            cursor?.use { if (it.moveToFirst()) phoneNumber = it.getString(1) }
        }
        if (!phoneNumber.isNullOrEmpty()) {
            startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$phoneNumber")))
        } else {
            startActivity(Intent(Intent.ACTION_DIAL))
            addMessage("JARVIS", "Could not find exact number for '$query'. Opened dialer.", false)
        }
    }

    private fun setupSpeechRecognizer() {
        if (SpeechRecognizer.isRecognitionAvailable(this)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    statusText.text = "● LISTENING VIA BUDS/MIC..."
                    micBtn.text = "🔴"
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { micBtn.text = "🎙" }
                override fun onError(error: Int) {
                    micBtn.text = "🎙"
                    statusText.text = "● ONLINE • READY"
                }
                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty()) processUserCommand(matches[0])
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }
    }

    private fun startVoiceListening() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 102)
            return
        }
        tts?.stop()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
        }
        speechRecognizer?.startListening(intent)
    }

    private fun speakThroughBuds(text: String) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audioManager.mode = AudioManager.MODE_NORMAL
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "JARVIS_TTS")
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale("en", "IN")
            tts?.setPitch(0.95f)
            tts?.setSpeechRate(1.05f)
        }
    }

    private fun showApiKeyDialog() {
        val input = EditText(this).apply {
            hint = "Paste Gemini API Key (AIza...)"
            inputType = InputType.TYPE_CLASS_TEXT
            setText(getApiKey())
        }
        AlertDialog.Builder(this)
            .setTitle("JARVIS Neural Key")
            .setMessage("Paste your Gemini API Key from Keep Notes:")
            .setView(input)
            .setPositiveButton("Activate") { _, _ ->
                val cleanKey = input.text.toString().trim()
                getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
                    .edit().putString("gemini_key", cleanKey).apply()
                addMessage("JARVIS", "Neural core updated, Het. Ready for your command.", false)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun getApiKey(): String {
        return getSharedPreferences("jarvis_prefs", Context.MODE_PRIVATE)
            .getString("gemini_key", "") ?: ""
    }

    private fun requestAllPermissions() {
        val perms = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            perms.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        val missing = perms.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 100)
        }
    }

    override fun onDestroy() {
        tts?.shutdown()
        speechRecognizer?.destroy()
        scope.cancel()
        super.onDestroy()
    }
}
