package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

private const val TAG = "OratorAudioPlayer"

fun sanitizeArabicSpeech(text: String): String {
    return text
        .replace(Regex("\\bAI\\s+Agents?\\b", RegexOption.IGNORE_CASE), "الوُكَلاءِ الأَذْكِياء")
        .replace(Regex("\\bAI\\b", RegexOption.IGNORE_CASE), "الذَّكاءُ الِاصْطِناعِيّ")
        .replace(Regex("\\bLLMs?\\b", RegexOption.IGNORE_CASE), "النَّماذِجُ اللُّغَوِيَّة")
        .replace(Regex("\\bRAG\\b", RegexOption.IGNORE_CASE), "تِقْنِيَّةُ الِاسْتِرْجاعِ المُعَزَّز")
        .replace(Regex("\\bTokens?\\b", RegexOption.IGNORE_CASE), "الوَحَداتُ النَّصِّيَّة")
        .replace(Regex("\\bMCP\\b", RegexOption.IGNORE_CASE), "بْروتوكولُ رَبْطِ الأَدَوات")
        .replace(Regex("\\bAPI\\b", RegexOption.IGNORE_CASE), "واجِهَةُ البَرْمَجَة")
        .replace("(", " ")
        .replace(")", " ")
        .replace("«", " ")
        .replace("»", " ")
        .replace("\"", " ")
        .replace("'", " ")
        .replace(Regex("\\s+"), " ")
        .trim()
}

fun ensureWavBytes(
    audioBytes: ByteArray,
    sampleRateHz: Int = 24_000,
    channels: Int = 1,
    bitsPerSample: Int = 16
): ByteArray {
    if (audioBytes.size >= 12 &&
        audioBytes[0] == 'R'.code.toByte() &&
        audioBytes[1] == 'I'.code.toByte() &&
        audioBytes[2] == 'F'.code.toByte() &&
        audioBytes[3] == 'F'.code.toByte()
    ) {
        return audioBytes
    }

    val byteRate = sampleRateHz * channels * bitsPerSample / 8
    val blockAlign = channels * bitsPerSample / 8
    val dataSize = audioBytes.size
    val riffChunkSize = 36 + dataSize

    val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
        put("RIFF".toByteArray(Charsets.US_ASCII))
        putInt(riffChunkSize)
        put("WAVE".toByteArray(Charsets.US_ASCII))
        put("fmt ".toByteArray(Charsets.US_ASCII))
        putInt(16) // PCM subchunk size
        putShort(1.toShort()) // AudioFormat = 1 (PCM)
        putShort(channels.toShort())
        putInt(sampleRateHz)
        putInt(byteRate)
        putShort(blockAlign.toShort())
        putShort(bitsPerSample.toShort())
        put("data".toByteArray(Charsets.US_ASCII))
        putInt(dataSize)
    }.array()

    return ByteArrayOutputStream(44 + dataSize).apply {
        write(header)
        write(audioBytes)
    }.toByteArray()
}

