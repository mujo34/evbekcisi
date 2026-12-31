package com.evbekcisi

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.util.Size
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.GridLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.evbekcisi.databinding.ActivityMainBinding
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private enum class State { IDLE, EXIT_DELAY, ARMED, ENTRY_DELAY, ALARM, DISARM_PROMPT }

    private lateinit var b: ActivityMainBinding
    private lateinit var prefs: Settings
    private lateinit var siren: SirenPlayer
    private lateinit var motionDetector: MotionDetector

    private val handler = Handler(Looper.getMainLooper())
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private val ioExecutor = Executors.newSingleThreadExecutor()

    private var state = State.IDLE
    private var countdown: CountDownTimer? = null

    private var cameraProvider: ProcessCameraProvider? = null
    private var imageCapture: ImageCapture? = null
    private var camReady = false

    private val pinBuffer = StringBuilder()
    private var loading = true
    private var settingsOpen = false

    private val clockTick = object : Runnable {
        override fun run() {
            b.clockText.text = DateFormat.format("HH:mm:ss", System.currentTimeMillis()).toString()
            b.dateText.text = java.text.SimpleDateFormat("d MMMM yyyy EEEE", java.util.Locale("tr", "TR")).format(java.util.Date())
            handler.postDelayed(this, 1000L)
        }
    }

    private val weatherTick = object : Runnable {
        override fun run() {
            Thread { fetchWeather() }.start()
            handler.postDelayed(this, 15 * 60 * 1000L)
        }
    }

    private fun fetchWeather() {
        try {
            val spot = Extras.coords(this)
            val url = java.net.URL("http://api.open-meteo.com/v1/forecast?latitude=${spot.second}&longitude=${spot.third}&current=temperature_2m,weather_code")
            val c = url.openConnection()
            c.connectTimeout = 10000
            c.readTimeout = 10000
            val now = org.json.JSONObject(c.getInputStream().bufferedReader().use { it.readText() }).getJSONObject("current")
            val temp = Math.round(now.getDouble("temperature_2m"))
            val (icon, label) = when (now.getInt("weather_code")) {
                0 -> "☀" to "Güneşli"
                1, 2 -> "⛅" to "Parçalı bulutlu"
                3 -> "☁" to "Bulutlu"
                45, 48 -> "🌫" to "Sisli"
                in 51..64, 66, 67, 80, 81 -> "🌧" to "Yağmurlu"
                65, 82, in 95..99 -> "⛈" to "Sağanak yağışlı"
                in 71..77, 85, 86 -> "❄" to "Karlı"
                else -> "☁" to "Bulutlu"
            }
            handler.post {
                b.weatherText.text = "$icon $temp °C"
                b.conditionText.text = label
            }
        } catch (e: Exception) {
            handler.post { b.conditionText.text = "Hava durumu alınamadı" }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        prefs = Settings(this)
        siren = SirenPlayer(this)
        motionDetector = MotionDetector({ prefs.sensitivity }, {
            handler.post { handleMotion() }
        })

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildPinPad()
        bindUi()
        b.darkButton.setOnClickListener {
            b.blackView.visibility = View.VISIBLE
            setBrightness(0.01f)
        }
        b.blackView.setOnClickListener {
            b.blackView.visibility = View.GONE
            setBrightness(-1f)
        }
        handler.post(weatherTick)
        Extras.setup(this) { Thread { fetchWeather() }.start() }
        loadPrefs()
        showState(State.IDLE)
        ensureCameraPermission()
    }

    // ---------------------------------------------------------------- kamera

    private fun ensureCameraPermission() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 100)
            b.statusText.text = "Kamera izni bekleniyor"
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != 100) return
        if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            startCamera()
        } else {
            b.statusText.text = "Kamera izni verilmedi"
            toast("Kamera izni olmadan uygulama çalışmaz")
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                bindUseCases(provider)
            } catch (t: Throwable) {
                b.statusText.text = "Kamera başlatılamadı"
                toast("Kamera başlatılamadı: " + t.message)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bindUseCases(provider: ProcessCameraProvider) {
        try {
            provider.unbindAll()
            val selector = if (prefs.lensFacing == Settings.LENS_FRONT) {
                CameraSelector.DEFAULT_FRONT_CAMERA
            } else {
                CameraSelector.DEFAULT_BACK_CAMERA
            }

            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(b.previewView.surfaceProvider)

            val capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                .build()

            val analysis = ImageAnalysis.Builder()
                .setTargetResolution(Size(320, 240))
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(analysisExecutor, motionDetector)

            provider.bindToLifecycle(this, selector, preview, capture, analysis)
            imageCapture = capture
            camReady = true
            b.statusText.text = "Kamera hazır · " +
                if (prefs.lensFacing == Settings.LENS_FRONT) "ön" else "arka"
            updateHomeInfo()
        } catch (t: Throwable) {
            camReady = false
            b.statusText.text = "Kamera bağlanamadı"
            toast("Kamera bağlanamadı: " + t.message)
        }
    }

    private fun rebindCamera() {
        val provider = cameraProvider ?: return
        bindUseCases(provider)
    }

    // ------------------------------------------------------------- senaryo

    private fun startArming() {
        if (!camReady) {
            toast("Kamera henüz hazır değil")
            startCamera()
            return
        }
        settingsOpen = false
        motionDetector.reset()
        showState(State.EXIT_DELAY)
        startCountdown(
            prefs.exitDelaySec,
            onTick = { sec -> b.armedCountdown.text = "T-${sec} SN" },
            onFinish = { showState(State.ARMED) }
        )
    }

    private fun handleMotion() {
        if (state != State.ARMED) return
        takeSnapshot("hareket")
        showState(State.ENTRY_DELAY)
        startCountdown(
            prefs.entryDelaySec,
            onTick = { sec -> b.pinTitle.text = "ŞİFRE · ${sec}SN" },
            onFinish = { startAlarm() }
        )
    }

    private fun startAlarm() {
        showState(State.ALARM)
        siren.start()
        takeSnapshot("alarm")
        if (prefs.hasTelegram()) {
            val token = prefs.telegramToken
            val chat = prefs.telegramChatId
            val message = "Ev Bekçisi: alarm çalıyor · " + timestamp()
            if (Extras.flag(this, "message")) ioExecutor.execute { TelegramClient.sendMessage(token, chat, message) }
        }
    }

    private fun promptDisarm() {
        if (state != State.ARMED) return
        showState(State.DISARM_PROMPT)
        startCountdown(
            60,
            onTick = { sec -> b.pinTitle.text = "ŞİFRE · ${sec}SN" },
            onFinish = { showState(State.ARMED) }
        )
    }

    private fun startCountdown(seconds: Int, onTick: (Int) -> Unit, onFinish: () -> Unit) {
        countdown?.cancel()
        val timer = object : CountDownTimer(seconds * 1000L, 1000L) {
            override fun onTick(millisUntilFinished: Long) {
                onTick(((millisUntilFinished + 999) / 1000).toInt())
            }

            override fun onFinish() {
                countdown = null
                onFinish()
            }
        }
        countdown = timer
        timer.start()
    }

    private fun showState(newState: State) {
        state = newState

        motionDetector.enabled = newState == State.ARMED

        pinBuffer.setLength(0)
        updatePinDots()

        when (newState) {
            State.IDLE -> {
                siren.stop()
                setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
                b.armedCountdown.text = ""
                updateHomeInfo()
            }
            State.EXIT_DELAY -> {
                setBrightness(0.45f)
                b.armedPanel.setBackgroundColor(0x99101828.toInt())
                b.armedTitle.text = "ÇIKIŞ GECİKMESİ"
                b.armedTitle.setTextColor(ContextCompat.getColor(this, R.color.accent))
                b.armedCountdown.setTextColor(ContextCompat.getColor(this, R.color.text))
            }
            State.ARMED -> {
                motionDetector.reset()
                b.armedPanel.setBackgroundColor(0x00000000)
                setBrightness(0.01f)
                b.armedTitle.text = ""
                b.armedCountdown.text = ""
                updateHomeInfo()
            }
            State.ENTRY_DELAY -> {
                setBrightness(0.7f)
                b.pinTitle.text = "ŞİFRE"
                b.pinTitle.setTextColor(ContextCompat.getColor(this, R.color.accent))
            }
            State.ALARM -> {
                setBrightness(1.0f)
                b.pinTitle.text = "ALARM"
                b.pinTitle.setTextColor(ContextCompat.getColor(this, R.color.danger))
            }
            State.DISARM_PROMPT -> {
                setBrightness(0.7f)
                b.pinTitle.text = "ŞİFRE"
                b.pinTitle.setTextColor(ContextCompat.getColor(this, R.color.accent))
            }
        }

        applyPanels()
    }

    private fun applyPanels() {
        val idle = state == State.IDLE

        b.homePanel.visibility = if (idle && !settingsOpen) View.VISIBLE else View.GONE
        b.settingsPanel.visibility = if (idle && settingsOpen) View.VISIBLE else View.GONE
        b.armedPanel.visibility =
            if (state == State.EXIT_DELAY || state == State.ARMED) View.VISIBLE else View.GONE
        b.pinPanel.visibility =
            if (state == State.ENTRY_DELAY || state == State.ALARM ||
                state == State.DISARM_PROMPT
            ) View.VISIBLE else View.GONE
        b.cancelArmButton.visibility =
            if (state == State.EXIT_DELAY) View.VISIBLE else View.GONE

        val dark = state == State.ARMED || state == State.ALARM || state == State.DISARM_PROMPT
        b.previewCover.visibility = if (dark && !prefs.showPreview) View.VISIBLE else View.GONE

        applyImmersive(state == State.ARMED)

        if (!idle) hideKeyboard()
    }

    private fun updateHomeInfo() {
        b.homeCameraValue.text = if (prefs.lensFacing == Settings.LENS_FRONT) "ÖN" else "ARKA"
        b.homeSensValue.text = prefs.sensitivity.toString()
        b.homeExitValue.text = prefs.exitDelaySec.toString() + " SN"

        val telegramReady = prefs.hasTelegram()
        b.homeTelegramValue.text = if (telegramReady) "BAĞLI" else "KAPALI"
        b.homeTelegramValue.setTextColor(
            ContextCompat.getColor(
                this,
                if (telegramReady) R.color.accent else R.color.textDim
            )
        )

        b.homeStatus.text = when {
            !camReady -> "Kamera bekleniyor"
            state == State.ARMED -> "Alarm kurulu"
            state == State.EXIT_DELAY -> "Kuruluyor"
            else -> "Beklemede"
        }
    }

    private fun setBrightness(value: Float) {
        val attrs = window.attributes
        attrs.screenBrightness = value
        window.attributes = attrs
    }

    @Suppress("DEPRECATION")
    private fun applyImmersive(on: Boolean) {
        window.decorView.systemUiVisibility = if (on) {
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        } else {
            View.SYSTEM_UI_FLAG_VISIBLE
        }
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(b.root.windowToken, 0)
        currentFocus?.clearFocus()
        b.root.requestFocus()
    }

    // ----------------------------------------------------------- şifre paneli

    private fun buildPinPad() {
        b.pinGrid.removeAllViews()
        val landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val size = dp(if (landscape) 50 else 66)
        val labels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "⌫", "0", "✓")
        for (label in labels) {
            val key = TextView(this)
            key.text = label
            key.gravity = Gravity.CENTER
            key.textSize = 20f
            key.setTextColor(ContextCompat.getColor(this, R.color.text))
            key.setBackgroundResource(R.drawable.bg_key)
            key.isClickable = true
            key.isFocusable = true
            val params = GridLayout.LayoutParams()
            params.width = size
            params.height = size
            params.setMargins(dp(3), dp(3), dp(3), dp(3))
            key.layoutParams = params
            key.setOnClickListener { onPinKey(label) }
            b.pinGrid.addView(key)
        }
    }

    private fun onPinKey(key: String) {
        when (key) {
            "⌫" -> if (pinBuffer.isNotEmpty()) pinBuffer.setLength(pinBuffer.length - 1)
            "✓" -> {
                updatePinDots()
                submitPin()
                return
            }
            else -> if (pinBuffer.length < 8) pinBuffer.append(key)
        }
        updatePinDots()
        if (pinBuffer.length == prefs.pinLength) submitPin()
    }

    private fun updatePinDots() {
        val sb = StringBuilder()
        for (i in 0 until pinBuffer.length) sb.append("● ")
        b.pinDots.text = sb.toString().trim()
    }

    private fun submitPin() {
        val entered = pinBuffer.toString()
        if (entered.isEmpty()) return
        if (prefs.checkPin(entered)) {
            pinBuffer.setLength(0)
            updatePinDots()
            countdown?.cancel()
            countdown = null
            showState(State.IDLE)
            toast("Alarm kapatıldı")
        } else {
            pinBuffer.setLength(0)
            updatePinDots()
            toast("Yanlış şifre")
        }
    }

    // -------------------------------------------------------------- fotoğraf

    private fun takeSnapshot(reason: String) {
        val capture = imageCapture ?: return
        capture.targetRotation = windowManager.defaultDisplay.rotation
        val dir = File(filesDir, "olaylar")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "olay_" + System.currentTimeMillis() + "_" + reason + ".jpg")
        val options = ImageCapture.OutputFileOptions.Builder(file).build()
        capture.takePicture(
            options,
            ContextCompat.getMainExecutor(this),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    Extras.upright(file)
                    uploadSnapshot(file, reason)
                }

                override fun onError(exception: ImageCaptureException) {
                    // kamera meşgulse sessizce geç
                }
            }
        )
    }

    private fun uploadSnapshot(file: File, reason: String) {
        if (!prefs.hasTelegram()) return
        val token = prefs.telegramToken
        val chat = prefs.telegramChatId
        val caption = "Ev Bekçisi · $reason · " + timestamp()
        ioExecutor.execute { TelegramClient.sendPhoto(token, chat, file, caption) }
    }

    private fun timestamp(): String =
        DateFormat.format("dd.MM.yyyy HH:mm:ss", System.currentTimeMillis()).toString()

    // ------------------------------------------------------------------- UI

    private fun bindUi() {
        b.activateButton.setOnClickListener { startArming() }

        b.openSettingsButton.setOnClickListener {
            settingsOpen = true
            hideKeyboard()
            applyPanels()
        }

        b.backButton.setOnClickListener {
            settingsOpen = false
            hideKeyboard()
            loadPrefs()
            updateHomeInfo()
            applyPanels()
        }

        b.cancelArmButton.setOnClickListener {
            countdown?.cancel()
            countdown = null
            showState(State.IDLE)
        }

        b.armedPanel.setOnClickListener { promptDisarm() }

        b.radioCamera.setOnCheckedChangeListener { _, checkedId ->
            if (loading) return@setOnCheckedChangeListener
            prefs.lensFacing =
                if (checkedId == R.id.radioFront) Settings.LENS_FRONT else Settings.LENS_BACK
            rebindCamera()
            updateHomeInfo()
        }

        b.exitDelaySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = 5 + progress * 5
                b.exitDelayLabel.text = "Çıkış gecikmesi: $value sn"
                if (!loading) {
                    prefs.exitDelaySec = value
                    updateHomeInfo()
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        b.entryDelaySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val value = 3 + progress
                b.entryDelayLabel.text = "Şifre süresi: $value sn"
                if (!loading) prefs.entryDelaySec = value
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        b.sensSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                b.sensLabel.text = "Hareket hassasiyeti: $progress"
                if (!loading) {
                    prefs.sensitivity = progress
                    updateHomeInfo()
                }
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}

            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        b.savePinButton.setOnClickListener {
            if (!prefs.checkPin(b.oldPinInput.text.toString())) {
                toast("Eski şifre yanlış")
                return@setOnClickListener
            }
            if (b.pinInput.text.toString().trim() != b.pinRepeatInput.text.toString().trim()) {
                toast("Yeni şifreler aynı değil")
                return@setOnClickListener
            }
            val pin = b.pinInput.text.toString().trim()
            if (pin.length < 4 || pin.length > 8 || !pin.all { it.isDigit() }) {
                toast("Şifre 4 ile 8 rakam arasında olmalı")
                return@setOnClickListener
            }
            prefs.setPin(pin)
            b.oldPinInput.setText("")
            b.pinInput.setText("")
            b.pinRepeatInput.setText("")
            hideKeyboard()
            toast("Şifre kaydedildi")
        }

        b.saveTelegramButton.setOnClickListener {
            prefs.telegramToken = b.tokenInput.text.toString()
            prefs.telegramChatId = b.chatInput.text.toString()
            updateHomeInfo()
            toast(if (prefs.hasTelegram()) "Telegram ayarları kaydedildi" else "Token ve chat ID gerekli")
        }

        b.testTelegramButton.setOnClickListener {
            prefs.telegramToken = b.tokenInput.text.toString()
            prefs.telegramChatId = b.chatInput.text.toString()
            updateHomeInfo()
            if (!prefs.hasTelegram()) {
                toast("Önce token ve chat ID girin")
                return@setOnClickListener
            }
            toast("Test mesajı gönderiliyor")
            val token = prefs.telegramToken
            val chat = prefs.telegramChatId
            ioExecutor.execute {
                val ok = TelegramClient.sendMessage(token, chat, "Ev Bekçisi test mesajı")
                handler.post {
                    toast(if (ok) "Test mesajı gitti" else "Gönderilemedi, bilgileri kontrol edin")
                }
            }
        }

        b.showPreviewSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (loading) return@setOnCheckedChangeListener
            prefs.showPreview = isChecked
            applyPanels()
        }
    }

    private fun loadPrefs() {
        loading = true

        if (prefs.lensFacing == Settings.LENS_FRONT) {
            b.radioFront.isChecked = true
        } else {
            b.radioBack.isChecked = true
        }

        b.exitDelaySeek.progress = ((prefs.exitDelaySec - 5) / 5).coerceIn(0, 23)
        b.exitDelayLabel.text = "Çıkış gecikmesi: ${5 + b.exitDelaySeek.progress * 5} sn"

        b.entryDelaySeek.progress = (prefs.entryDelaySec - 3).coerceIn(0, 57)
        b.entryDelayLabel.text = "Şifre süresi: ${3 + b.entryDelaySeek.progress} sn"

        b.sensSeek.progress = prefs.sensitivity.coerceIn(0, 100)
        b.sensLabel.text = "Hareket hassasiyeti: ${b.sensSeek.progress}"

        b.tokenInput.setText(prefs.telegramToken)
        b.chatInput.setText(prefs.telegramChatId)
        b.showPreviewSwitch.isChecked = prefs.showPreview

        loading = false
        updateHomeInfo()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    // -------------------------------------------------------------- yaşam döngüsü

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: android.content.Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == Extras.PICK) Extras.picked(this, data)
        if (requestCode == Extras.SOUND) Extras.pickedSound(this, data)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buildPinPad()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(clockTick)
        handler.post(clockTick)
        updateHomeInfo()
    }

    override fun onPause() {
        handler.removeCallbacks(clockTick)
        super.onPause()
    }

    override fun onBackPressed() {
        if (state == State.IDLE) {
            if (settingsOpen) {
                settingsOpen = false
                hideKeyboard()
                loadPrefs()
                updateHomeInfo()
                applyPanels()
            } else {
                super.onBackPressed()
            }
        } else {
            toast("Önce şifreyi girin")
        }
    }

    override fun onDestroy() {
        countdown?.cancel()
        handler.removeCallbacksAndMessages(null)
        siren.stop()
        cameraProvider?.unbindAll()
        analysisExecutor.shutdown()
        ioExecutor.shutdown()
        super.onDestroy()
    }
}
