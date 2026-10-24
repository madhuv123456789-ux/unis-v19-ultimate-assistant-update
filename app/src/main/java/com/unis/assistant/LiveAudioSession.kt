package com.unis.assistant

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.media.AudioManager
import android.os.SystemClock
import android.os.Process
import android.util.Base64
import android.util.Log
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.io.Closeable
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.sqrt

internal fun buildLiveAudioWebSocketUrl(backendUrl: String): String? {
    val baseUrl = backendUrl.toHttpUrlOrNull() ?: return null
    return baseUrl.newBuilder()
        .scheme(if (baseUrl.isHttps) "https" else "http")
        .addPathSegments("ws/live-audio")
        .build()
        .toString()
}

internal fun liveAudioConnectionFailureMessage(httpStatusCode: Int?): String = when {
    httpStatusCode == 401 ->
        "Live voice authentication failed. Reconnect the assistant."
    httpStatusCode != null && httpStatusCode in 500..599 ->
        "Live voice server is unavailable (HTTP $httpStatusCode). Please try again later."
    else ->
        "Live voice connection failed. Check your internet connection and server setup."
}

internal fun liveAudioPlaybackMode(currentMode: Int): Int? =
    if (currentMode == AudioManager.MODE_IN_CALL) null else AudioManager.MODE_NORMAL

internal fun shouldStartForegroundVoiceRecognition(
    continuousLiveMode: Boolean,
    passiveMode: Boolean
): Boolean = !continuousLiveMode && passiveMode

internal fun liveAudioRmsLevel(pcm: ByteArray, byteCount: Int): Float {
    val sampleCount = byteCount.coerceIn(0, pcm.size) / LIVE_AUDIO_BYTES_PER_SAMPLE
    if (sampleCount == 0) return 0f
    var energy = 0.0
    for (sampleIndex in 0 until sampleCount) {
        val offset = sampleIndex * LIVE_AUDIO_BYTES_PER_SAMPLE
        val sample = ((pcm[offset + 1].toInt() shl 8) or (pcm[offset].toInt() and 0xff))
            .toShort()
            .toInt()
        energy += sample.toDouble() * sample
    }
    return ((sqrt(energy / sampleCount) - 350.0) / 4_500.0)
        .coerceIn(0.0, 1.0)
        .toFloat()
}

private const val LIVE_AUDIO_BYTES_PER_SAMPLE = 2
private const val LIVE_AUDIO_PLAYBACK_BUFFER_MILLIS = 400
private const val LIVE_AUDIO_ECHO_TAIL_MILLIS = 700L

internal fun liveAudioPlaybackBufferSize(minimumBufferSize: Int, sampleRate: Int): Int =
    maxOf(
        minimumBufferSize,
        sampleRate * LIVE_AUDIO_BYTES_PER_SAMPLE * LIVE_AUDIO_PLAYBACK_BUFFER_MILLIS / 1_000
    )

internal fun shouldSuppressLiveMicrophoneUpload(
    assistantPlaybackActive: Boolean,
    nowElapsedMs: Long,
    playbackQuietUntilElapsedMs: Long
): Boolean = assistantPlaybackActive || nowElapsedMs < playbackQuietUntilElapsedMs

internal fun shouldSendLiveCameraFrame(
    nowElapsedMs: Long,
    lastSentElapsedMs: Long,
    minimumIntervalMs: Long = 1_000L
): Boolean = lastSentElapsedMs == 0L || nowElapsedMs - lastSentElapsedMs >= minimumIntervalMs

