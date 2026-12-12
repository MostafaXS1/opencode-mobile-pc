package io.github.beppe2880.opencodemobile.core.data.stt

import io.github.beppe2880.opencodemobile.core.domain.VoiceClip
import io.github.beppe2880.opencodemobile.core.domain.VoiceLevel
import io.github.beppe2880.opencodemobile.core.domain.VoiceRecorder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.TargetDataLine
import kotlin.math.roundToInt
import kotlin.time.Clock

/**
 * Microphone recording through `javax.sound`: captures 16-bit PCM and converts whatever the
 * device offers (sample rate, channels, endianness) to the 16 kHz mono little-endian clip the
 * cloud transcribers take. Opening the microphone throws when there is none, as documented.
 */
internal class JvmVoiceRecorder : VoiceRecorder {

    // The desktop has no in-app permission prompt: the OS (and the device) decide.
    override val needsPermission: Boolean = false

    private val mutableLevel = MutableStateFlow(0f)
    override val level: StateFlow<Float> = mutableLevel

    override suspend fun record(
        stop: Deferred<Unit>,
        maxMs: Long,
        onProgress: (elapsedMs: Long) -> Unit,
    ): VoiceClip = withContext(Dispatchers.IO) {
        val (line, format) = openLine()
        val captured = ByteArrayOutputStream()
        try {
            line.start()
            val startedAt = Clock.System.now().toEpochMilliseconds()
            val chunk = ByteArray(CHUNK_BYTES)
            var lastLevelAt = 0L
            while (currentCoroutineContext().isActive) {
                if (stop.isCompleted) break
                val elapsed = Clock.System.now().toEpochMilliseconds() - startedAt
                if (elapsed >= maxMs) break
                val read = line.read(chunk, 0, chunk.size)
                if (read <= 0) break
                captured.write(chunk, 0, read)
                onProgress(elapsed)
                val now = Clock.System.now().toEpochMilliseconds()
                if (now - lastLevelAt >= LEVEL_INTERVAL_MS) {
                    lastLevelAt = now
                    mutableLevel.value = VoiceLevel.fromPcm16(convert(chunk.copyOf(read), format))
                }
            }
            if (!currentCoroutineContext().isActive) throw CancellationException("Recording cancelled")
            VoiceClip(pcm = convert(captured.toByteArray(), format))
        } finally {
            runCatching { line.stop() }
            runCatching { line.close() }
            mutableLevel.value = 0f
        }
    }

    /** The requested 16 kHz mono format when the device takes it, else its own best PCM format. */
    private fun openLine(): Pair<TargetDataLine, AudioFormat> {
        val requested = AudioFormat(
            VoiceClip.SAMPLE_RATE.toFloat(),
            16,
            1,
            true,
            false,
        )
        try {
            return AudioSystem.getTargetDataLine(requested).apply { open(requested) } to requested
        } catch (_: Exception) {
            val fallback: AudioFormat = AudioFormat(AudioFormat.Encoding.PCM_SIGNED, 44_100f, 16, 1, 2, 44_100f, false)
            val line = AudioSystem.getTargetDataLine(fallback)
            line.open(fallback)
            return line to fallback
        }
    }

    /** [bytes] in [format] to 16 kHz mono signed 16-bit little-endian PCM. */
    private fun convert(bytes: ByteArray, format: AudioFormat): ByteArray {
        val channels = format.channels.coerceAtLeast(1)
        val frameSize = channels * 2
        if (bytes.size < frameSize) return ByteArray(0)
        if (format.sampleRate.toInt() == VoiceClip.SAMPLE_RATE && channels == 1 && !format.isBigEndian) {
            return bytes.copyOf(bytes.size - bytes.size % 2)
        }
        fun sampleAt(index: Int): Int {
            val offset = index * 2
            val first = bytes[offset].toInt() and 0xFF
            val second = bytes[offset + 1].toInt()
            return if (!format.isBigEndian) first or (second shl 8) else (first shl 8) or second
        }
        val frames = bytes.size / frameSize
        val mono = IntArray(frames) {
            var sum = 0
            for (channel in 0 until channels) sum += sampleAt(it * channels + channel)
            sum / channels
        }
        val sourceRate = format.sampleRate.toDouble()
        val targetRate = VoiceClip.SAMPLE_RATE.toDouble()
        val outputFrames = (frames * targetRate / sourceRate).roundToInt()
        val out = ByteArray(outputFrames * 2)
        for (i in 0 until outputFrames) {
            val position = i * sourceRate / targetRate
            val base = position.toInt().coerceAtMost(frames - 1)
            val next = (base + 1).coerceAtMost(frames - 1)
            val fraction = (position - base).coerceIn(0.0, 1.0)
            val sample = (mono[base] + (mono[next] - mono[base]) * fraction).roundToInt()
            out[i * 2] = (sample and 0xFF).toByte()
            out[i * 2 + 1] = ((sample shr 8) and 0xFF).toByte()
        }
        return out
    }

    private companion object {
        const val CHUNK_BYTES = 4096
        const val LEVEL_INTERVAL_MS = 40L
    }
}
