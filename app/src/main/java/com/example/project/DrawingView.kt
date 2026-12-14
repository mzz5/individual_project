package com.example.project

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import java.io.File

class DrawingView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private data class Stroke(val path: Path, val paint: Paint)
    private var original: Bitmap? = null
    private val strokes = mutableListOf<Stroke>()
    private val area = RectF()
    private var active: Stroke? = null
    private var wasInside = false
    var brushColor = Color.BLACK
    var brushWidth = 12f
    var erasing = false
    var paperColor = Color.WHITE
    var changed = false
        private set

    // Загружает PNG в память, очищает историю штрихов и обновляет холст.
    fun load(file: File) {
        original = BitmapFactory.decodeFile(file.path)
        strokes.clear()
        changed = false
        invalidate()
    }

    // Рисует исходное изображение и все штрихи текущего сеанса на переданном Canvas.
    private fun drawPicture(canvas: Canvas) {
        original?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        for (stroke in strokes) canvas.drawPath(stroke.path, stroke.paint)
    }

    // Вписывает рисунок в доступную область с сохранением пропорций и ограничивает рисование холстом.
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bitmap = original ?: return
        val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        val left = (width - bitmap.width * scale) / 2
        val top = (height - bitmap.height * scale) / 2
        area.set(left, top, left + bitmap.width * scale, top + bitmap.height * scale)
        canvas.save()
        canvas.clipRect(area)
        canvas.translate(left, top)
        canvas.scale(scale, scale)
        drawPicture(canvas)
        canvas.restore()
    }

    // Обрабатывает касания: начинает, продолжает и завершает штрих.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val bitmap = original ?: return false
        val scale = area.width() / bitmap.width
        if (scale <= 0f) return false
        val x = (event.x - area.left) / scale
        val y = (event.y - area.top) / scale
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!area.contains(event.x, event.y)) return false
                parent.requestDisallowInterceptTouchEvent(true)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = if (erasing) paperColor else brushColor
                    strokeWidth = brushWidth
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                }
                active = Stroke(Path().apply { moveTo(x, y); lineTo(x + 0.01f, y) }, paint)
                wasInside = true
                strokes.add(active!!)
                changed = true
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.historySize) {
                    addPoint(event.getHistoricalX(i), event.getHistoricalY(i))
                }
                addPoint(event.x, event.y)
            }
            MotionEvent.ACTION_UP -> {
                addPoint(event.x, event.y)
                active = null
                performClick()
                parent.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> {
                active = null
                parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        invalidate()
        return true
    }

    // Добавляет точку внутри холста; после движения снаружи начинает отдельный участок без перемычки.
    private fun addPoint(screenX: Float, screenY: Float) {
        val stroke = active ?: return
        if (!area.contains(screenX, screenY)) {
            // Снаружи не рисуем и не прижимаем координаты к краю.
            wasInside = false
            return
        }
        val bitmap = original ?: return
        val scale = area.width() / bitmap.width
        val x = (screenX - area.left) / scale
        val y = (screenY - area.top) / scale
        if (wasInside) {
            stroke.path.lineTo(x, y)
        } else {
            // Возвращение на холст начинает отдельный участок без перемычки.
            stroke.path.moveTo(x, y)
            stroke.path.lineTo(x + 0.01f, y)
        }
        wasInside = true
    }

    // Сообщает Android о завершённом нажатии, в том числе для служб доступности.
    override fun performClick(): Boolean { super.performClick(); return true }

    // Удаляет последний штрих текущего сеанса и обновляет изображение.
    fun undo() {
        if (strokes.isNotEmpty()) {
            strokes.removeAt(strokes.lastIndex)
            changed = true
            invalidate()
        }
    }

    // Объединяет изображение со штрихами и записывает PNG через AtomicFile.
    fun save(file: File) {
        val bitmap = original ?: return
        val result = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
        try {
            drawPicture(Canvas(result))
            // AtomicFile сохраняет прежний рисунок, если запись не удалась.
            val atomic = android.util.AtomicFile(file)
            val stream = atomic.startWrite()
            try {
                check(result.compress(Bitmap.CompressFormat.PNG, 100, stream))
                atomic.finishWrite(stream)
                changed = false
            } catch (error: Exception) {
                atomic.failWrite(stream)
                throw error
            }
        } finally { result.recycle() }
    }
}
