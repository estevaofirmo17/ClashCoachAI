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
    @Synchronized fun count() = refs.count { it.isNotEmpty() }
    @Synchronized fun clear(index: Int) { refs[index].clear(); prefs.edit().remove(names[index]).apply() }
    @Synchronized fun save(index: Int, sample: IntArray) {
        refs[index].add(sample.copyOf())
        while (refs[index].size > 6) refs[index].removeAt(0)
        prefs.edit().putString(names[index], refs[index].joinToString(";") { it.joinToString(",") }).putFloat("offsetX", offsetX).putFloat("offsetY", offsetY).putFloat("spacing", spacing).apply()
    }
    fun sample(frame: Bitmap, slot: Int, dx: Float = 0f, dy: Float = 0f, scale: Float = 1f): IntArray {
        val left = 0.148f + slot * spacing + offsetX
        val out = IntArray(432)
        var i = 0
        for (y in 0 until 12) for (x in 0 until 12) {
            val px = ((left + dx + width * (0.5f + (x / 11f - 0.5f) * scale)) * frame.width).toInt().coerceIn(0, frame.width - 1)
            val py = ((0.90f + offsetY + dy + height * (0.5f + (y / 11f - 0.5f) * scale)) * frame.height).toInt().coerceIn(0, frame.height - 1)
            val c = frame.getPixel(px, py)
            out[i++] = (c shr 16) and 255
            out[i++] = (c shr 8) and 255
            out[i++] = c and 255
        }
        return out
    }
    fun preview(frame: Bitmap, slot: Int): Bitmap {
        val left = ((0.148f + slot * spacing + offsetX) * frame.width).toInt().coerceIn(0, frame.width-1)
        val top = ((0.90f + offsetY) * frame.height).toInt().coerceIn(0, frame.height-1)
        val w = (width * frame.width).toInt().coerceIn(1, frame.width-left)
        val h = (height * frame.height).toInt().coerceIn(1, frame.height-top)
        val crop = Bitmap.createBitmap(frame,left,top,w,h)
        val result = Bitmap.createScaledBitmap(crop, 72, 96, true)
        if (crop !== frame && crop !== result) crop.recycle()
        return if (result === frame) frame.copy(Bitmap.Config.ARGB_8888,false) else result
    }
    private fun gray(a: IntArray): DoubleArray {
        val v = DoubleArray(144) { i -> .299*a[i*3]+.587*a[i*3+1]+.114*a[i*3+2] }
        val mean = v.average()
        val sd = kotlin.math.sqrt(v.sumOf { (it-mean)*(it-mean) } / v.size).coerceAtLeast(12.0)
        return DoubleArray(v.size) { (v[it]-mean)/sd }
    }
    private fun distance(a: IntArray, b: IntArray, ga: DoubleArray, gb: DoubleArray): Double {
        val rgb = a.indices.sumOf { abs(a[it]-b[it]) }.toDouble()/a.size
        val lum = ga.indices.sumOf { abs(ga[it]-gb[it]) } / ga.size
        return minOf(rgb, lum * 42.0 + 5.0)
    }
    @Synchronized fun identify(frame: Bitmap, slot: Int, base: IntArray): String {
        val variants = mutableListOf(base)
        for (scale in listOf(1f,1.12f,1.24f)) for (dy in listOf(0f,-.006f,-.014f)) for (dx in listOf(0f,-.004f,.004f)) {
            if (scale != 1f || dy != 0f || dx != 0f) variants.add(sample(frame,slot,dx,dy,scale))
        }
        val prepared = variants.map { it to gray(it) }
        val scores = refs.mapIndexedNotNull { index, list -> list.minOfOrNull { ref ->
            val g = gray(ref)
            prepared.minOf { (a,ga) -> distance(a,ref,ga,g) }
        }?.let { index to it } }.sortedBy { it.second }
        val best = scores.firstOrNull() ?: return "Sem referência"
        val similarity = (100 * (1 - best.second / 255)).toInt()
        val name = if (best.second > 32 || scores.getOrNull(1)?.let { it.second - best.second < 5 } == true) "Desconhecida" else names[best.first]
        return "$name ($similarity%)"
    }
}