class LiveAudioSession(
    context: Context,
    private val backendUrl: String,
    private val token: String,
    private val language: String,
    private val voiceGender: String,
    private val listener: Listener
) : Closeable {
    interface Listener {
        fun onReady()
        fun onTranscript(speaker: String, text: String, isFinal: Boolean)
        fun onAudioLevel(level: Float)
        fun onAssistantAudioLevel(level: Float)
        fun onSpeaking()
        fun onListening()
        fun onAssistantPlaybackFinished()
        fun onFailure(message: String)
    }

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val client = OkHttpClient.Builder()
        .pingInterval(45, TimeUnit.SECONDS)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()
    private val running = AtomicBoolean(false)
    private val liveSessionReady = AtomicBoolean(false)
    private val liveCameraInputSupported = AtomicBoolean(false)
    private val assistantAudioActive = AtomicBoolean(false)
    private val assistantPlaybackActive = AtomicBoolean(false)
    private val assistantTurnComplete = AtomicBoolean(false)
    private val playbackDrainDeadlineElapsedMs = AtomicLong(0L)
    private val lastCameraFrameSentAtElapsedMs = AtomicLong(0L)
    private val lastAudioLevelAtElapsedMs = AtomicLong(0L)
    private val lastAssistantAudioLevelAtElapsedMs = AtomicLong(0L)
    private val audioStateLock = Any()
    private val audioQueue = LinkedBlockingQueue<ByteArray>(512)
    private val assistantPlaybackPaused = AtomicBoolean(false)
    @Volatile private var socket: WebSocket? = null
    @Volatile private var recorder: AudioRecord? = null
    @Volatile private var player: AudioTrack? = null
    @Volatile private var echoCanceler: AcousticEchoCanceler? = null
    @Volatile private var noiseSuppressor: NoiseSuppressor? = null
    @Volatile private var recordThread: Thread? = null
    @Volatile private var playbackThread: Thread? = null
    @Volatile private var previousAudioMode = AudioManager.MODE_NORMAL
    @Volatile private var audioModeChanged = false

    fun start() {
        if (!running.compareAndSet(false, true)) return
        try {
            val liveUrl = buildLiveAudioWebSocketUrl(backendUrl)
            if (liveUrl == null || token.isBlank()) {
                fail("Live voice needs a valid backend URL and authentication.")
                return
            }
            val request = Request.Builder()
                .url(liveUrl)
                .header("Authorization", "Bearer $token")
                .build()
            socket = client.newWebSocket(request, socketListener)
        } catch (error: RuntimeException) {
            Log.e(TAG, "Could not open the live voice WebSocket", error)
            fail("Could not open the live voice connection.")
        }
    }

    override fun close() {
        if (!running.getAndSet(false)) return
        socket?.close(1000, "Live conversation stopped")
        socket = null
        stopAudio()
        client.dispatcher.cancelAll()
        client.connectionPool.evictAll()
        listener.onListening()
    }

    private val socketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            val start = JSONObject()
                .put("type", "start")
                .put("language", language)
                .put("voiceGender", voiceGender)
            if (!webSocket.send(start.toString())) {
                fail("Could not initialize the live voice session.")
            }
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            if (!running.get()) return
            try {
                val message = JSONObject(text)
                when (message.optString("type")) {
                    "ready" -> {
                        liveCameraInputSupported.set(message.optBoolean("videoInput", false))
                        startAudio()
                        liveSessionReady.set(running.get() && recorder != null)
                    }
                    "transcript" -> {
                        val speaker = message.optString("speaker")
                        val transcript = message.optString("text")
                        listener.onTranscript(
                            speaker,
                            transcript,
                            message.optBoolean("final", false)
                        )
                    }
                    "audio" -> {
                        val data = message.optString("data")
                        if (data.isNotEmpty()) {
                            enqueueAudio(Base64.decode(data, Base64.DEFAULT))
                        }
                    }
                    "interrupt" -> {
                        interruptAssistantPlayback()
                    }
                    "turn_complete" -> {
                        assistantAudioActive.set(false)
                        synchronized(audioStateLock) {
                            assistantTurnComplete.set(true)
                        }
                    }
                    "error" -> fail(message.optString("message").ifBlank {
                        "Live voice could not connect to the assistant service."
                    })
                    "video_error" -> Log.w(
                        TAG,
                        "Live camera frame was not accepted: " +
                            message.optString("message", "The server rejected the image frame.")
                    )
                }
            } catch (error: Exception) {
                Log.e(TAG, "Invalid live voice server message", error)
                fail("Live voice received an invalid server response.")
            }
        }

        override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
            if (running.get()) enqueueAudio(bytes.toByteArray())
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!running.get()) return
            Log.e(TAG, "Live voice WebSocket failed (HTTP ${response?.code ?: "unknown"})", t)
            fail(liveAudioConnectionFailureMessage(response?.code))
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (running.get()) fail("Live voice connection ended. Please start Live again.")
        }
    }

    private fun startAudio() {
        if (!running.get() || recorder != null) return
        try {
            previousAudioMode = audioManager.mode
            val playbackMode = liveAudioPlaybackMode(previousAudioMode)
            if (playbackMode == null) {
                fail("Live voice cannot start during a phone call.")
                return
            }
            if (previousAudioMode != playbackMode) {
                audioManager.mode = playbackMode
                audioModeChanged = true
            }
            check(audioManager.mode == AudioManager.MODE_NORMAL) {
                "The device could not switch to normal audio mode for Live voice."
            }
            val inputRate = 16_000
            val outputRate = 24_000
            val inputBufferSize = AudioRecord.getMinBufferSize(
                inputRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            val outputBufferSize = AudioTrack.getMinBufferSize(
                outputRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (inputBufferSize <= 0 || outputBufferSize <= 0) {
                throw IllegalStateException("This device does not support the live audio format.")
            }
            val newRecorder = AudioRecord.Builder()
                .setAudioSource(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(inputRate)
                        .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(inputBufferSize, 6_400))
                .build()
            recorder = newRecorder
            check(newRecorder.state == AudioRecord.STATE_INITIALIZED) {
                "Microphone could not be initialized for live voice."
            }
            val newPlayer = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(outputRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .build()
                )
                .setBufferSizeInBytes(liveAudioPlaybackBufferSize(outputBufferSize, outputRate))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            player = newPlayer
            check(newPlayer.state == AudioTrack.STATE_INITIALIZED) {
                "Audio playback could not be initialized for live voice."
            }
            newPlayer.setVolume(1.0f)
            echoCanceler = createAudioEffect("Acoustic echo cancellation") {
                if (!AcousticEchoCanceler.isAvailable()) return@createAudioEffect null
                AcousticEchoCanceler.create(newRecorder.audioSessionId)?.apply { enabled = true }
            }
            noiseSuppressor = createAudioEffect("Noise suppression") {
                if (!NoiseSuppressor.isAvailable()) return@createAudioEffect null
                NoiseSuppressor.create(newRecorder.audioSessionId)?.apply { enabled = true }
            }
            newRecorder.startRecording()
            Log.i(
                TAG,
                "UNIS/LIVE: playback started in MODE_NORMAL on STREAM_MUSIC " +
                    "volume=${audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)}/" +
                    "${audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)}"
            )
            recordThread = Thread(::captureAudio, "UNIS-LiveAudioCapture").apply { start() }
            playbackThread = Thread(::playAudio, "UNIS-LiveAudioPlayback").apply { start() }
            listener.onReady()
            listener.onListening()
        } catch (error: Exception) {
            Log.e(TAG, "Could not start live audio capture/playback", error)
            fail(error.message?.takeIf { it.isNotBlank() } ?: "Could not start microphone or speaker for Live mode.")
        }
    }

    private fun enqueueAudio(pcm: ByteArray) {
        if (pcm.isEmpty()) return
        var wasSpeaking = false
        synchronized(audioStateLock) {
            assistantTurnComplete.set(false)
            assistantPlaybackActive.set(true)
            if (audioQueue.remainingCapacity() == 0) {
                if (assistantPlaybackPaused.get()) {
                    Log.w(TAG, "Dropping incoming live audio while image-first playback is paused")
                    return
                }
                audioQueue.poll()
                Log.w(TAG, "Dropping stale live audio to keep playback latency bounded")
            }
            val wasQueued = audioQueue.offer(pcm)
            wasSpeaking = wasQueued && assistantAudioActive.compareAndSet(false, true)
        }
        if (wasSpeaking) {
            listener.onSpeaking()
        }
    }

    fun setAssistantPlaybackPaused(paused: Boolean) {
        synchronized(audioStateLock) {
            assistantPlaybackPaused.set(paused)
            if (paused) {
                try {
                    player?.pause()
                } catch (error: IllegalStateException) {
                    if (running.get()) Log.w(TAG, "Could not pause Live audio for image presentation", error)
                }
            }
        }
    }

    fun sendCameraFrame(jpeg: ByteArray): Boolean {
        if (
            !running.get() ||
            !liveSessionReady.get() ||
            !liveCameraInputSupported.get() ||
            jpeg.isEmpty() ||
            jpeg.size > MAX_LIVE_CAMERA_FRAME_BYTES
        ) return false
        val now = SystemClock.elapsedRealtime()
        while (true) {
            val previous = lastCameraFrameSentAtElapsedMs.get()
            if (!shouldSendLiveCameraFrame(now, previous)) return false
            if (lastCameraFrameSentAtElapsedMs.compareAndSet(previous, now)) break
        }
        val activeSocket = socket ?: return false
        if (activeSocket.queueSize() > MAX_PENDING_SOCKET_BYTES) {
            Log.w(TAG, "Skipping live camera frame because the network queue is backed up")
            return false
        }
        val payload = JSONObject()
            .put("type", "video")
            .put("mimeType", "image/jpeg")
            .put("data", Base64.encodeToString(jpeg, Base64.NO_WRAP))
        if (!activeSocket.send(payload.toString())) {
            Log.w(TAG, "Could not send a live camera frame to the assistant")
            return false
        }
        return true
    }

    private fun captureAudio() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        val buffer = ByteArray(640)
        while (running.get()) {
            val read = try {
                recorder?.read(buffer, 0, buffer.size) ?: AudioRecord.ERROR_INVALID_OPERATION
            } catch (error: IllegalStateException) {
                if (running.get()) Log.e(TAG, "Live microphone read failed", error)
                break
            }
            if (read <= 0) {
                if (running.get()) fail("The live microphone stopped unexpectedly.")
                break
            }
            if (shouldSuppressLiveMicrophoneUpload(
                    assistantPlaybackActive.get(),
                    SystemClock.elapsedRealtime(),
                    playbackDrainDeadlineElapsedMs.get()
                )
            ) {
                continue
            }
            emitAudioLevel(buffer, read)
            val activeSocket = socket ?: break
            if (activeSocket.queueSize() > MAX_PENDING_SOCKET_BYTES) {
                fail("Live voice network is too slow to keep real-time audio synchronized.")
                break
            }
            if (!activeSocket.send(buffer.copyOf(read).toByteString())) {
                if (running.get()) fail("Could not send microphone audio to the live assistant.")
                break
            }
        }
    }

    private fun playAudio() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
        while (running.get()) {
            if (assistantPlaybackPaused.get()) {
                sleepForPlaybackDrain(PLAYBACK_DRAIN_POLL_MILLIS)
                continue
            }
            val chunk = try {
                audioQueue.poll(200, TimeUnit.MILLISECONDS)
            } catch (error: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            } ?: run {
                val now = SystemClock.elapsedRealtime()
                val drainDeadline = playbackDrainDeadlineElapsedMs.get()
                val drainRemainingMs = drainDeadline - now
                if (drainRemainingMs > 0L) {
                    sleepForPlaybackDrain(drainRemainingMs)
                    continue
                }
                if (assistantTurnComplete.get() && audioQueue.isEmpty()) {
                    val quietUntil = drainDeadline + LIVE_AUDIO_ECHO_TAIL_MILLIS
                    val quietRemainingMs = quietUntil - now
                    if (quietRemainingMs > 0L) {
                        sleepForPlaybackDrain(quietRemainingMs)
                        continue
                    }
                    val playbackFinished = synchronized(audioStateLock) {
                        if (
                            assistantTurnComplete.get() &&
                            audioQueue.isEmpty() &&
                            SystemClock.elapsedRealtime() >= quietUntil
                        ) {
                            assistantPlaybackActive.getAndSet(false)
                        } else {
                            false
                        }
                    }
                    if (playbackFinished) {
                        listener.onListening()
                        listener.onAssistantPlaybackFinished()
                    }
                }
                player?.let { track ->
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        try {
                            track.pause()
                        } catch (error: IllegalStateException) {
                            if (running.get()) Log.w(TAG, "Could not pause idle Live audio playback", error)
                        }
                    }
                }
                continue
            }
            val track = player ?: return
            emitAssistantAudioLevel(chunk, chunk.size)
            var playbackStarted = false
            while (running.get() && !playbackStarted) {
                try {
                    playbackStarted = synchronized(audioStateLock) {
                        if (assistantPlaybackPaused.get()) {
                            false
                        } else {
                            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) track.play()
                            true
                        }
                    }
                } catch (error: IllegalStateException) {
                    if (running.get()) {
                        Log.e(TAG, "Could not resume Live audio after an output gap", error)
                        fail("Could not resume the live assistant's voice.")
                    }
                    return
                }
                if (!playbackStarted) sleepForPlaybackDrain(PLAYBACK_DRAIN_POLL_MILLIS)
            }
            var offset = 0
            var zeroWriteCount = 0
            while (running.get() && offset < chunk.size) {
                while (running.get() && assistantPlaybackPaused.get()) {
                    sleepForPlaybackDrain(PLAYBACK_DRAIN_POLL_MILLIS)
                }
                if (!running.get()) return
                val written = try {
                    track.write(chunk, offset, chunk.size - offset, AudioTrack.WRITE_BLOCKING)
                } catch (error: IllegalStateException) {
                    if (running.get()) Log.e(TAG, "Live audio playback failed", error)
                    return
                }
                if (written == 0) {
                    zeroWriteCount++
                    if (zeroWriteCount <= MAX_ZERO_WRITE_RETRIES) {
                        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                            try {
                                track.play()
                            } catch (error: IllegalStateException) {
                                if (running.get()) Log.e(TAG, "Could not restart Live audio after underrun", error)
                                return
                            }
                        }
                        try {
                            Thread.sleep(ZERO_WRITE_RETRY_DELAY_MS)
                        } catch (error: InterruptedException) {
                            Thread.currentThread().interrupt()
                            return
                        }
                        continue
                    }
                    if (running.get()) {
                        Log.e(TAG, "Live AudioTrack remained stalled after $zeroWriteCount retries")
                        fail("Live audio playback stalled. Please try again.")
                    }
                    return
                }
                if (written < 0) {
                    if (running.get()) {
                        Log.e(TAG, "Live AudioTrack write failed result=$written chunkBytes=${chunk.size}")
                        fail("Could not play the live assistant's voice.")
                    }
                    return
                }
                zeroWriteCount = 0
                offset += written
                val chunkPlaybackMs =
                    written.toLong() * 1_000L / (OUTPUT_SAMPLE_RATE * LIVE_AUDIO_BYTES_PER_SAMPLE)
                playbackDrainDeadlineElapsedMs.updateAndGet { previousDeadline ->
                    maxOf(SystemClock.elapsedRealtime(), previousDeadline) + chunkPlaybackMs
                }
            }
        }
    }

    private fun sleepForPlaybackDrain(delayMs: Long) {
        try {
            Thread.sleep(minOf(delayMs, PLAYBACK_DRAIN_POLL_MILLIS))
        } catch (error: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    private fun emitAudioLevel(pcm: ByteArray, byteCount: Int) {
        val now = SystemClock.elapsedRealtime()
        val previous = lastAudioLevelAtElapsedMs.get()
        if (now - previous < LIVE_AUDIO_LEVEL_INTERVAL_MS ||
            !lastAudioLevelAtElapsedMs.compareAndSet(previous, now)
        ) {
            return
        }
        listener.onAudioLevel(liveAudioRmsLevel(pcm, byteCount))
    }

    private fun emitAssistantAudioLevel(pcm: ByteArray, byteCount: Int) {
        val now = SystemClock.elapsedRealtime()
        val previous = lastAssistantAudioLevelAtElapsedMs.get()
        if (now - previous < LIVE_AUDIO_LEVEL_INTERVAL_MS ||
            !lastAssistantAudioLevelAtElapsedMs.compareAndSet(previous, now)
        ) {
            return
        }
        listener.onAssistantAudioLevel(liveAudioRmsLevel(pcm, byteCount))
    }

    private fun fail(message: String) {
        if (!running.getAndSet(false)) return
        socket?.cancel()
        socket = null
        stopAudio()
        listener.onFailure(message)
    }

    private fun interruptAssistantPlayback() {
        assistantAudioActive.set(false)
        synchronized(audioStateLock) {
            audioQueue.clear()
            assistantTurnComplete.set(true)
        }
        playbackDrainDeadlineElapsedMs.set(SystemClock.elapsedRealtime())
        player?.let { track ->
            try {
                track.pause()
                track.flush()
                track.play()
            } catch (error: IllegalStateException) {
                Log.w(TAG, "Could not flush interrupted live audio", error)
            }
        }
    }

    private inline fun <T> createAudioEffect(name: String, create: () -> T?): T? {
        return try {
            create()
        } catch (error: RuntimeException) {
            Log.w(TAG, "$name is unavailable; continuing with the remaining audio processing", error)
            null
        }
    }

    private fun stopAudio() {
        liveSessionReady.set(false)
        liveCameraInputSupported.set(false)
        synchronized(audioStateLock) {
            audioQueue.clear()
            assistantPlaybackActive.set(false)
            assistantTurnComplete.set(false)
        }
        assistantPlaybackPaused.set(false)
        assistantAudioActive.set(false)
        playbackDrainDeadlineElapsedMs.set(0L)
        recordThread?.interrupt()
        playbackThread?.interrupt()
        recordThread = null
        playbackThread = null
        echoCanceler?.release()
        echoCanceler = null
        noiseSuppressor?.release()
        noiseSuppressor = null
        recorder?.let { record ->
            try {
                if (record.recordingState == AudioRecord.RECORDSTATE_RECORDING) record.stop()
            } catch (error: IllegalStateException) {
                Log.w(TAG, "Live microphone was already stopped", error)
            } finally {
                record.release()
            }
        }
        recorder = null
        player?.let { track ->
            try {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) track.stop()
            } catch (error: IllegalStateException) {
                Log.w(TAG, "Live audio player was already stopped", error)
            } finally {
                track.release()
            }
        }
        player = null
        if (audioModeChanged) {
            audioManager.mode = previousAudioMode
            audioModeChanged = false
        }
    }

    companion object {
        private const val TAG = "UNIS-LiveAudio"
        private const val MAX_PENDING_SOCKET_BYTES = 512L * 1024L
        private const val MAX_ZERO_WRITE_RETRIES = 25
        private const val ZERO_WRITE_RETRY_DELAY_MS = 10L
        private const val PLAYBACK_DRAIN_POLL_MILLIS = 50L
        private const val LIVE_AUDIO_LEVEL_INTERVAL_MS = 50L
        private const val OUTPUT_SAMPLE_RATE = 24_000
        private const val MAX_LIVE_CAMERA_FRAME_BYTES = 128 * 1024
    }
}
