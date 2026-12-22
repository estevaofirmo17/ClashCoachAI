package br.com.clashcoachai

import android.content.Context
import android.graphics.Bitmap
import kotlin.math.abs

class CardMatcher(context: Context) {
    val names = listOf("Pirotécnica", "Valquíria", "Princesa", "Bola de Fogo", "Flechas", "Barril de Goblins", "Goblins", "Tesla")
    private val prefs = context.getSharedPreferences("card_refs_v2", Context.MODE_PRIVATE)
    private val refs = names.map { name -> prefs.getString(name, "").orEmpty().split(';').mapNotNull { row -> row.split(',').mapNotNull { it.toIntOrNull() }.toIntArray().takeIf { it.size == 432 } }.toMutableList() }
    @Volatile var offsetX = prefs.getFloat("offsetX", 0f)
    @Volatile var offsetY = prefs.getFloat("offsetY", 0f)
    @Volatile var spacing = prefs.getFloat("spacing", 0.13f)
    @Volatile var width = 0.085f
    @Volatile var height = 0.06f
    fun count() = refs.count { it.isNotEmpty() }
    fun clear(index: Int) { refs[index].clear(); prefs.edit().remove(names[index]).apply() }
    fun save(index: Int, sample: IntArray) {
        refs[index].add(sample.copyOf())
        while (refs[index].size > 6) refs[index].removeAt(0)
        prefs.edit().putString(names[index], refs[index].joinToString(";") { it.joinToString(",") }).putFloat("offsetX", offsetX).putFloat("offsetY", offsetY).putFloat("spacing", spacing).apply()
    }
    fun sample(frame: Bitmap, slot: Int): IntArray {
        val left = 0.148f + slot * spacing + offsetX
        val out = IntArray(432)
        var i = 0
        for (y in 0 until 12) for (x in 0 until 12) {
            val px = ((left + x / 11f * width) * frame.width).toInt().coerceIn(0, frame.width - 1)
            val py = ((0.90f + offsetY + y / 11f * height) * frame.height).toInt().coerceIn(0, frame.height - 1)
            val c = frame.getPixel(px, py)
            out[i++] = (c shr 16) and 255
            out[i++] = (c shr 8) and 255
            out[i++] = c and 255
        }
        return out
    }
    fun identify(sample: IntArray): String {
        val scores = refs.mapIndexedNotNull { index, list -> list.minOfOrNull { ref -> sample.indices.sumOf { k -> abs(sample[k] - ref[k]) }.toDouble() / sample.size }?.let { index to it } }.sortedBy { it.second }
        val best = scores.firstOrNull() ?: return "Sem referência"
        val similarity = (100 * (1 - best.second / 255)).toInt()
        val name = if (best.second > 38 || scores.getOrNull(1)?.let { it.second - best.second < 5 } == true) "Desconhecida" else names[best.first]
        return "$name ($similarity%)"
    }
}
