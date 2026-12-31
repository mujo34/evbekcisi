package com.evbekcisi

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Vibrator
import java.io.File
import java.io.OutputStream

/**
 * Alarm sesi. Siren dalgası çalışma anında üretilip önbelleğe WAV olarak yazılır,
 * böylece uygulama hiçbir ses dosyasına bağımlı olmaz.
 */
class SirenPlayer(private val context: Context) {

    private var player: MediaPlayer? = null

    fun start() {
        if (player != null || Extras.silent(context)) {
            return
        }
        try {
            val own = Extras.custom(context)
            val file = if (Extras.sound(context) == 3 && own.exists()) own else ensureSirenFile()
            maximizeAlarmVolume()
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.isLooping = true
            mp.prepare()
            mp.start()
            player = mp
            startVibration()
        } catch (ignored: Throwable) {
            player = null
        }
    }

    fun stop() {
        try {
            player?.let {
                if (it.isPlaying) it.stop()
                it.release()
            }
        } catch (ignored: Throwable) {
        }
        player = null
        stopVibration()
    }

    private fun maximizeAlarmVolume() {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, max, 0)
        } catch (ignored: Throwable) {
        }
    }

    private fun startVibration() {
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            if (Extras.vibrate(context) && vibrator.hasVibrator()) {
                vibrator.vibrate(longArrayOf(0, 500, 300), 0)
            }
        } catch (ignored: Throwable) {
        }
    }

    private fun stopVibration() {
        try {
            val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            vibrator.cancel()
        } catch (ignored: Throwable) {
        }
    }

    private fun ensureSirenFile(): File {
        val file = File(context.cacheDir, "siren${Extras.sound(context)}.wav")
        if (file.exists() && file.length() > 4096) return file
        writeWav(file)
        return file
    }

    private fun writeWav(file: File) {
        val sampleRate = 22050
        val samples = sampleRate * 2
        val pcm = ByteArray(samples * 2)
        var phase = 0.0
        for (i in 0 until samples) {
            val freq = when (Extras.sound(context)) {
                1 -> if ((i / (sampleRate / 8)) % 2 == 0) 1800.0 else 0.0
                2 -> if ((i / (sampleRate / 20)) % 2 == 0) 1000.0 else 1250.0
                else -> if ((i / (sampleRate / 2)) % 2 == 0) 880.0 else 1320.0
            }
            phase += 2.0 * Math.PI * freq / sampleRate
            val amplitude = 12500.0
            val value = (Math.sin(phase) * amplitude).toInt()
            pcm[i * 2] = (value and 0xFF).toByte()
            pcm[i * 2 + 1] = ((value shr 8) and 0xFF).toByte()
        }

        file.outputStream().use { out ->
            writeAscii(out, "RIFF")
            writeIntLE(out, 36 + pcm.size)
            writeAscii(out, "WAVE")
            writeAscii(out, "fmt ")
            writeIntLE(out, 16)
            writeShortLE(out, 1)
            writeShortLE(out, 1)
            writeIntLE(out, sampleRate)
            writeIntLE(out, sampleRate * 2)
            writeShortLE(out, 2)
            writeShortLE(out, 16)
            writeAscii(out, "data")
            writeIntLE(out, pcm.size)
            out.write(pcm)
            out.flush()
        }
    }

    private fun writeAscii(out: OutputStream, text: String) {
        out.write(text.toByteArray(Charsets.US_ASCII))
    }

    private fun writeIntLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 24) and 0xFF)
    }

    private fun writeShortLE(out: OutputStream, value: Int) {
        out.write(value and 0xFF)
        out.write((value shr 8) and 0xFF)
    }
}
