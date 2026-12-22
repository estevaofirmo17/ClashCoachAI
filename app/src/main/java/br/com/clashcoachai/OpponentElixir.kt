package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.roundToInt

/** Replay-only optical reading; never treats a missing bar as zero. */
class OpponentElixir {
    fun read(frame: Bitmap, overlay: Rect?): Double? {
        val w=frame.width; val h=frame.height
        val bounds=Rect((w*.09).toInt(),(h*.059).toInt(),(w*.96).toInt(),(h*.077).toInt())
        if(overlay!=null && Rect.intersects(bounds,overlay)) return null
        val rows=mutableListOf<Double>()
        for(yf in listOf(.063,.066,.069,.072,.074)) {
            val y=(h*yf).toInt(); var pink=0; var dark=0; var last=-1; var gaps=0; var stopped=false
            for(i in 0 until 100) {
                val x=(w*(.09+.87*(i+.5)/100)).toInt()
                val c=frame.getPixel(x,y); val r=c shr 16 and 255; val g=c shr 8 and 255; val b=c and 255
                val magenta=r>105 && b>100 && r-g>35 && b-g>30
                if(magenta) { pink++; if(!stopped) { last=i; gaps=0 } }
                else { gaps++; if(gaps>=5) stopped=true; if(r<145 && g<125 && b<150) dark++ }
            }
            if(pink>=4 && last>=3 && pink+dark>=65 && pink-last<=5) rows.add((last+1)/10.0)
        }
        if(rows.size<3) return null
        rows.sort(); if(rows.last()-rows.first()>1.2) return null
        return rows[rows.size/2].coerceIn(0.0,10.0)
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
