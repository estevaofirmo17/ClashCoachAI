package br.com.clashcoachai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

/** The screenshot remains in memory; only the selected feature grid is persisted. */
class TroopCalibrationView(context: Context) : View(context) {
    var scene: TroopRecognition.Scene? = null
        private set
    private var bitmap: Bitmap? = null
    private var cx = -1
    private var cy = -1
    var selectionSize = 24
        set(value) { field = value.coerceIn(TroopRecognition.MIN_SIZE, TroopRecognition.MAX_SIZE); invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val imageRect = RectF()
    val selectionValid: Boolean get() = scene?.valid(cx, cy, selectionSize) == true
    fun showScene(value: TroopRecognition.Scene?) {
        bitmap = value?.let { Bitmap.createBitmap(it.pixels, it.width, it.height, Bitmap.Config.ARGB_8888) }
        scene = value
        cx = -1; cy = -1
        invalidate()
    }
    fun learn(label: Int): TroopRecognition.Template? =
        scene?.let { TroopRecognition.learn(it, cx, cy, selectionSize, label) }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xFF101914.toInt())
        val s = scene ?: return
        val b = bitmap ?: return
        val scale = minOf(width.toFloat()/s.width, height.toFloat()/s.height)
        val dw = s.width*scale; val dh = s.height*scale
        imageRect.set((width-dw)/2, (height-dh)/2, (width+dw)/2, (height+dh)/2)
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        canvas.drawBitmap(b, null, imageRect, paint)
        if(s.blockedRight>s.blockedLeft && s.blockedBottom>s.blockedTop) {
            paint.color = 0xE0444444.toInt()
            canvas.drawRect(imageRect.left+s.blockedLeft*scale, imageRect.top+s.blockedTop*scale,
                imageRect.left+s.blockedRight*scale, imageRect.top+s.blockedBottom*scale, paint)
        }
        if(cx>=0 && cy>=0) {
            val left=imageRect.left+(cx-selectionSize/2)*scale
            val top=imageRect.top+(cy-selectionSize/2)*scale
            paint.style=Paint.Style.STROKE; paint.strokeWidth=3f
            paint.color=if(selectionValid) 0xFF00FF9A.toInt() else Color.RED
            canvas.drawRect(left,top,left+selectionSize*scale,top+selectionSize*scale,paint)
            paint.style=Paint.Style.FILL
        }
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val s=scene ?: return false
        if(event.actionMasked==MotionEvent.ACTION_DOWN || event.actionMasked==MotionEvent.ACTION_MOVE ||
            event.actionMasked==MotionEvent.ACTION_UP) {
            if(event.actionMasked==MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
            if(imageRect.contains(event.x,event.y)) {
                cx=((event.x-imageRect.left)*s.width/imageRect.width()).toInt()
                cy=((event.y-imageRect.top)*s.height/imageRect.height()).toInt()
                invalidate()
            }
            if(event.actionMasked==MotionEvent.ACTION_UP) { parent?.requestDisallowInterceptTouchEvent(false); performClick() }
            return true
        }
        if(event.actionMasked==MotionEvent.ACTION_CANCEL) { parent?.requestDisallowInterceptTouchEvent(false); return true }
        return false
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
