package com.example.project

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File

// В SQLite храним сведения, а само изображение остаётся PNG-файлом.
data class DrawingRecord(
    val fileName: String,
    val title: String,
    val paperColor: String,
    val updatedAt: Long
)

class DrawingDatabase(
    context: Context,
    name: String = "drawings.db",
    private val folder: File = File(context.filesDir, "drawings")
) : SQLiteOpenHelper(context, name, null, 1) {

    // Создаёт таблицу рисунков и переносит в неё сведения о старых PNG-файлах.
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""
            CREATE TABLE drawings (
                file_name TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                paper_color TEXT NOT NULL,
                updated_at INTEGER NOT NULL
            )
        """.trimIndent())
        // onCreate вызывается один раз. Старые PNG не изменяются и не удаляются.
        folder.listFiles()?.filter { it.isFile && it.extension.equals("png", true) }
            ?.forEach { file ->
                val colorFile = File(folder, "${file.nameWithoutExtension}.color")
                val color = if (colorFile.exists()) colorFile.readText().trim() else "#FFFFFF"
                val values = valuesFor(file, color)
                db.insertOrThrow("drawings", null, values)
            }
    }

    // Обрабатывает повышение версии схемы БД; для первой версии изменений пока нет.
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // В первой версии схемы обновлений пока нет.
    }

    // Собирает имя файла, название, цвет бумаги и дату изменения для записи в SQLite.
    private fun valuesFor(file: File, paperColor: String) = ContentValues().apply {
        put("file_name", file.name)
        put("title", file.nameWithoutExtension)
        put("paper_color", paperColor)
        put("updated_at", file.lastModified())
    }

    // Добавляет сведения о новом рисунке в таблицу drawings.
    fun add(file: File, paperColor: String) {
        val values = valuesFor(file, paperColor)
        writableDatabase.insertOrThrow("drawings", null, values)
    }

    // Читает все рисунки из БД, сначала показывая недавно изменённые.
    fun getAll(): List<DrawingRecord> {
        val drawings = mutableListOf<DrawingRecord>()
        readableDatabase.rawQuery(
            "SELECT file_name, title, paper_color, updated_at FROM drawings ORDER BY updated_at DESC, title ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                drawings.add(DrawingRecord(
                    cursor.getString(0), cursor.getString(1),
                    cursor.getString(2), cursor.getLong(3)
                ))
            }
        }
        return drawings
    }

    // Возвращает сохранённый цвет бумаги рисунка или белый цвет при отсутствии записи.
    fun getPaperColor(file: File): String {
        readableDatabase.rawQuery(
            "SELECT paper_color FROM drawings WHERE file_name = ?", arrayOf(file.name)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else "#FFFFFF"
        }
    }

    // Обновляет дату изменения рисунка в БД по текущей дате PNG-файла.
    fun updateDate(file: File) {
        val values = ContentValues().apply { put("updated_at", file.lastModified()) }
        check(writableDatabase.update("drawings", values, "file_name = ?", arrayOf(file.name)) == 1)
    }

    // Удаляет запись рисунка из БД; сам PNG удаляется отдельно.
    fun delete(file: File) {
        writableDatabase.delete("drawings", "file_name = ?", arrayOf(file.name))
    }
}
