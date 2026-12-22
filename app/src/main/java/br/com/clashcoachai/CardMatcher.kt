package br.com.clashcoachai

import android.content.Context
import android.graphics.Bitmap
import kotlin.math.abs

class CardMatcher(context: Context) {
    val names = listOf("Pirotécnica", "Valquíria", "Princesa", "Bola de Fogo", "Flechas", "Barril de Goblins", "Goblins", "Tesla")
    private val prefs = context.getSharedPreferences("card_refs_v1", Context.MODE_PRIVATE)
    private val refs = names.map { name -> prefs.getString(name, null)?.split(',')?.mapNotNull { it.toIntOrNull() }?.toIntArray()?.takeIf { it.size == 432 } }.toMutableList()
    fun count() = refs.count { it != null }
    fun save(index: Int, sample: IntArray) {
        refs[index] = sample.copyOf()
        prefs.edit().putString(names[index], sample.joinToString(",")).apply()
    }
    fun sample(frame: Bitmap, slot: Int): IntArray {
        val left = 0.13f + slot * 0.13f
        val out = IntArray(432)
        var i = 0
        for (y in 0 until 12) for (x in 0 until 12) {
            val px = ((left + 0.018f + x / 11f * 0.085f) * frame.width).toInt().coerceIn(0, frame.width - 1)
            val py = ((0.90f + y / 11f * 0.06f) * frame.height).toInt().coerceIn(0, frame.height - 1)
            val c = frame.getPixel(px, py)
            out[i++] = (c shr 16) and 255
            out[i++] = (c shr 8) and 255
            out[i++] = c and 255
        }
        return out
    }
    fun identify(sample: IntArray): String {
        if (count() < names.size) return "Calibrar"
        val scores = refs.mapIndexedNotNull { index, ref -> ref?.let { index to sample.indices.sumOf { k -> abs(sample[k] - it[k]) }.toDouble() / sample.size } }.sortedBy { it.second }
        val best = scores.firstOrNull() ?: return "Desconhecida"
        if (best.second > 38 || scores.getOrNull(1)?.let { it.second - best.second < 5 } == true) return "Desconhecida"
        return names[best.first]
    }
}
