package br.com.clashcoachai

import android.graphics.Bitmap
import android.graphics.Rect
import kotlin.math.ceil
import kotlin.math.floor

object TroopSceneCapture {
    fun capture(frame: Bitmap, overlay: Rect?): TroopRecognition.Scene {
        val crop = Rect((frame.width*.06f).toInt(), (frame.height*.25f).toInt(),
            (frame.width*.94f).toInt(), (frame.height*.86f).toInt())
        val w = 240
        val h = (w.toFloat()*crop.height()/crop.width()).toInt().coerceAtLeast(1)
        val region = Bitmap.createBitmap(frame,crop.left,crop.top,crop.width(),crop.height())
        val scaled = Bitmap.createScaledBitmap(region,w,h,true)
        val pixels = IntArray(w*h)
        try { scaled.getPixels(pixels,0,w,0,0,w,h) }
        finally { if(scaled !== region && scaled !== frame) scaled.recycle(); if(region !== frame) region.recycle() }
        val mask = overlay?.let { Rect(it).apply { inset(-12,-12) } }
        val blocked = if(mask != null && mask.intersect(crop)) {
            Rect(floor((mask.left-crop.left)*w.toDouble()/crop.width()).toInt().coerceIn(0,w),
                floor((mask.top-crop.top)*h.toDouble()/crop.height()).toInt().coerceIn(0,h),
                ceil((mask.right-crop.left)*w.toDouble()/crop.width()).toInt().coerceIn(0,w),
                ceil((mask.bottom-crop.top)*h.toDouble()/crop.height()).toInt().coerceIn(0,h))
        } else Rect()
        return TroopRecognition.Scene(w,h,pixels,blocked.left,blocked.top,blocked.right,blocked.bottom)
    }
}
