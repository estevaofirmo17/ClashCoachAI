package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.abs
import java.util.Locale

class ArenaActivityAnalyzer {
    private val side = 96
    var mapCells = IntArray(48) { -1 }; private set
    private var previous: IntArray? = null
    private var previousValid: BooleanArray? = null
    private val smooth = DoubleArray(4) { -1.0 }
    fun reset() { previous = null; previousValid = null; smooth.fill(-1.0); mapCells = IntArray(48) { -1 } }
    fun analyze(frame: Bitmap, overlay: Rect?): String {
        val w = frame.width; val h = frame.height
        val crop = Rect((w*.06f).toInt(), (h*.25f).toInt(), (w*.94f).toInt(), (h*.86f).toInt())
        val region = Bitmap.createBitmap(frame,crop.left,crop.top,crop.width(),crop.height())
        val small = Bitmap.createScaledBitmap(region,side,side,true)
        val pixels = IntArray(side*side)
        try { small.getPixels(pixels,0,side,0,0,side,side) }
        finally { if (small !== region && small !== frame) small.recycle(); if (region !== frame) region.recycle() }
        val mask = overlay?.let { Rect(it).apply { inset(-8,-8) } }
        val valid = BooleanArray(pixels.size) { i ->
            val x = crop.left + (i%side+.5f)*crop.width()/side
            val y = crop.top + (i/side+.5f)*crop.height()/side
            mask == null || !mask.contains(x.toInt(),y.toInt())
        }
        val old = previous; val oldValid = previousValid
        previous = pixels; previousValid = valid
        if (old == null || oldValid == null) return "Arena: aguardando quadro"
        val count = IntArray(4); val changed = IntArray(4)
        val cellCount = IntArray(48); val cellMotion = IntArray(48)
        val comparable = BooleanArray(pixels.size) { valid[it] && oldValid[it] }
        fun channel(c:Int, shift:Int) = (c shr shift) and 255
        // Remove common brightness/color shifts using median signed channel differences.
        val shifts = intArrayOf(16,8,0)
        val bias = shifts.map { s ->
            val hist = IntArray(511); var n=0
            for(i in pixels.indices) if(comparable[i]) { hist[channel(pixels[i],s)-channel(old[i],s)+255]++; n++ }
            var sum=0; var med=0
            if(n>0) for(j in hist.indices) { sum+=hist[j]; if(sum*2>=n) { med=j-255; break } }
            med
        }
        val motion = BooleanArray(pixels.size) { i -> comparable[i] && shifts.indices.sumOf { k -> abs(channel(pixels[i],shifts[k])-channel(old[i],shifts[k])-bias[k]) } >= 190 }
        for(i in pixels.indices) {
            if(!comparable[i]) continue
            val x=i%side; val y=i/side
            val q=(if(y<side/2) 0 else 2)+(if(x<side/2) 0 else 1)
            count[q]++
            val cell = (y/12)*6 + x/16
            cellCount[cell]++
            if(motion[i]) {
                var neighbors=0
                for(dy in -1..1) for(dx in -1..1) if(x+dx in 0 until side && y+dy in 0 until side && motion[(y+dy)*side+x+dx]) neighbors++
                if(neighbors>=7) { changed[q]++; cellMotion[cell]++ }
            }
        }
        mapCells = IntArray(48) { i -> if(cellCount[i]<96) -1 else (100.0*cellMotion[i]/cellCount[i]).toInt() }
        fun label(q:Int):String {
            val coverage=100*count[q]/(side*side/4)
            if(coverage<20) { smooth[q]=-1.0; return "s/dados" }
            val pct=100.0*changed[q]/count[q]
            smooth[q]=if(smooth[q]<0) pct else .35*pct+.65*smooth[q]
            val v=smooth[q]; val level=if(v<1) "B" else if(v<5) "M" else "A"
            return "$level ${String.format(Locale.US,"%.1f",v)}%"+(if(coverage<90) " (${coverage}% vis.)" else "")
        }
        return "Arena (E/D):\nSup: ${label(0)} / ${label(1)}\nInf: ${label(2)} / ${label(3)}"
    }
}
