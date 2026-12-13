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

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // В первой версии схемы обновлений пока нет.
    }

    private fun valuesFor(file: File, paperColor: String) = ContentValues().apply {
        put("file_name", file.name)
        put("title", file.nameWithoutExtension)
        put("paper_color", paperColor)
        put("updated_at", file.lastModified())
    }

    fun add(file: File, paperColor: String) {
        val values = valuesFor(file, paperColor)
        writableDatabase.insertOrThrow("drawings", null, values)
    }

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

    fun getPaperColor(file: File): String {
        readableDatabase.rawQuery(
            "SELECT paper_color FROM drawings WHERE file_name = ?", arrayOf(file.name)
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getString(0) else "#FFFFFF"
        }
    }

    fun updateDate(file: File) {
        val values = ContentValues().apply { put("updated_at", file.lastModified()) }
        check(writableDatabase.update("drawings", values, "file_name = ?", arrayOf(file.name)) == 1)
    }

    fun delete(file: File) {
        writableDatabase.delete("drawings", "file_name = ?", arrayOf(file.name))
    }
}
