package com.example.project

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DrawingBoundsTest {
    // Проверяет, что кисть не рисует по границе и не соединяет участки через движение снаружи.
    @Test fun brushDoesNotDrawOnBorderOrConnectAcrossOutside() = checkBounds(false)
    // Проверяет, что ластик не стирает границу и не соединяет участки через движение снаружи.
    @Test fun eraserDoesNotEraseBorderOrConnectAcrossOutside() = checkBounds(true)

    // Воспроизводит выход за холст и возвращение, затем проверяет пиксели сохранённого рисунка.
    private fun checkBounds(erase: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val file = File.createTempFile("bounds-", ".png", context.cacheDir)
            val background = if (erase) Color.BLACK else Color.WHITE
            val strokeColor = if (erase) Color.WHITE else Color.BLACK
            val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(background)
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            try {
                val parent = FrameLayout(context)
                val view = DrawingView(context, null).apply {
                    brushWidth = 4f
                    erasing = erase
                    load(file)
                }
                parent.addView(view)
                view.layout(0, 0, 200, 100)
                val preview = Bitmap.createBitmap(200, 100, Bitmap.Config.ARGB_8888)
                view.draw(Canvas(preview)) // Холст занимает x=50..150.
                preview.recycle()
                var time = 0L
                // Передаёт элементу рисования одно касание с заданным действием и координатами.
                fun touch(action: Int, x: Float, y: Float) {
                    val event = MotionEvent.obtain(0L, time++, action, x, y, 0)
                    try { view.onTouchEvent(event) } finally { event.recycle() }
                }
                touch(MotionEvent.ACTION_DOWN, 70f, 20f)
                touch(MotionEvent.ACTION_MOVE, 80f, 20f)
                touch(MotionEvent.ACTION_MOVE, 170f, 20f)
                touch(MotionEvent.ACTION_MOVE, 170f, 80f)
                touch(MotionEvent.ACTION_MOVE, 120f, 80f)
                touch(MotionEvent.ACTION_MOVE, 130f, 80f)
                touch(MotionEvent.ACTION_UP, 180f, 95f)
                view.save(file)
                val result = BitmapFactory.decodeFile(file.path)
                try {
                    assertEquals(background, result.getPixel(99, 50)) // Нет линии по краю.
                    assertEquals(background, result.getPixel(50, 50)) // Нет перемычки.
                    assertEquals(background, result.getPixel(99, 95)) // Отпускание снаружи.
                    assertEquals(strokeColor, result.getPixel(25, 20))
                    assertEquals(strokeColor, result.getPixel(75, 80))
                } finally { result.recycle() }
            } finally { file.delete() }
        }
    }
}
