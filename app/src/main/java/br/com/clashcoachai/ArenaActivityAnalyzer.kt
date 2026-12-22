package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.abs
import java.util.Locale

/** Experimental frame difference, not troop recognition. Coordinates based on replay. */
class ArenaActivityAnalyzer {
    private val side = 96
    private var previous: IntArray? = null
    private var previousValid: BooleanArray? = null
    fun reset() { previous = null; previousValid = null }
    fun analyze(frame: Bitmap, overlay: Rect?): String {
        val w = frame.width; val h = frame.height
        val crop = Rect((w*.06f).toInt(), (h*.25f).toInt(), (w*.94f).toInt(), (h*.86f).toInt())
        val region = Bitmap.createBitmap(frame,crop.left,crop.top,crop.width(),crop.height())
        val small = Bitmap.createScaledBitmap(region,side,side,true)
        val pixels = IntArray(side*side)
        try { small.getPixels(pixels,0,side,0,0,side,side) }
        finally { if (small !== region && small !== frame) small.recycle(); if (region !== frame) region.recycle() }
        val valid = BooleanArray(pixels.size) { i ->
            val x = crop.left + (i%side+.5f)*crop.width()/side
            val y = crop.top + (i/side+.5f)*crop.height()/side
            overlay == null || !overlay.contains(x.toInt(),y.toInt())
        }
        val old = previous; val oldValid = previousValid
        previous = pixels; previousValid = valid
        if (old == null || oldValid == null) return "Arena: aguardando quadro"
        val count = IntArray(4); val changed = IntArray(4)
        for (i in pixels.indices) {
            if (!valid[i] || !oldValid[i]) continue
            val q = (if (i/side < side/2) 0 else 2) + (if (i%side < side/2) 0 else 1)
            count[q]++
            val a = pixels[i]; val b = old[i]
            val delta = abs((a shr 16 and 255)-(b shr 16 and 255)) + abs((a shr 8 and 255)-(b shr 8 and 255)) + abs((a and 255)-(b and 255))
            if (delta >= 75) changed[q]++
        }
        fun label(q: Int): String {
            if (count[q] < side*side/8) return "oculta"
            val pct = 100.0*changed[q]/count[q]
            val level = if (pct < 1.0) "B" else if (pct < 5.0) "M" else "A"
            return "$level ${String.format(Locale.US,"%.1f",pct)}%"
        }
        return "Arena (E/D):\nSup: ${label(0)} / ${label(1)}\nInf: ${label(2)} / ${label(3)}"
    }
}
