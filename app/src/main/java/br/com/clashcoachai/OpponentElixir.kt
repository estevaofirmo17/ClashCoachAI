package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.roundToInt

/** Optical reading of the visible replay bars. Missing evidence is not zero. */
class OpponentElixir {
    private var anchor: Triple<Int,Int,Int>? = null
    fun reset() { anchor = null }
    fun read(frame: Bitmap, overlay: Rect?): Double? = readBar(frame, overlay, true)
    fun own(frame: Bitmap, overlay: Rect?): Int? = readBar(frame, overlay, false)?.toInt()

    private fun readBar(frame: Bitmap, overlay: Rect?, top: Boolean): Double? {
        val w=frame.width; val h=frame.height
        fun pixel(x:Double,y:Int)=frame.getPixel((w*x).toInt().coerceIn(0,w-1),y.coerceIn(0,h-1))
        fun pink(c:Int):Boolean { val r=c shr 16 and 255; val g=c shr 8 and 255; val b=c and 255; return r>95 && b>90 && r-g>30 && b-g>25 }
        fun border(c:Int):Boolean { val r=c shr 16 and 255; val g=c shr 8 and 255; val b=c and 255; return maxOf(r,g,b)<85 }
        fun empty(c:Int):Boolean { val r=c shr 16 and 255; val g=c shr 8 and 255; val b=c and 255; return if(top) r in 45..160 && r>g+12 && r>b+10 else b in 45..175 && b>r+15 && b>g+12 }
        val start=(h*(if(top) .035 else .935)).toInt()
        val end=(h*(if(top) .105 else .997)).toInt()
        val step=maxOf(1,h/768)
        val candidates=mutableListOf<Pair<Int,Double>>()
        for(y in start..end step step) {
            if(overlay!=null && y in overlay.top until overlay.bottom && overlay.left<w*.97 && overlay.right>w*.10) continue
            if(!border(pixel(.965,y))) continue
            val flags=BooleanArray(100){i->pink(pixel(.105+.85*(i+.5)/100,y))}
            val n=flags.count{it}
            val emptyCount=(0 until 100).count{i->empty(pixel(.105+.85*(i+.5)/100,y))}
            if(n+emptyCount<80) continue
            if(n<3) {
                if(emptyCount>=90 && border(pixel(.50,y-(h*.008).toInt())) && border(pixel(.50,y+(h*.008).toInt()))) candidates.add(y to 0.0)
                continue
            }
            if((0 until 8).count{flags[it]}<3) continue
            val last=flags.indexOfLast{it}
            if(last+1-n>18) continue
            val value=((.105+.85*(last+1)/100-.09)/.87*10).coerceIn(0.0,10.0)
            candidates.add(y to value)
        }
        fun verifiedEmpty(): Double? {
            val a = anchor ?: return null
            if (!top || a.first != w || a.second != h) return null
            val y = a.third
            if (overlay != null && overlay.top < y+step*3 && overlay.bottom > y-step*3 && overlay.left < w*.97 && overlay.right > w*.09) return null
            val rows = (-2..2).count { d ->
                val yy = y+d*step
                border(pixel(.965,yy)) && (0 until 100).count { i -> empty(pixel(.105+.85*(i+.5)/100,yy)) } >= 85 &&
                    (0 until 100).count { i -> pink(pixel(.105+.85*(i+.5)/100,yy)) } <= 1
            }
            return if (rows >= 3) 0.0 else null
        }
        if(candidates.size<3) return verifiedEmpty()
        val groups=mutableListOf<MutableList<Pair<Int,Double>>>()
        for(c in candidates) { if(groups.isEmpty() || c.first-groups.last().last().first>step*2) groups.add(mutableListOf()); groups.last().add(c) }
        val group=groups.maxByOrNull{it.size} ?: return null
        if(group.size<3) return verifiedEmpty()
        val values=group.take(maxOf(3,group.size/2)).map{it.second}.sorted()
        val v=values[values.size/2]
        if(values.count{abs(it-v)<=.6}*4<values.size*3) return null
        if(top && v>0.2) anchor=Triple(w,h,group[group.size/2].first)
        if(v==0.0) return 0.0
        return (v+.08).coerceAtMost(10.0).let { if(it>=9.85) 10.0 else it }
    }
}

/** Independent estimate engine. Call with match-clock elapsed seconds, not wall clock. */
class ElixirEstimate {
    private var value=5.0
    private var last=0.0
    fun reset() { value=5.0; last=0.0 }
    fun advance(elapsed:Double, multiplier:Int):Double {
        if(elapsed>=last) { value=(value+(elapsed-last)*multiplier.coerceIn(1,3)/2.8).coerceAtMost(10.0); last=elapsed }
        return value
    }
    fun spend(cost:Int):Double { require(cost in 0..10); value=(value-cost).coerceAtLeast(0.0); return value }
}
