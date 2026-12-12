package com.rust.assistant

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Foreground service that keeps the wake word alive (app closed / screen off).
 *
 * Flow:
 *   Sleep -> wake word -> stop wake word engine -> bubble + TTS greeting -> listen 10s (SpeechRecognizer)
 *   -> run command -> speak confirmation -> restart wake word engine -> Sleep
 */
class AssistantService : Service() {

    enum class Phase { SLEEPING, GREETING, LISTENING, WORKING, SPEAKING }

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()

    private lateinit var wake: WakeWordManager
    private lateinit var overlay: OverlayManager
    private lateinit var commands: CommandHandler

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeechDone: (() -> Unit)? = null

    private var recognizer: SpeechRecognizer? = null
    private var listenStartedAt = 0L
    private var gotResult = false

    private var wakeLock: PowerManager.WakeLock? = null

    @Volatile private var phase = Phase.SLEEPING
    private var testMode = false
    private var destroyed = false
    private var lastError: String? = null

    private val personality: Personality get() = PersonalityManager.getActive(this)

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate() {
        super.onCreate()
        instance = this
        running = true
        destroyed = false
        RustChannels.ensure(this)

        if (!startForegroundCompat()) return

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            PersonalityManager.setBackgroundEnabled(this, false)
            destroyed = true
            stopSelf()
            return
        }

