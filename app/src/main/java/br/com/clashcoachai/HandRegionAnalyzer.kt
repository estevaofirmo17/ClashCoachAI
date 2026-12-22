package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.max
import kotlin.math.min

/**
 * Primeiro estágio do processamento visual.
 * Recorta as quatro posições fixas da mão do jogador na interface padrão
 * vertical do Clash Royale. Ainda NÃO classifica o nome das cartas.
 */
class HandRegionAnalyzer {
    data class Result(
        val slotsFound: Int,
        val frameWidth: Int,
        val frameHeight: Int,
        val averageBrightness: List<Int>
    )

    fun analyze(frame: Bitmap): Result {
        val w = frame.width
        val h = frame.height

        // Coordenadas proporcionais para a interface vertical observada
        // nas capturas do usuário (mão do jogador na parte inferior).
        val leftFractions = listOf(0.13f, 0.26f, 0.39f, 0.52f)
        val cardWidth = 0.125f
        val top = 0.88f
        val bottom = 0.99f

        val brightness = leftFractions.mapNotNull { left ->
            val rect = Rect(
                (left * w).toInt().coerceIn(0, w - 1),
                (top * h).toInt().coerceIn(0, h - 1),
                (min(0.99f, left + cardWidth) * w).toInt().coerceIn(1, w),
                (bottom * h).toInt().coerceIn(1, h)
            )
            if (rect.width() < 2 || rect.height() < 2) return@mapNotNull null
            val crop = Bitmap.createBitmap(frame, rect.left, rect.top, rect.width(), rect.height())
            try {
                var total = 0L
                var count = 0
                val stepX = max(1, crop.width / 12)
                val stepY = max(1, crop.height / 12)
                for (y in 0 until crop.height step stepY) {
                    for (x in 0 until crop.width step stepX) {
                        val c = crop.getPixel(x, y)
                        val r = (c shr 16) and 0xff
                        val g = (c shr 8) and 0xff
                        val b = c and 0xff
                        total += (r * 299 + g * 587 + b * 114) / 1000
                        count++
                    }
                }
                if (count > 0) (total / count).toInt() else 0
            } finally {
                crop.recycle()
            }
        }

        return Result(brightness.size, w, h, brightness)
    }
}
