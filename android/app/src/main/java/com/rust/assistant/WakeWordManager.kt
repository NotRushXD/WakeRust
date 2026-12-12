package com.rust.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.atomic.AtomicBoolean
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/**
 * Fully offline wake word detection (open source, no account, no key):
 * sherpa-onnx keyword spotting with a small zipformer model that is bundled in the app assets.
 *
 * Same public API as before: start(p) / stop() / switchTo(p) / isRunning.
 * Only the selected personality's phrase ("Hey Rust" / "Hey Kite" / "Hey Rio") is loaded.
 * The engine instance is cached, so restarting after each interaction is instant.
 */
class WakeWordManager(
    context: Context,
    private val onWake: (Personality) -> Unit,
    private val onError: (String) -> Unit = {}
) {
    private val ctx: Context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    // Only touched by the worker thread (and by release() after the worker has been joined).
    private var spotter: KeywordSpotter? = null
    private var spotterKey: String? = null

    /** One listening run. Each run has its own stop flag so an old run can never be revived by a new start(). */
    private class Run(val personality: Personality) {
        val stop = AtomicBoolean(false)
        @Volatile var thread: Thread? = null
    }

    @Volatile private var current: Run? = null

    /** Only one run may use the engine and the microphone at a time. */
    private val engineLock = Any()

    @Volatile
    var isRunning: Boolean = false
        private set

    @Volatile private var loaded: Personality? = null
    val activeWakePersonality: Personality? get() = loaded

    /** Start listening for [p]'s wake phrase. A previous run is stopped first. */
    @Synchronized
    fun start(p: Personality): Boolean {
        stop()

        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            report("Microphone permission is needed for the wake word.")
            return false
        }

        val run = Run(p)
        current = run
        loaded = p
        isRunning = true
        val t = Thread({ runLoop(run) }, "wake-word")
        t.isDaemon = true
        run.thread = t
        t.start()
        return true
    }

    /** Stop listening and free the microphone (waits briefly so SpeechRecognizer can take it). */
    @Synchronized
    fun stop() {
        val run = current
        current = null
        run?.stop?.set(true)
        val t = run?.thread
        if (t != null && t !== Thread.currentThread()) {
            try { t.join(800) } catch (_: InterruptedException) {}
        }
        isRunning = false
        loaded = null
    }

    @Synchronized
    fun switchTo(p: Personality): Boolean {
        stop()
        return start(p)
    }

    /** Stop and free the engine completely (service shutdown). */
    @Synchronized
    fun release() {
        stop()
        // wait for any run still holding the engine, then free it
        synchronized(engineLock) {
            try { spotter?.release() } catch (_: Throwable) {}
            spotter = null
            spotterKey = null
        }
    }

    // ------------------------------------------------------------------ worker

    private fun runLoop(run: Run) {
        val p = run.personality
        synchronized(engineLock) { runLocked(run, p) }
    }

    private fun runLocked(run: Run, p: Personality) {
        if (run.stop.get()) return
        var record: AudioRecord? = null
        try {
            val sp = obtainSpotter(p)
            if (run.stop.get()) return
            val stream = sp.createStream("")

            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            if (minBuf <= 0) throw IllegalStateException("Microphone is not available.")
            val bufSize = maxOf(minBuf, CHUNK * 2 * 4)
            // VOICE_RECOGNITION is the source meant for keyword spotting; fall back to MIC if it can't start.
            var rec = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                try { rec.release() } catch (_: Exception) {}
                rec = AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufSize)
            }
            record = rec
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("Microphone is busy. Close other apps that use it.")
            }
            rec.startRecording()
            Log.i(TAG, "Listening for ${p.wakePhrase}")

            val shorts = ShortArray(CHUNK)
            val floats = FloatArray(CHUNK)
            var detected = false
            var silentChunks = 0
            var warnedSilent = false
            var gain = 1f // gentle auto-gain so quiet / far speech still reaches the model

            while (!run.stop.get() && !detected) {
                val n = rec.read(shorts, 0, CHUNK)
                if (n < 0) throw IllegalStateException("Microphone read error ($n).")
                if (n == 0) continue
                var peak = 0
                for (i in 0 until n) { val a = if (shorts[i] < 0) -shorts[i].toInt() else shorts[i].toInt(); if (a > peak) peak = a }
                if (peak == 0) {
                    silentChunks++
                    if (silentChunks == 60 && !warnedSilent) { // ~6 s of pure digital silence
                        warnedSilent = true
                        main.post { onError("Microphone is silent: another app (usually Google 'Hey Google' / Assistant) is using it. Turn off Hey Google, then try again.") }
                    }
                } else silentChunks = 0
                if (peak > 600) { // ignore pure silence/noise floor
                    val target = (9000f / peak).coerceIn(1f, 6f)
                    gain += (target - gain) * 0.2f
                }
                for (i in 0 until n) floats[i] = (shorts[i] * gain / 32768f).coerceIn(-1f, 1f)
                stream.acceptWaveform(if (n == CHUNK) floats else floats.copyOf(n), SAMPLE_RATE)

                while (sp.isReady(stream)) {
                    sp.decode(stream)
                    val keyword = sp.getResult(stream).keyword
                    if (keyword.isNotBlank()) {
                        sp.reset(stream)
                        detected = true
                        break
                    }
                }
            }
            stream.release()

            if (detected && !run.stop.get()) {
                Log.i(TAG, "Wake word detected: ${p.wakePhrase}")
                main.post { onWake(p) }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Wake word error", t)
            val msg = when (t) {
                is UnsatisfiedLinkError, is NoClassDefFoundError ->
                    "Wake word engine is not available on this phone (unsupported CPU)."
                is IllegalStateException -> t.message ?: "Wake word error."
                else -> "Wake word engine could not start: ${t.message}"
            }
            // The failed spotter (if any) must not be reused
            try { spotter?.release() } catch (_: Throwable) {}
            spotter = null
            spotterKey = null
            if (current === run) isRunning = false
            if (!run.stop.get()) report(msg)
        } finally {
            try { record?.stop() } catch (_: Throwable) {}
            try { record?.release() } catch (_: Throwable) {}
        }
    }

    /**
     * Builds (or reuses) the keyword spotter for [p]. Sensitivity 0.1..0.95 maps to the
     * decoder's keyword boost and trigger threshold: higher sensitivity = easier to trigger.
     */
    private fun obtainSpotter(p: Personality): KeywordSpotter {
        val s = PersonalityManager.getSensitivity(ctx).coerceIn(0.1f, 0.95f)
        val key = "${p.name}:$s"
        val cached = spotter
        if (cached != null && key == spotterKey) return cached

        try { cached?.release() } catch (_: Throwable) {}
        spotter = null
        spotterKey = null

        val boost = 0.6f + 2.0f * s          // 0.7 -> 2.0
        val threshold = 0.5f - 0.43f * s     // 0.7 -> 0.20

        val config = KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "kws/encoder.onnx",
                    decoder = "kws/decoder.onnx",
                    joiner = "kws/joiner.onnx"
                ),
                tokens = "kws/tokens.txt",
                numThreads = 2,
                provider = "cpu"
            ),
            keywordsFile = "kws/${p.keywordsAsset}",
            keywordsScore = boost,
            keywordsThreshold = threshold
        )
        val sp = KeywordSpotter(ctx.assets, config)
        spotter = sp
        spotterKey = key
        return sp
    }

    private fun report(msg: String) {
        Log.e(TAG, msg)
        main.post { onError(msg) }
    }

    companion object {
        private const val TAG = "WakeWordManager"
        private const val SAMPLE_RATE = 16000
        private const val CHUNK = 1600 // 100 ms
    }
}