        commands = CommandHandler(this)
        overlay = OverlayManager(this, onTap = { onBubbleTap() }, onLongPress = { onBubbleLongPress() })
        wake = WakeWordManager(this, onWake = { onWakeWord(it) }, onError = { onWakeError(it) })

        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) { main.post { finishSpeaking() } }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) { main.post { finishSpeaking() } }
                })
            }
        }

        goToSleep()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (destroyed || !::wake.isInitialized) return START_NOT_STICKY
        when (intent?.action) {
            ACTION_STOP -> {
                PersonalityManager.setBackgroundEnabled(this, false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST -> beginTest()
            else -> if (!destroyed && phase == Phase.SLEEPING && !wake.isRunning) startWakeIfAllowed()
        }
        updateNotification()
        return if (Build.VERSION.SDK_INT >= 34) START_NOT_STICKY else START_STICKY
    }

    override fun onDestroy() {
        destroyed = true
        running = false
        instance = null
        main.removeCallbacksAndMessages(null)
        try { if (::wake.isInitialized) wake.release() } catch (_: Exception) {}
        try { if (::overlay.isInitialized) overlay.destroy() } catch (_: Exception) {}
        destroyRecognizer()
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        releaseWakeLock()
        dropSleepLock()
        io.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    // ------------------------------------------------------------------ wake word

    private fun startWakeIfAllowed() {
        if (destroyed || phase != Phase.SLEEPING) return
        if (appMicBusy && !testMode) return // only while the Flutter app is actually recording
        holdSleepLock()
        val ok = wake.start(personality)
        if (ok) lastError = null
        updateNotification()
    }

    private fun onWakeError(msg: String) {
        lastError = msg
        updateNotification()
        emit("assistant_error", msg)
    }

    private fun onWakeWord(p: Personality) {
        if (destroyed || phase != Phase.SLEEPING) return
        wake.stop() // free the microphone for SpeechRecognizer + TTS
        acquireWakeLock()

        if (testMode) {
            testMode = false
            phase = Phase.SPEAKING
            overlay.update(BubbleState.SPEAKING, p)
            emit("wake_test_ok", p.wakePhrase)
            speak("Wake word works.", p) { goToSleep(); stopIfBackgroundOff() }
            return
        }
        beginInteraction(p, withGreeting = true)
    }

    private fun beginInteraction(p: Personality, withGreeting: Boolean) {
        phase = Phase.GREETING
        emitState()
        overlay.update(BubbleState.SPEAKING, p)
        updateNotification()
        if (withGreeting) speak(p.greeting, p) { startListening() }
        else startListening()
    }

    /** Called from Settings -> "Test Wake Word". Runs the wake word engine even while the app is open. */
    private fun beginTest() {
        testMode = true
        emit("wake_test_started", personality.wakePhrase)
        if (phase == Phase.SLEEPING) {
            if (!wake.isRunning) wake.start(personality)
        }
        main.postDelayed({
            if (testMode) {
                testMode = false
                emit("wake_test_timeout", "")
                if (appMicBusy && phase == Phase.SLEEPING) wake.stop()
                stopIfBackgroundOff()
            }
        }, 30_000L)
    }

    /** A test run started the service even though Background Listening is OFF: shut it down again. */
    private fun stopIfBackgroundOff() {
        if (!PersonalityManager.isBackgroundEnabled(this) && !testMode) stopSelf()
    }

    // ------------------------------------------------------------------ listening (10s)

    private fun startListening() {
        if (destroyed) return
        phase = Phase.LISTENING
        gotResult = false
        lastRecError = 0
        listenStartedAt = System.currentTimeMillis()
        overlay.update(BubbleState.LISTENING, personality)
        emitState()
        updateNotification()

        main.removeCallbacks(listenTimeout)
        main.postDelayed(listenTimeout, LISTEN_MS)
        main.postDelayed({ launchRecognizer() }, 450L) // small gap so wake word/TTS release the mic
    }

    private var lastRecError = 0

    private fun reportRecError() {
        val why = when (lastRecError) {
            SpeechRecognizer.ERROR_AUDIO -> "Microphone error: another app (Google 'Hey Google') may be using the mic."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Close the Google app / assistant and try again."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT, SpeechRecognizer.ERROR_SERVER ->
                "Speech recognition needs internet or the offline speech pack (Google > Voice > Offline speech recognition)."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT, SpeechRecognizer.ERROR_NO_MATCH, 0 -> return
            else -> "Speech recognition failed (code $lastRecError)."
        }
        emit("assistant_error", why)
    }

    private val listenTimeout = Runnable {
        if (phase == Phase.LISTENING && !gotResult) {
            destroyRecognizer()
            reportRecError()
            goToSleep()
        }
    }

    private fun launchRecognizer() {
        if (destroyed || phase != Phase.LISTENING) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            emit("assistant_error", "Speech recognition is not available on this phone.")
            goToSleep()
            return
        }
        destroyRecognizer()
        try {
            val r = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = r
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {
                    // user is talking: do not cut them off at 5s
                    main.removeCallbacks(listenTimeout)
                    main.postDelayed(listenTimeout, SPEECH_MAX_MS)
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    if (phase != Phase.LISTENING || gotResult) return
                    lastRecError = error
                    val left = LISTEN_MS - (System.currentTimeMillis() - listenStartedAt)
                    val fatal = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    if (!fatal && left > 1500L) {
                        // keep listening until the 5 second window is used
                        main.postDelayed({ launchRecognizer() }, 300L)
                    } else {
                        main.removeCallbacks(listenTimeout)
                        destroyRecognizer()
                        reportRecError()
                        goToSleep()
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (phase != Phase.LISTENING || gotResult) return
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull { !it.isNullOrBlank() }
                    if (text == null) {
                        onError(SpeechRecognizer.ERROR_NO_MATCH)
                        return
                    }
                    gotResult = true
                    main.removeCallbacks(listenTimeout)
                    destroyRecognizer()
                    runCommand(text)
                }
            })

            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, PersonalityManager.getLang(this@AssistantService))
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
            }
            r.startListening(i)
        } catch (e: Exception) {
            destroyRecognizer()
            goToSleep()
        }
    }

    private fun destroyRecognizer() {
        try { recognizer?.cancel() } catch (_: Exception) {}
        try { recognizer?.destroy() } catch (_: Exception) {}
        recognizer = null
    }

    // ------------------------------------------------------------------ doing the task

    private fun runCommand(text: String) {
        val p = personality
        phase = Phase.WORKING
        overlay.update(BubbleState.WORKING, p)
        emit("assistant_heard", text)
        emitState()
        io.execute {
            val result = try { commands.handle(text, p) }
            catch (e: Exception) { CommandResult("Sorry, something went wrong.", ok = false) }
            main.post { if (!destroyed) afterCommand(result, p) }
        }
    }

    private fun afterCommand(r: CommandResult, p: Personality) {
        phase = Phase.SPEAKING
        overlay.update(BubbleState.SPEAKING, p)
        emitState()
        val line = when {
            r.sleep || !r.ok || r.info -> r.reply
            else -> "${r.reply} ${p.confirmation}"
        }
        speak(line, p) { goToSleep() }
    }

    // ------------------------------------------------------------------ sleep

    private fun goToSleep(keepSpeech: Boolean = false) {
        if (destroyed) return
        main.removeCallbacks(listenTimeout)
        pendingSpeechDone = null
        destroyRecognizer()
        if (!keepSpeech) try { tts?.stop() } catch (_: Exception) {}
        phase = Phase.SLEEPING
        releaseWakeLock()
        overlay.update(BubbleState.SLEEPING, personality)
        emitState()
        updateNotification()
        main.postDelayed({ startWakeIfAllowed() }, 300L) // let TTS/recognizer release the mic first
    }

    // ------------------------------------------------------------------ bubble

    private fun onBubbleTap() {
        when (phase) {
            Phase.SLEEPING -> {
                wake.stop()
                acquireWakeLock()
                beginInteraction(personality, withGreeting = false) // "tap = listen again"
            }
            Phase.LISTENING -> startListening()
            else -> {}
        }
    }

    private fun onBubbleLongPress() {
        speakNow(personality.sleepLine)
        goToSleep(keepSpeech = true)
    }

    // ------------------------------------------------------------------ personality / settings changes

    private fun applyPersonalityChange() {
        val p = personality
        updateNotification()
        if (phase == Phase.SLEEPING) {
            overlay.update(BubbleState.SLEEPING, p)
            wake.stop()
            main.postDelayed({ startWakeIfAllowed() }, 200L)
        } else {
            overlay.update(
                when (phase) {
                    Phase.LISTENING -> BubbleState.LISTENING
                    Phase.WORKING -> BubbleState.WORKING
                    else -> BubbleState.SPEAKING
                }, p
            )
        }
    }

    private fun applyBubbleSettingChange() {
        val s = when (phase) {
            Phase.SLEEPING -> BubbleState.SLEEPING
            Phase.LISTENING -> BubbleState.LISTENING
            Phase.WORKING -> BubbleState.WORKING
            else -> BubbleState.SPEAKING
        }
        overlay.update(s, personality)
    }

    // ------------------------------------------------------------------ TTS

    private fun configureVoice(p: Personality) {
        val t = tts ?: return
        try {
            t.setPitch(p.pitch)
            t.setSpeechRate(p.speechRate)
            val lang = Locale.forLanguageTag(PersonalityManager.getLang(this))
            val voices = t.voices?.filter { it.locale.language == lang.language && !it.isNetworkConnectionRequired }
                ?: emptyList()
            val wanted = if (p.preferFemaleVoice) "female" else "male"
            val pick = voices.firstOrNull { it.name.contains(wanted, true) && (wanted == "female" || !it.name.contains("female", true)) }
            if (pick != null) t.voice = pick
        } catch (_: Exception) {}
    }

    private fun speak(text: String, p: Personality, done: () -> Unit) {
        pendingSpeechDone = done
        val t = tts
        if (!ttsReady || t == null) {
            main.postDelayed({ finishSpeaking() }, 400L)
            return
        }
        configureVoice(p)
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "u_" + System.nanoTime())
        // safety net so we never hang if TTS callbacks are lost
        main.postDelayed({ if (pendingSpeechDone === done) finishSpeaking() }, 12_000L)
    }

    private fun speakNow(text: String) {
        val t = tts ?: return
        if (!ttsReady) return
        configureVoice(personality)
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "n_" + System.nanoTime())
    }

    private fun finishSpeaking() {
        val cb = pendingSpeechDone
        pendingSpeechDone = null
        cb?.invoke()
    }

    // ------------------------------------------------------------------ notification

    private fun buildNotification(): Notification {
        val p = personality
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val stopPi = PendingIntent.getService(
            this, 10, Intent(this, AssistantService::class.java).setAction(ACTION_STOP), flags
        )
        val openPi = PendingIntent.getActivity(this, 11, Intent(this, MainActivity::class.java), flags)
        val text = lastError ?: when (phase) {
            Phase.SLEEPING -> p.statusSleeping
            Phase.LISTENING -> "Listening..."
            Phase.WORKING -> "Working on it..."
            else -> "Speaking..."
        }
        return NotificationCompat.Builder(this, RustChannels.SERVICE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(p.notificationText)
            .setContentText(text)
            .setColor(p.color)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Turn Off", stopPi)
            .build()
    }

    /** Returns false if the service had to give up (e.g. Android 14 blocks a mic service started from boot). */
    private fun startForegroundCompat(): Boolean {
        val n = buildNotification()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(FOREGROUND_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            } else {
                startForeground(FOREGROUND_ID, n)
            }
            true
        } catch (e: Exception) {
            // Satisfy the 5-second foreground rule, then stop. The setting stays ON so the
            // service starts again the next time the app is opened.
            try { startForeground(FOREGROUND_ID, n) } catch (_: Exception) {}
            destroyed = true
            stopSelf()
            false
        }
    }

    private fun updateNotification() {
        try {
            (getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(FOREGROUND_ID, buildNotification())
        } catch (_: Exception) {}
    }

    // ------------------------------------------------------------------ helpers

    private var sleepLock: PowerManager.WakeLock? = null

    /** Keeps the CPU awake so the wake word still works with the screen off / phone locked. */
    private fun holdSleepLock() {
        try {
            if (sleepLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            sleepLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rust:wakeword").apply { setReferenceCounted(false); acquire() }
        } catch (_: Exception) {}
    }

    private fun dropSleepLock() {
        try { if (sleepLock?.isHeld == true) sleepLock?.release() } catch (_: Exception) {}
        sleepLock = null
    }

    private fun acquireWakeLock() {
        try {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rust:assistant").apply { acquire(60_000L) }
        } catch (_: Exception) {}
    }

    private fun releaseWakeLock() {
        try { if (wakeLock?.isHeld == true) wakeLock?.release() } catch (_: Exception) {}
        wakeLock = null
    }

    private fun emitState() = emit("assistant_state", phase.name)

    private fun emit(type: String, payload: String) {
        try { RustNativeBridge.emitEvent(type, payload) } catch (_: Exception) {}
    }

    // ------------------------------------------------------------------ static API (used by Flutter bridge / boot / activity)

    companion object {
        const val ACTION_STOP = "com.rust.assistant.ASSISTANT_STOP"
        const val ACTION_TEST = "com.rust.assistant.ASSISTANT_TEST"
        private const val FOREGROUND_ID = 90422
        private const val LISTEN_MS = 5_000L        // silence window after wake, then back to sleep
        private const val SPEECH_MAX_MS = 15_000L   // once the user starts talking

        @Volatile private var running = false
        @Volatile private var appForeground = false
        @Volatile private var appMicBusy = false
        @Volatile private var instance: AssistantService? = null

        @JvmStatic fun isRunning(): Boolean = running

        @JvmStatic fun hasMic(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

        /** Start the service (needs RECORD_AUDIO). Safe to call repeatedly. */
        @JvmStatic fun start(ctx: Context, action: String? = null) {
            if (!hasMic(ctx)) return
            try {
                val i = Intent(ctx, AssistantService::class.java)
                if (action != null) i.action = action
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (_: Exception) {}
        }

        @JvmStatic fun startIfEnabled(ctx: Context) {
            if (PersonalityManager.isBackgroundEnabled(ctx)) start(ctx)
        }

        /**
         * After a phone restart. Android 11+ only lets a microphone service start from the background
         * if the app may draw over other apps, so skip quietly otherwise (it starts when the app is opened).
         */
        @JvmStatic fun startIfEnabledFromBoot(ctx: Context) {
            if (!PersonalityManager.isBackgroundEnabled(ctx)) return
            if (Build.VERSION.SDK_INT >= 30 && !Settings.canDrawOverlays(ctx)) return
            start(ctx)
        }

        @JvmStatic fun stop(ctx: Context) {
            PersonalityManager.setBackgroundEnabled(ctx, false)
            try { ctx.stopService(Intent(ctx, AssistantService::class.java)) } catch (_: Exception) {}
        }

        /** Personality changed: stop the old wake word engine and start the one for the new personality. */
        @JvmStatic fun onPersonalityChanged() {
            instance?.let { s -> s.main.post { s.applyPersonalityChange() } }
        }

        /** Bubble / sleep-dot toggle changed. */
        @JvmStatic fun onBubbleSettingsChanged() {
            instance?.let { s -> s.main.post { s.applyBubbleSettingChange() } }
        }

        /** Sensitivity changed: rebuild the wake word engine. */
        @JvmStatic fun onWakeConfigChanged() {
            instance?.let { s -> s.main.post { s.applyPersonalityChange() } }
        }

        /** Visibility only; the wake engine keeps listening while the app is open. */
        @JvmStatic fun setAppForeground(fg: Boolean) {
            appForeground = fg
        }

        /** Flutter's own speech recogniser is using the mic: pause the wake engine meanwhile. */
        @JvmStatic fun setAppMicBusy(busy: Boolean) {
            appMicBusy = busy
            val s = instance ?: return
            s.main.post {
                if (s.phase != Phase.SLEEPING || s.destroyed) return@post
                if (busy && !s.testMode) s.wake.stop() else if (!busy) s.startWakeIfAllowed()
            }
        }

        /** Settings -> Test Wake Word. */
        @JvmStatic fun testWakeWord(ctx: Context) {
            val s = instance
            if (s != null) s.main.post { s.beginTest() } else start(ctx, ACTION_TEST)
        }
    }
}