class OratorWavePlayer(private val context: Context) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private var mediaPlayer: MediaPlayer? = null
    private var isPrepared = false
    private var toggleSlot = false

    private val cacheFiles = listOf(
        File(context.cacheDir, "orator_scene_a.wav"),
        File(context.cacheDir, "orator_scene_b.wav")
    )

    suspend fun playAndAwait(
        wavBytes: ByteArray,
        shouldStartImmediately: Boolean,
        initiallyMuted: Boolean
    ): Boolean {
        stopAndRelease()

        val tempFile = withContext(Dispatchers.IO) {
            toggleSlot = !toggleSlot
            val target = cacheFiles[if (toggleSlot) 0 else 1]
            target.writeBytes(wavBytes)
            target
        }

        return suspendCancellableCoroutine { continuation ->
            val player = MediaPlayer()
            var settled = false

            fun settle(result: Boolean) {
                if (!settled) {
                    settled = true
                    releaseSpecific(player)
                    if (continuation.isActive) {
                        continuation.resume(result)
                    }
                }
            }

            synchronized(lock) {
                mediaPlayer = player
                isPrepared = false
            }

            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )

            player.setOnPreparedListener { mp ->
                synchronized(lock) {
                    if (mediaPlayer !== mp || settled) {
                        releaseSpecific(mp)
                        return@setOnPreparedListener
                    }
                    isPrepared = true
                    val volume = if (initiallyMuted) 0f else 1f
                    runCatching { mp.setVolume(volume, volume) }
                    if (shouldStartImmediately) {
                        runCatching { mp.start() }
                            .onFailure {
                                Log.e(TAG, "Failed to start MediaPlayer", it)
                                settle(false)
                            }
                    }
                }
            }

            player.setOnCompletionListener {
                settle(true)
            }

            player.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "MediaPlayer error what=$what extra=$extra")
                settle(false)
                true
            }

            continuation.invokeOnCancellation {
                releaseSpecific(player)
            }

            try {
                player.setDataSource(tempFile.absolutePath)
                player.prepareAsync()
            } catch (e: CancellationException) {
                releaseSpecific(player)
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to prepare MediaPlayer", e)
                settle(false)
            }
        }
    }

    fun setPaused(paused: Boolean) {
        val action = Runnable {
            synchronized(lock) {
                val mp = mediaPlayer ?: return@Runnable
                if (!isPrepared) return@Runnable
                runCatching {
                    if (paused && mp.isPlaying) {
                        mp.pause()
                    } else if (!paused && !mp.isPlaying) {
                        mp.start()
                    }
                }.onFailure {
                    Log.w(TAG, "Failed to update pause state=$paused", it)
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }

    fun setMuted(muted: Boolean) {
        val action = Runnable {
            synchronized(lock) {
                val mp = mediaPlayer ?: return@Runnable
                if (!isPrepared) return@Runnable
                val volume = if (muted) 0f else 1f
                runCatching { mp.setVolume(volume, volume) }
                    .onFailure { Log.w(TAG, "Failed to set volume", it) }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action.run()
        } else {
            mainHandler.post(action)
        }
    }

    fun stopAndRelease() {
        synchronized(lock) {
            val mp = mediaPlayer
            mediaPlayer = null
            isPrepared = false
            if (mp != null) {
                runCatching {
                    if (mp.isPlaying) mp.stop()
                }
                runCatching { mp.release() }
            }
        }
    }

    fun cleanup() {
        stopAndRelease()
        cacheFiles.forEach { file ->
            runCatching {
                if (file.exists()) file.delete()
            }
        }
    }

    private fun releaseSpecific(target: MediaPlayer) {
        synchronized(lock) {
            if (mediaPlayer === target) {
                mediaPlayer = null
                isPrepared = false
            }
            runCatching {
                if (target.isPlaying) target.stop()
            }
            runCatching { target.release() }
        }
    }
}

class FallbackArabicTtsController(
    context: Context,
    private val onReadyChanged: (Boolean) -> Unit
) {
    private var ttsEngine: TextToSpeech? = null
    private var isDisposed = false
    private var isReady = false

    init {
        initPreferredEngine(context)
    }

    private fun configureArabicTts(tts: TextToSpeech): Boolean {
        val arabicLocales = listOf(
            Locale.forLanguageTag("ar-SA"),
            Locale.forLanguageTag("ar-XA"),
            Locale.forLanguageTag("ar-EG"),
            Locale.forLanguageTag("ar")
        )
        var languageSet = false
        for (loc in arabicLocales) {
            val res = tts.setLanguage(loc)
            if (res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED) {
                languageSet = true
                break
            }
        }
        if (!languageSet) return false

        val preferredVoice = runCatching {
            tts.voices
                ?.filter { it.locale?.language == "ar" }
                ?.sortedWith(
                    compareByDescending<Voice> {
                        it.locale?.country in listOf("SA", "XA", "EG")
                    }
                        .thenByDescending { !it.isNetworkConnectionRequired }
                        .thenByDescending { it.quality }
                )
                ?.firstOrNull()
        }.getOrNull()

        if (preferredVoice != null) {
            tts.voice = preferredVoice
        }
        tts.setSpeechRate(0.88f)
        tts.setPitch(0.94f)
        return true
    }

    private fun initPreferredEngine(context: Context) {
        var googleTts: TextToSpeech? = null
        googleTts = TextToSpeech(context, { status ->
            if (isDisposed) return@TextToSpeech
            val instance = googleTts
            if (status == TextToSpeech.SUCCESS && instance != null && configureArabicTts(instance)) {
                isReady = true
                onReadyChanged(true)
            } else {
                instance?.shutdown()
                initDefaultEngine(context)
            }
        }, "com.google.android.tts")
        ttsEngine = googleTts
    }

    private fun initDefaultEngine(context: Context) {
        var defaultTts: TextToSpeech? = null
        defaultTts = TextToSpeech(context) { status ->
            if (isDisposed) return@TextToSpeech
            val instance = defaultTts
            if (status == TextToSpeech.SUCCESS && instance != null) {
                isReady = configureArabicTts(instance)
                onReadyChanged(isReady)
            }
        }
        ttsEngine = defaultTts
    }

    suspend fun speakAndAwait(
        spokenText: String,
        utteranceId: String,
        isPlayingProvider: () -> Boolean
    ): Boolean {
        val engine = ttsEngine
        if (!isReady || engine == null) return false

        var finished = false
        var failed = false

        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) {
                if (id == utteranceId) finished = true
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId) failed = true
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId) failed = true
            }
        })

        val res = engine.speak(
            sanitizeArabicSpeech(spokenText),
            TextToSpeech.QUEUE_FLUSH,
            null,
            utteranceId
        )
        if (res == TextToSpeech.ERROR) return false

        var elapsed = 0L
        while (isPlayingProvider() && !finished && !failed && elapsed < 30_000L) {
            delay(150L)
            elapsed += 150L
        }
        if (!isPlayingProvider()) {
            engine.stop()
        }
        return finished && !failed
    }

    fun stop() {
        runCatching { ttsEngine?.stop() }
    }

    fun shutdown() {
        isDisposed = true
        isReady = false
        runCatching { ttsEngine?.stop() }
        runCatching { ttsEngine?.shutdown() }
        ttsEngine = null
    }
}
