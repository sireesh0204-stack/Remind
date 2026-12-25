package com.portfolio.remind.voice

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Records 16 kHz, 16-bit mono PCM audio and wraps it as a standard WAV byte array
 * for cloud transcription APIs. Emits normalized RMS amplitude for live visuals.
 */
class WavAudioRecorder {

    private class ActiveCapture(val record: AudioRecord) {
        var releaseDeferred = false
        var released = false
        var threadExited = false
    }

    private val recordLock = Any()
    private val recording = AtomicBoolean(false)
    private var activeCapture: ActiveCapture? = null
    private var captureThread: Thread? = null
    private val pcmBuffer = ByteArrayOutputStream()

    @SuppressLint("MissingPermission")
    fun start(
        onRmsNormalized: (Float) -> Unit,
        onMaxDurationReached: (() -> Unit)? = null,
        onPcmChunk: ((ByteArray, Int) -> Unit)? = null,
    ): Boolean {
        if (!recording.compareAndSet(false, true)) return true
        val minBytes = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_ENCODING)
        if (minBytes <= 0) {
            recording.set(false)
            return false
        }
        val readSize = minBytes.coerceAtLeast(SAMPLE_RATE / 10)

        val record = tryBuildRecorder(MediaRecorder.AudioSource.VOICE_RECOGNITION, readSize)
            ?: tryBuildRecorder(MediaRecorder.AudioSource.MIC, readSize)
        if (record == null) {
            recording.set(false)
            return false
        }

        synchronized(pcmBuffer) {
            pcmBuffer.reset()
        }

        val capture = ActiveCapture(record)
        synchronized(recordLock) {
            activeCapture = capture
        }
        try {
            record.startRecording()
        } catch (_: Throwable) {
            recording.set(false)
            synchronized(recordLock) {
                if (activeCapture === capture) activeCapture = null
                if (!capture.released) {
                    capture.released = true
                    runCatching { record.release() }
                }
            }
            return false
        }

        val thread = Thread {
            val chunk = ByteArray(readSize)
            var totalBytes = 0
            try {
                while (recording.get()) {
                    val read = record.read(chunk, 0, chunk.size)
                    if (read < 0) {
                        recording.set(false)
                        break
                    }
                    if (read > 0) {
                        val remaining = MAX_PCM_BYTES - totalBytes
                        if (remaining <= 0) {
                            recording.set(false)
                            onMaxDurationReached?.invoke()
                            break
                        }
                        val toWrite = read.coerceAtMost(remaining)
                        synchronized(pcmBuffer) {
                            pcmBuffer.write(chunk, 0, toWrite)
                        }
                        totalBytes += toWrite
                        onPcmChunk?.invoke(chunk, toWrite)
                        onRmsNormalized(computeNormalizedRms(chunk, toWrite))
                        if (totalBytes >= MAX_PCM_BYTES) {
                            recording.set(false)
                            onMaxDurationReached?.invoke()
                            break
                        }
                    }
                }
            } finally {
                val shouldRelease = synchronized(recordLock) {
                    capture.threadExited = true
                    if (capture.releaseDeferred && !capture.released) {
                        capture.released = true
                        true
                    } else {
                        false
                    }
                }
                if (shouldRelease) {
                    runCatching { record.release() }
                }
            }
        }.apply {
            name = "RemindWavRecorder"
        }
        synchronized(recordLock) {
            if (!recording.get()) {
                if (activeCapture === capture) activeCapture = null
                if (!capture.released) {
                    capture.released = true
                    runCatching { record.stop() }
                    runCatching { record.release() }
                }
                return false
            }
            captureThread = thread
        }
        thread.start()
        return true
    }

    fun stopAndBuildWav(): ByteArray {
        stopAndReleaseCapture(joinTimeoutMs = 600L)
        val pcm = synchronized(pcmBuffer) {
            val data = pcmBuffer.toByteArray()
            pcmBuffer.reset()
            data
        }
        return encodeWav(pcm)
    }

    fun cancel() {
        stopAndReleaseCapture(joinTimeoutMs = 400L)
        synchronized(pcmBuffer) {
            pcmBuffer.reset()
        }
    }

    private fun stopAndReleaseCapture(joinTimeoutMs: Long) {
        recording.set(false)
        val capture: ActiveCapture?
        val thread: Thread?
        synchronized(recordLock) {
            capture = activeCapture
            activeCapture = null
            thread = captureThread
            captureThread = null
        }
        if (capture != null) {
            runCatching { capture.record.stop() }
        }
        if (thread != null) {
            try {
                thread.join(joinTimeoutMs)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        if (capture != null) {
            val shouldRelease = synchronized(recordLock) {
                if (capture.released) {
                    false
                } else if (thread != null && !capture.threadExited) {
                    capture.releaseDeferred = true
                    false
                } else {
                    capture.released = true
                    true
                }
            }
            if (shouldRelease) {
                runCatching { capture.record.release() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun tryBuildRecorder(source: Int, bufferBytes: Int): AudioRecord? {
        return try {
            val rec = AudioRecord(source, SAMPLE_RATE, CHANNEL_CONFIG, AUDIO_ENCODING, bufferBytes * 2)
            if (rec.state == AudioRecord.STATE_INITIALIZED) rec else {
                rec.release()
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeNormalizedRms(data: ByteArray, length: Int): Float {
        val sampleCount = length / 2
        if (sampleCount <= 0) return 0f
        var sumSquares = 0.0
        val bb = ByteBuffer.wrap(data, 0, length).order(ByteOrder.LITTLE_ENDIAN)
        while (bb.remaining() >= 2) {
            val sample = bb.short.toDouble() / 32768.0
            sumSquares += sample * sample
        }
        val rms = sqrt(sumSquares / sampleCount)
        return (rms * 4.5).toFloat().coerceIn(0f, 1f)
    }

    private fun encodeWav(pcm: ByteArray): ByteArray {
        val byteRate = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8)
        val blockAlign = (CHANNELS * (BITS_PER_SAMPLE / 8)).toShort()
        val header = ByteBuffer.allocate(WAV_HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcm.size)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(CHANNELS.toShort())
            putInt(SAMPLE_RATE)
            putInt(byteRate)
            putShort(blockAlign)
            putShort(BITS_PER_SAMPLE.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcm.size)
        }.array()

        return ByteArray(header.size + pcm.size).also { out ->
            System.arraycopy(header, 0, out, 0, header.size)
            System.arraycopy(pcm, 0, out, header.size, pcm.size)
        }
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val CHANNELS = 1
        private const val BITS_PER_SAMPLE = 16
        private const val WAV_HEADER_BYTES = 44
        private const val MAX_RECORDING_SECONDS = 90
        private const val MAX_PCM_BYTES = SAMPLE_RATE * CHANNELS * (BITS_PER_SAMPLE / 8) * MAX_RECORDING_SECONDS
        private const val CHANNEL_CONFIG = AudioFormat.CHANNEL_IN_MONO
        private const val AUDIO_ENCODING = AudioFormat.ENCODING_PCM_16BIT
    }
}
