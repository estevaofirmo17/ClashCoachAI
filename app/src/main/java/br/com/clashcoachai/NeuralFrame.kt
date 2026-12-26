package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.roundToInt

class NeuralFrame(val pixels: IntArray, val geom: NeuralBoxes.Geometry, val capturedAt: Long) {
    companion object {
        const val WIDTH=640
        const val HEIGHT=960
        /** Letterbox raw arena pixels; omit both hand bars and cover our overlay. */
        fun capture(frame: Bitmap, overlay: Rect?, now: Long): NeuralFrame {
            val crop=Rect(0,(frame.height*.16f).toInt(),frame.width,(frame.height*.89f).toInt())
            require(crop.width()>0 && crop.height()>0)
            val ratio=minOf(WIDTH.toFloat()/crop.width(),HEIGHT.toFloat()/crop.height())
            val w=(crop.width()*ratio).roundToInt().coerceIn(1,WIDTH)
            val h=(crop.height()*ratio).roundToInt().coerceIn(1,HEIGHT)
            val left=(WIDTH-w)/2
            val top=(HEIGHT-h)/2
            val to=RectF(left.toFloat(),top.toFloat(),(left+w).toFloat(),(top+h).toFloat())
            val dst=Bitmap.createBitmap(WIDTH,HEIGHT,Bitmap.Config.ARGB_8888)
            val pixels=IntArray(WIDTH*HEIGHT)
            val neutral=Color.rgb(114,114,114)
            val mask=overlay?.let { Rect(it).apply { inset(-10,-10) } }
            val occluded=if(mask!=null && mask.intersect(crop)) RectF(
                left+(mask.left-crop.left)*w.toFloat()/crop.width(),
                top+(mask.top-crop.top)*h.toFloat()/crop.height(),
                left+(mask.right-crop.left)*w.toFloat()/crop.width(),
                top+(mask.bottom-crop.top)*h.toFloat()/crop.height()
            ) else RectF()
            try {
                val canvas=Canvas(dst)
                canvas.drawColor(neutral)
                canvas.drawBitmap(frame,crop,to,Paint(Paint.FILTER_BITMAP_FLAG))
                if(!occluded.isEmpty) canvas.drawRect(occluded,Paint().apply { color=neutral })
                dst.getPixels(pixels,0,WIDTH,0,0,WIDTH,HEIGHT)
            } finally { dst.recycle() }
            return NeuralFrame(pixels,NeuralBoxes.Geometry(left.toFloat(),top.toFloat(),w.toFloat(),h.toFloat(),
                occluded.left,occluded.top,occluded.right,occluded.bottom),now)
        }
    }
}
