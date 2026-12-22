package br.com.clashcoachai

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** Motion heatmap, not a troop detector. Gray means insufficient visible pixels. */
class ArenaMapView(context: Context): View(context) {
    private var cells = IntArray(48) { -1 }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    fun update(values: IntArray) { cells = values.copyOf(); invalidate() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = resources.displayMetrics.density
        val top = 15*d
        val bottom = height - 14*d
        val cw = width/6f
        val ch = (bottom-top)/8f
        paint.color = -1; paint.textSize = 10*d
        canvas.drawText("Movimento (replay)", 3*d, 11*d, paint)
        for (i in cells.indices) {
            val v = cells[i]
            paint.color = when { v < 0 -> 0xff555555.toInt(); v < 1 -> 0xff294b36.toInt(); v < 5 -> 0xffad831d.toInt(); else -> 0xffe66b43.toInt() }
            val x = (i%6)*cw; val y = top+(i/6)*ch
            canvas.drawRect(x+1,y+1,x+cw-1,y+ch-1,paint)
        }
        paint.color = 0xff8ab8d4.toInt(); paint.strokeWidth = 2*d
        canvas.drawLine(0f,top+4*ch,width.toFloat(),top+4*ch,paint)
        paint.color = -1; paint.textSize = 9*d
        canvas.drawText("Cinza: sem dados", 3*d, height-3*d,paint)
    }
}
