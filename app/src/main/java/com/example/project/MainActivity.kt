package com.example.project

import android.os.Bundle
import android.graphics.BitmapFactory
import android.graphics.Bitmap
import android.graphics.Color
import android.widget.EditText
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import android.view.View
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {
    private val preferences by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private val database by lazy { DrawingDatabase(this) }
    private var currentScreen = "menu"
    private var drawingFile: File? = null
    private var drawingView: DrawingView? = null

    // Подготавливает окно и БД, восстанавливает экран и настраивает системную кнопку «Назад».
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        database.writableDatabase // Создаём БД и импортируем старые рисунки при первом запуске.
        applyKeepScreenOn()
        when (savedInstanceState?.getString("currentScreen")) {
            "settings" -> showSettings()
            "canvasMenu" -> showCanvasMenu()
            "gallery" -> showGallery()
            "newCanvas" -> showNewCanvas()
            "canvasPreview" -> {
                val name = savedInstanceState.getString("drawingFile")
                val file = name?.let { File(filesDir, "drawings/$it") }
                if (file != null && file.exists()) showCanvasPreview(file) else showGallery()
            }
            else -> showMenu()
        }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            // Возвращает к предыдущему меню или обрабатывает выход с текущего экрана.
            override fun handleOnBackPressed() {
                when (currentScreen) {
                    "gallery", "newCanvas" -> showCanvasMenu()
                    "canvasPreview" -> leaveCanvas()
                    "menu" -> finish()
                    else -> showMenu()
                }
            }
        })
    }

    // Показывает главное меню и назначает действия для запуска и настроек.
    private fun showMenu() {
        currentScreen = "menu"
        setContentView(R.layout.activity_main)
        findViewById<ImageButton>(R.id.settingsButton).setOnClickListener { showSettings() }
        findViewById<View>(R.id.main).setOnClickListener {
            showCanvasMenu()
        }
    }

    // Открывает выбор между новым холстом и сохранёнными рисунками.
    private fun showCanvasMenu() {
        currentScreen = "canvasMenu"
        setContentView(R.layout.activity_canvas_menu)
        findViewById<View>(R.id.canvasMenuBackButton).setOnClickListener { showMenu() }
        findViewById<View>(R.id.continueButton).setOnClickListener {
            showGallery()
        }
        findViewById<View>(R.id.newCanvasButton).setOnClickListener {
            showNewCanvas()
        }
    }

    // Показывает параметры нового холста, проверяет название и создаёт PNG с записью в БД.
    private fun showNewCanvas() {
        currentScreen = "newCanvas"
        setContentView(R.layout.activity_new_canvas)
        val folder = File(filesDir, "drawings")
        val nameInput = findViewById<EditText>(R.id.canvasNameInput)
        var number = 1
        while (File(folder, "Рисунок $number.png").exists()) number++
        nameInput.setText("Рисунок $number")
        val sizeSpinner = findViewById<Spinner>(R.id.canvasSizeSpinner)
        sizeSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Небольшой — 800 × 450", "Средний — 1280 × 720", "Большой — 1920 × 1080"))
        sizeSpinner.setSelection(1)
        val colorSpinner = findViewById<Spinner>(R.id.canvasColorSpinner)
        colorSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf("Белый", "Кремовый", "Светло-серый"))
        findViewById<View>(R.id.newCanvasBackButton).setOnClickListener { showCanvasMenu() }
        findViewById<View>(R.id.createCanvasButton).setOnClickListener {
            val name = nameInput.text.toString().trim()
            if (name.isEmpty() || name.any { it in "/\\" }) {
                nameInput.error = "Введите название без слешей"
                return@setOnClickListener
            }
            val file = File(folder, "$name.png")
            if (file.exists()) {
                nameInput.error = "Рисунок с таким названием уже есть"
                return@setOnClickListener
            }
            val sizes = listOf(800 to 450, 1280 to 720, 1920 to 1080)
            val (width, height) = sizes[sizeSpinner.selectedItemPosition]
            val colors = listOf("#FFFFFF", "#FFF9EF", "#EEEEEE")
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.parseColor(colors[colorSpinner.selectedItemPosition]))
            try {
                check(folder.isDirectory || folder.mkdirs())
                file.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                database.add(file, colors[colorSpinner.selectedItemPosition])
            } catch (_: Exception) {
                file.delete()
                Toast.makeText(this, "Не удалось создать холст", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            } finally {
                bitmap.recycle()
            }
            showCanvasPreview(file)
        }
    }

    // Открывает рисунок для редактирования и подключает кнопки инструментов.
    private fun showCanvasPreview(file: File) {
        currentScreen = "canvasPreview"
        drawingFile = file
        setContentView(R.layout.activity_canvas_preview)
        findViewById<TextView>(R.id.canvasPreviewTitle).text = file.nameWithoutExtension
        val canvas = findViewById<DrawingView>(R.id.drawingView)
        drawingView = canvas
        canvas.paperColor = Color.parseColor(database.getPaperColor(file))
        canvas.load(file)
        val brush = findViewById<TextView>(R.id.brushButton)
        val eraser = findViewById<TextView>(R.id.eraserButton)
        // Переключает кисть и ластик и выделяет выбранный инструмент.
        fun selectTool(erase: Boolean) {
            canvas.erasing = erase
            brush.alpha = if (erase) 0.45f else 1f
            eraser.alpha = if (erase) 1f else 0.45f
        }
        selectTool(false)
        brush.setOnClickListener { selectTool(false) }
        eraser.setOnClickListener { selectTool(true) }
        findViewById<View>(R.id.colorButton).setOnClickListener {
            val colors = listOf("#292929", "#E77C61", "#E7B94F", "#79A99A", "#80AFC3", "#AA90BE")
            AlertDialog.Builder(this).setTitle("Цвет кисти")
                .setItems(arrayOf("Чёрный", "Красный", "Жёлтый", "Зелёный", "Голубой", "Фиолетовый")) { _, index ->
                    canvas.brushColor = Color.parseColor(colors[index])
                    findViewById<TextView>(R.id.colorButton).setTextColor(canvas.brushColor)
                    selectTool(false)
                }.show()
        }
        findViewById<View>(R.id.widthButton).setOnClickListener {
            AlertDialog.Builder(this).setTitle("Толщина линии")
                .setItems(arrayOf("Тонкая", "Средняя", "Толстая")) { _, index ->
                    canvas.brushWidth = listOf(4f, 12f, 28f)[index]
                }.show()
        }
        findViewById<View>(R.id.undoButton).setOnClickListener { canvas.undo() }
        findViewById<View>(R.id.saveButton).setOnClickListener {
            if (saveDrawing()) Toast.makeText(this, "Рисунок сохранён", Toast.LENGTH_SHORT).show()
        }
        findViewById<View>(R.id.canvasPreviewBackButton).setOnClickListener { leaveCanvas() }
    }

    // Сохраняет изменения рисунка и дату в БД; при ошибке возвращает false.
    private fun saveDrawing(): Boolean {
        val canvas = drawingView ?: return true
        val file = drawingFile ?: return true
        return try {
            if (canvas.changed) canvas.save(file)
            database.updateDate(file)
            true
        } catch (_: Exception) {
            Toast.makeText(this, "Не удалось сохранить рисунок", Toast.LENGTH_SHORT).show()
            false
        }
    }

    // При необходимости запрашивает подтверждение, затем сохраняет рисунок и выходит в галерею.
    private fun leaveCanvas() {
        // Переходит в галерею только после успешного сохранения рисунка.
        fun saveAndLeave() {
            if (saveDrawing()) {
                drawingView = null
                drawingFile = null
                showGallery()
            }
        }
        if (preferences.getBoolean("confirmExit", true)) {
            AlertDialog.Builder(this).setTitle("Выйти с холста?")
                .setMessage("Рисунок будет сохранён.")
                .setPositiveButton("Сохранить и выйти") { _, _ -> saveAndLeave() }
                .setNegativeButton("Остаться", null).show()
        } else saveAndLeave()
    }

    // Пытается сохранить открытый рисунок, когда окно теряет активность.
    override fun onPause() {
        super.onPause()
        if (currentScreen == "canvasPreview") saveDrawing()
    }

    // Загружает рисунки из БД и создаёт карточки с открытием, удалением и статистикой.
    private fun showGallery() {
        currentScreen = "gallery"
        setContentView(R.layout.activity_gallery)
        val folder = File(filesDir, "drawings")
        val drawings = database.getAll().filter { File(folder, it.fileName).exists() }
        val list = findViewById<LinearLayout>(R.id.drawingsList)
        findViewById<View>(R.id.emptyGalleryText).visibility =
            if (drawings.isEmpty()) View.VISIBLE else View.GONE
        val dateFormat = SimpleDateFormat("dd.MM.yyyy · HH:mm", Locale.getDefault())
        for (drawing in drawings) {
            val file = File(folder, drawing.fileName)
            val card = layoutInflater.inflate(R.layout.item_drawing, list, false)
            // Уменьшаем изображение при чтении, чтобы превью не занимало лишнюю память.
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, options)
            options.inSampleSize = 1
            while (options.outWidth / options.inSampleSize > 800 ||
                options.outHeight / options.inSampleSize > 400) {
                options.inSampleSize *= 2
            }
            options.inJustDecodeBounds = false
            card.findViewById<ImageView>(R.id.drawingPreview)
                .setImageBitmap(BitmapFactory.decodeFile(file.path, options))
            card.findViewById<TextView>(R.id.drawingName).text = drawing.title
            card.findViewById<TextView>(R.id.drawingDate).text = dateFormat.format(Date(drawing.updatedAt))
            card.setOnClickListener { showCanvasPreview(file) }
            card.findViewById<View>(R.id.deleteDrawingButton).setOnClickListener {
                AlertDialog.Builder(this)
                    .setTitle("Удалить рисунок?")
                    .setMessage("«${file.nameWithoutExtension}» будет удалён без возможности восстановления.")
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Удалить") { _, _ ->
                        try {
                            check(file.delete())
                            // Удаляем также цвет бумаги и резервные файлы AtomicFile.
                            android.util.AtomicFile(file).delete()
                            database.delete(file)
                            val colorFile = File(file.parentFile, "${file.nameWithoutExtension}.color")
                            if (colorFile.exists()) check(colorFile.delete())
                            Toast.makeText(this, "Рисунок удалён", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) {
                            Toast.makeText(this, "Не удалось удалить все файлы рисунка", Toast.LENGTH_SHORT).show()
                        }
                        showGallery()
                    }.show()
            }
            list.addView(card)
        }
        findViewById<View>(R.id.galleryBackButton).setOnClickListener { showCanvasMenu() }
        findViewById<View>(R.id.statisticsButton).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Статистика")
                .setMessage("Сохранено рисунков: ${drawings.size}")
                .setPositiveButton("Понятно", null)
                .show()
        }
    }

    // Показывает общие настройки и сохраняет изменения переключателей.
    private fun showSettings() {
        currentScreen = "settings"
        setContentView(R.layout.activity_settings)
        findViewById<ImageButton>(R.id.backButton).setOnClickListener { showMenu() }
        findViewById<SwitchCompat>(R.id.keepScreenSwitch).apply {
            isChecked = preferences.getBoolean("keepScreenOn", false)
            setOnCheckedChangeListener { _, checked ->
                preferences.edit().putBoolean("keepScreenOn", checked).apply()
                applyKeepScreenOn()
            }
        }
        findViewById<SwitchCompat>(R.id.confirmExitSwitch).apply {
            isChecked = preferences.getBoolean("confirmExit", true)
            setOnCheckedChangeListener { _, checked ->
                preferences.edit().putBoolean("confirmExit", checked).apply()
            }
        }
        findViewById<View>(R.id.aboutButton).setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Рисуй!")
                .setMessage("Версия 1.0\n\nПростое приложение для рисования.")
                .setPositiveButton("Понятно", null)
                .show()
        }
    }

    // Включает или отключает запрет автоматического выключения экрана по настройке.
    private fun applyKeepScreenOn() {
        if (preferences.getBoolean("keepScreenOn", false)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Закрывает соединение с БД при уничтожении окна.
    override fun onDestroy() {
        database.close()
        super.onDestroy()
    }

    // Запоминает текущий экран и имя открытого рисунка для восстановления окна.
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("currentScreen", currentScreen)
        outState.putString("drawingFile", drawingFile?.name)
        super.onSaveInstanceState(outState)
    }
}
