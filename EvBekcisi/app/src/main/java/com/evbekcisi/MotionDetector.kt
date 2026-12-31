package com.evbekcisi

import android.graphics.ImageFormat
import android.os.SystemClock
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlin.math.abs

/**
 * Kare farkı tabanlı hareket algılama.
 *
 * Gelen kare, 32x24 hücrelik bir parlaklık ızgarasına indirilir. Bir önceki ızgarayla
 * farkı alınır, ortalama fark çıkarılır (böylece ışığın toptan değişmesi elenir) ve
 * eşiği geçen hücre oranına bakılır. Art arda birkaç karede hareket görülürse tetiklenir.
 */
class MotionDetector(
    private val sensitivityProvider: () -> Int,
    private val onMotion: () -> Unit
) : ImageAnalysis.Analyzer {

    companion object {
        private const val GRID_W = 32
        private const val GRID_H = 24
        private const val MIN_INTERVAL_MS = 130L
        private const val WARMUP_FRAMES = 4
        private const val REQUIRED_CONSECUTIVE = 2
    }

    @Volatile
    var enabled: Boolean = false

    @Volatile
    var cooldownMs: Long = 8000L

    private val previous = FloatArray(GRID_W * GRID_H)
    private val current = FloatArray(GRID_W * GRID_H)
    private var hasPrevious = false
    private var lastAnalyzedAt = 0L
    private var warmup = 0
    private var consecutive = 0
    private var lastMotionAt = 0L

    override fun analyze(image: ImageProxy) {
        try {
            val now = SystemClock.elapsedRealtime()
            if (!enabled) {
                hasPrevious = false
                warmup = 0
                consecutive = 0
                return
            }
            if (now - lastAnalyzedAt < MIN_INTERVAL_MS) return
            lastAnalyzedAt = now
            if (image.format != ImageFormat.YUV_420_888) return

            val plane = image.planes[0]
            val buffer = plane.buffer
            val rowStride = plane.rowStride
            val pixelStride = plane.pixelStride
            val width = image.width
            val height = image.height
            if (width < GRID_W || height < GRID_H) return

            var index = 0
            for (gy in 0 until GRID_H) {
                val y = (((gy + 0.5f) * height) / GRID_H).toInt().coerceIn(0, height - 1)
                val rowBase = y * rowStride
                for (gx in 0 until GRID_W) {
                    val x = (((gx + 0.5f) * width) / GRID_W).toInt().coerceIn(0, width - 1)
                    val offset = rowBase + x * pixelStride
                    current[index] = (buffer.get(offset).toInt() and 0xFF).toFloat()
                    index++
                }
            }

            if (!hasPrevious) {
                current.copyInto(previous)
                hasPrevious = true
                return
            }

            var sum = 0f
            for (i in current.indices) sum += current[i] - previous[i]
            val meanDiff = sum / current.size

            val sensitivity = sensitivityProvider().coerceIn(0, 100)
            val pixelThreshold = 26f - 18f * (sensitivity / 100f)

            var changed = 0
            for (i in current.indices) {
                val diff = abs((current[i] - previous[i]) - meanDiff)
                if (diff > pixelThreshold) changed++
            }
            current.copyInto(previous)

            if (warmup < WARMUP_FRAMES) {
                warmup++
                consecutive = 0
                return
            }

            val changedPercent = changed * 100.0 / current.size
            val requiredPercent = 22.0 - 16.0 * (sensitivity / 100.0)

            if (changedPercent >= requiredPercent) {
                consecutive++
            } else {
                consecutive = 0
            }

            if (consecutive >= REQUIRED_CONSECUTIVE && now - lastMotionAt > cooldownMs) {
                lastMotionAt = now
                consecutive = 0
                onMotion()
            }
        } catch (ignored: Throwable) {
            // Analiz sırasında oluşan hatalar uygulamayı durdurmamalı.
        } finally {
            image.close()
        }
    }

    fun reset() {
        hasPrevious = false
        warmup = 0
        consecutive = 0
    }
}
