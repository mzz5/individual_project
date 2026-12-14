package com.example.project

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DrawingDatabaseTest {
    @Test
    // Проверяет перенос старых рисунков и операции SQLite, сохраняя исходные файлы и цвета.
    fun migrationAndCrudPreserveFilesAndColors() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-drawings-${System.nanoTime()}.db"
        val folder = File(context.cacheDir, name).apply { mkdirs() }
        var database: DrawingDatabase? = null
        try {
            val old = File(folder, "Старый.png").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            assertTrue(old.setLastModified(100000L))
            val oldDate = old.lastModified()
            File(folder, "Старый.color").writeText("#FFF9EF")
            database = DrawingDatabase(context, name, folder)
            val imported = database.getAll().single()
            assertEquals("Старый", imported.title)
            assertEquals(oldDate, imported.updatedAt)
            assertEquals("#FFF9EF", database.getPaperColor(old))
            assertArrayEquals(byteArrayOf(1, 2, 3), old.readBytes())
            database.close()
            database = DrawingDatabase(context, name, folder)
            assertEquals(1, database.getAll().size)

            val fresh = File(folder, "Новый 'рисунок'.png").apply { writeBytes(byteArrayOf(4)) }
            database.add(fresh, "#EEEEEE")
            assertEquals(2, database.getAll().size)
            assertEquals(fresh.name, database.getAll().first().fileName)
            assertEquals("#EEEEEE", database.getPaperColor(fresh))
            assertTrue(old.setLastModified(fresh.lastModified() + 10000))
            database.updateDate(old)
            assertEquals(old.name, database.getAll().first().fileName)
            assertEquals(old.lastModified(), database.getAll().first().updatedAt)
            database.delete(fresh)
            assertEquals(1, database.getAll().size)
            database.delete(old)
            assertTrue(database.getAll().isEmpty())
        } finally {
            database?.close()
            context.deleteDatabase(name)
            folder.listFiles()?.forEach { it.delete() }
            folder.delete()
        }
    }
}
