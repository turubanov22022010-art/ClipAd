package com.clipad.app

import androidx.activity.ComponentActivity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import android.widget.MediaController
import androidx.activity.result.contract.ActivityResultContracts

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("clipad_settings", MODE_PRIVATE) }
    private var sourceUri: Uri? = null
    private var adUri: Uri? = null
    private var outputTreeUri: Uri? = null
    private lateinit var sourceInfo: TextView
    private lateinit var adInfo: TextView
    private lateinit var folderInfo: TextView
    private lateinit var cropInfo: TextView
    private lateinit var statusInfo: TextView
    private lateinit var exportButton: Button

    private val sourcePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) acceptVideo(uri, true)
    }
    private val adPicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) acceptVideo(uri, false)
    }
    private val folderPicker = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                outputTreeUri = uri
                prefs.edit().putString("output_tree", uri.toString()).apply()
                folderInfo.text = "Папка: " + (uri.lastPathSegment ?: "выбрана")
                statusInfo.text = "Папка сохранена. Можно запускать экспорт."
            } catch (e: Exception) {
                showError("Не удалось сохранить доступ к папке", e)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sourceUri = restoreUri("source_uri")
        adUri = restoreUri("ad_uri")
        outputTreeUri = restoreUri("output_tree")
        buildScreen()
        refreshFileLabels()
    }

    private fun restoreUri(key: String): Uri? = prefs.getString(key, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }

    private fun acceptVideo(uri: Uri, isSource: Boolean) {
        try {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val duration = readDuration(uri)
            if (duration <= 0L) {
                statusInfo.text = "Не удалось определить длительность файла. Выбери другой MP4."
                return
            }
            if (isSource) {
                sourceUri = uri
                prefs.edit().putString("source_uri", uri.toString()).apply()
                sourceInfo.text = "Исходник: ${displayName(uri)}\nДлительность: ${formatDuration(duration)}"
            } else {
                adUri = uri
                prefs.edit().putString("ad_uri", uri.toString()).apply()
                adInfo.text = "Реклама: ${displayName(uri)}\nДлительность: ${formatDuration(duration)}"
            }
            statusInfo.text = if (isSource) "Исходное видео сохранено." else "Рекламный ролик сохранён."
        } catch (e: Exception) {
            showError("Не удалось открыть видео", e)
        }
    }

    private fun readDuration(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(this, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun displayName(uri: Uri): String {
        var name = "видеофайл"
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) name = c.getString(0) ?: name
        }
        return name
    }

    private fun refreshFileLabels() {
        sourceInfo.text = sourceUri?.let { "Исходник: ${displayName(it)}" } ?: "Исходное видео ещё не выбрано"
        adInfo.text = adUri?.let { "Реклама: ${displayName(it)}" } ?: "Рекламный MP4 ещё не выбран"
        folderInfo.text = if (outputTreeUri != null) "Папка сохранения выбрана" else "Папка сохранения не выбрана"
        sourceUri?.let { uri -> runCatching { sourceInfo.text = "Исходник: ${displayName(uri)}\nДлительность: ${formatDuration(readDuration(uri))}" } }
        adUri?.let { uri -> runCatching { adInfo.text = "Реклама: ${displayName(uri)}\nДлительность: ${formatDuration(readDuration(uri))}" } }
    }

    private fun formatDuration(ms: Long): String {
        val total = ms / 1000
        return "%02d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    }

    private fun showError(message: String, error: Exception) {
        statusInfo.text = "$message: ${error.localizedMessage ?: error.javaClass.simpleName}"
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun buildScreen() {
        window.statusBarColor = Color.rgb(13, 16, 24)
        window.navigationBarColor = Color.rgb(13, 16, 24)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(24))
            setBackgroundColor(Color.rgb(13, 16, 24))
        }
        val scroll = ScrollView(this).apply { addView(root) }
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(20), dp(18), dp(20))
            background = roundedBackground(0xFF202C46.toInt(), 0xFF34496F.toInt(), 22)
        }
        hero.addView(label("CLIPAD  •  VIDEO STUDIO", 11f, 0xFF9FC3FF.toInt(), true))
        hero.addView(label("ClipAd", 34f, Color.WHITE, true).apply {
            setPadding(0, dp(5), 0, dp(2))
        })
        hero.addView(label("Вертикальные ролики. Реклама. Готовый монтаж.", 14f, 0xFFD4DDF0.toInt()))
        root.addView(hero, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            bottomMargin = dp(14)
        })
        statusInfo = info("Выбери исходник, рекламу и папку сохранения.")
        statusInfo.setTextColor(0xFFFFD18A.toInt())
        root.addView(statusInfo)

        root.addView(section("1. Исходное видео"))
        root.addView(actionButton("Выбрать исходное видео") { sourcePicker.launch(arrayOf("video/*")) })
        sourceInfo = info("Исходное видео ещё не выбрано")
        root.addView(sourceInfo)

        root.addView(section("2. Рекламный ролик"))
        root.addView(actionButton("Выбрать рекламу (MP4 / MOV)") { adPicker.launch(arrayOf("video/*")) })
        adInfo = info("Рекламный MP4 ещё не выбран")
        root.addView(adInfo)
        root.addView(actionButton("Настроить положение и хромакей") {
            val source = sourceUri
            val ad = adUri
            if (source == null || ad == null) {
                Toast.makeText(this, "Сначала выбери исходное видео и рекламный MP4", Toast.LENGTH_LONG).show()
            } else {
                AdOverlayEditor(this, source, ad, prefs) {
                    statusInfo.text = "Настройки рекламной вставки сохранены."
                }.show()
            }
        })


        root.addView(actionButton("Предпросмотр (5 сек + реклама + 5 сек)") {
            val source = sourceUri
            val ad = adUri
            if (source == null || ad == null) {
                Toast.makeText(this, "Сначала выбери исходное видео и рекламный MP4", Toast.LENGTH_LONG).show()
            } else {
                val settings = VideoExportEngine.Settings(
                    cropProgress = prefs.getInt("crop_offset", 100),
                    keyColor = prefs.getInt("key_color", Color.GREEN),
                    tolerance = prefs.getInt("key_tolerance", 25),
                    overlayX = prefs.getFloat("overlay_x", 38f),
                    overlayY = prefs.getFloat("overlay_y", 170f),
                    overlayWidth = prefs.getInt("overlay_width", 230),
                    overlayHeight = prefs.getInt("overlay_height", 130),
                    useAlpha = prefs.getBoolean("use_alpha", false),
                    outputHeight = prefs.getInt("output_height", 1920)
                )
                statusInfo.text = "Готовлю предпросмотр первого минутного фрагмента…"
                Thread {
                    try {
                        val previewFile = VideoExportEngine(this).createPreview(source, ad, settings) { message ->
                            runOnUiThread { statusInfo.text = message }
                        }
                        runOnUiThread {
                            val player = VideoView(this)
                            val controller = MediaController(this)
                            controller.setAnchorView(player)
                            player.setMediaController(controller)
                            val dialog = android.app.AlertDialog.Builder(this)
                                .setTitle("Предпросмотр готового фрагмента")
                                .setView(player)
                                .setPositiveButton("Закрыть") { _, _ -> player.stopPlayback() }
                                .create()
                            dialog.setOnDismissListener { player.stopPlayback() }
                            dialog.show()
                            dialog.window?.setLayout(
                                (resources.displayMetrics.widthPixels * 0.92f).toInt(),
                                (resources.displayMetrics.heightPixels * 0.78f).toInt()
                            )
                            player.setVideoPath(previewFile.absolutePath)
                            player.setOnPreparedListener { it.isLooping = true; player.start() }
                            statusInfo.text = "Предпросмотр готов. Это первый полный минутный фрагмент с рекламной вставкой."
                        }
                    } catch (error: Throwable) {
                        runOnUiThread {
                            statusInfo.text = "Ошибка предпросмотра: ${error.localizedMessage ?: error.javaClass.simpleName}"
                            Toast.makeText(this, "Не удалось создать предпросмотр", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        })

        root.addView(section("3. Положение кадрирования"))
        cropInfo = info("Смещение по горизонтали: 0%")
        root.addView(cropInfo)
        val seek = SeekBar(this).apply {
            max = 200
            progress = prefs.getInt("crop_offset", 100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    val offset = value - 100
                    cropInfo.text = "Смещение по горизонтали: ${if (offset > 0) "+" else ""}$offset%"
                    if (fromUser) prefs.edit().putInt("crop_offset", value).apply()
                }
                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        }
        root.addView(seek)

        root.addView(section("4. Качество экспорта"))
        val qualityGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        val quality720 = RadioButton(this).apply {
            id = View.generateViewId()
            text = "720p • легче"
            setTextColor(0xFFDCE4F2.toInt())
            textSize = 14f
        }
        val quality1080 = RadioButton(this).apply {
            id = View.generateViewId()
            text = "1080p • чётче"
            setTextColor(0xFFDCE4F2.toInt())
            textSize = 14f
        }
        qualityGroup.addView(quality720)
        qualityGroup.addView(quality1080)
        val savedHeight = prefs.getInt("output_height", 1920)
        qualityGroup.check(if (savedHeight >= 1920) quality1080.id else quality720.id)
        qualityGroup.setOnCheckedChangeListener { _, checkedId ->
            val height = if (checkedId == quality1080.id) 1920 else 1280
            prefs.edit().putInt("output_height", height).apply()
            statusInfo.text = if (height == 1920) "Выбрано 1080p. Экспорт займёт больше времени и места." else "Выбрано 720p. Более быстрая обработка."
        }
        root.addView(qualityGroup)
        root.addView(info("1080p: 1080×1920, до 18 Мбит/с. 720p: 720×1280, до 10 Мбит/с."))

        root.addView(section("5. Папка готовых видео"))
        root.addView(actionButton("Выбрать папку сохранения") { folderPicker.launch(null) })
        folderInfo = info("Папка сохранения не выбрана")
        root.addView(folderInfo)
        exportButton = actionButton("Собрать видео") {
            val source = sourceUri
            val ad = adUri
            val folder = outputTreeUri
            if (source == null || ad == null || folder == null) {
                Toast.makeText(this, "Сначала выбери исходник, рекламу и папку сохранения", Toast.LENGTH_LONG).show()
            } else {
                val settings = VideoExportEngine.Settings(
                    cropProgress = prefs.getInt("crop_offset", 100),
                    keyColor = prefs.getInt("key_color", Color.GREEN),
                    tolerance = prefs.getInt("key_tolerance", 25),
                    overlayX = prefs.getFloat("overlay_x", 38f),
                    overlayY = prefs.getFloat("overlay_y", 170f),
                    overlayWidth = prefs.getInt("overlay_width", 230),
                    overlayHeight = prefs.getInt("overlay_height", 130),
                    useAlpha = prefs.getBoolean("use_alpha", false),
                    outputHeight = prefs.getInt("output_height", 1920)
                )
                exportButton.isEnabled = false
                exportButton.text = "Собираю видео…"
                statusInfo.text = "Задача запущена. Подготавливаю файлы…"
                Thread {
                    try {
                        val files = VideoExportEngine(this).export(source, ad, folder, settings) { message ->
                            runOnUiThread { statusInfo.text = message }
                        }
                        runOnUiThread {
                            statusInfo.text = "Готово. Создано файлов: ${files.size}"
                            exportButton.isEnabled = true
                            exportButton.text = "Собрать видео"
                            android.app.AlertDialog.Builder(this)
                                .setTitle("Экспорт завершён")
                                .setMessage(files.joinToString("\n"))
                                .setPositiveButton("Отлично", null)
                                .show()
                        }
                    } catch (error: Throwable) {
                        runOnUiThread {
                            statusInfo.text = "Ошибка сборки: ${error.localizedMessage ?: error.javaClass.simpleName}"
                            exportButton.isEnabled = true
                            exportButton.text = "Собрать видео"
                            Toast.makeText(this, "Не удалось собрать видео", Toast.LENGTH_LONG).show()
                        }
                    }
                }.start()
            }
        }
        root.addView(exportButton)

        root.addView(actionButton("Проверить план нарезки") {
            val source = sourceUri
            val ad = adUri
            if (source == null || ad == null || outputTreeUri == null) {
                Toast.makeText(this, "Выбери исходник, рекламу и папку сохранения", Toast.LENGTH_LONG).show()
            } else {
                runCatching {
                    val sourceDuration = readDuration(source)
                    val adDuration = readDuration(ad)
                    val segments = SegmentPlanner.create(sourceDuration, adDuration)
                    val remainder = SegmentPlanner.discardedRemainderMs(sourceDuration)
                    val details = buildString {
                        append("Будет создано фрагментов: ${segments.size}\n")
                        append("Длительность каждого после вставки: ${formatDuration(segments.first().expectedOutputDurationMs)}\n")
                        append("Реклама вставляется после первых 30 секунд каждого фрагмента.\n")
                        append("Остаток исходника меньше минуты будет отброшен: ${formatDuration(remainder)}\n\n")
                        segments.take(20).forEach { segment ->
                            append("Фрагмент ${segment.index}: ${formatDuration(segment.sourceStartMs)}–${formatDuration(segment.sourceEndMs)}; реклама с 00:30\n")
                        }
                        if (segments.size > 20) append("…и ещё ${segments.size - 20} фрагм.")
                    }
                    android.app.AlertDialog.Builder(this)
                        .setTitle("План обработки")
                        .setMessage(details)
                        .setPositiveButton("Понятно", null)
                        .show()
                    statusInfo.text = "План рассчитан: ${segments.size} полных минутных фрагментов."
                }.onFailure { showError("Не удалось рассчитать план", it as? Exception ?: Exception(it)) }
            }
        })

        root.addView(section("Параметры обработки"))
        root.addView(info("• Кадр 9:16, экспорт 720p или 1080p / 30 FPS\n• Только полные минутные фрагменты\n• На отметке 00:30 — стоп-кадр и рекламный MP4\n• После рекламы исходное видео продолжится с 00:30\n• Экспорт MP4 выполняется локально через FFmpeg\n• Настройки выбора файлов сохраняются между запусками"))
        setContentView(scroll)
    }

    private fun section(text: String) = label(text, 16f, 0xFFB8D1FF.toInt(), true).apply {
        setPadding(dp(14), dp(12), dp(14), dp(12))
        background = roundedBackground(0xFF1A2232.toInt(), 0xFF29364D.toInt(), 14)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(18)
        lp.bottomMargin = dp(5)
        layoutParams = lp
    }

    private fun info(text: String) = label(text, 13f, 0xFFDCE4F2.toInt()).apply {
        setPadding(dp(12), dp(10), dp(12), dp(10))
        background = roundedBackground(0xFF171E2B.toInt(), 0xFF293448.toInt(), 12)
    }

    private fun label(text: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(null, android.graphics.Typeface.BOLD)
    }

    private fun actionButton(text: String, action: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = roundedBackground(0xFF315D9D.toInt(), 0xFF4779BE.toInt(), 14)
        stateListAnimator = null
        minHeight = dp(48)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(5)
            bottomMargin = dp(3)
        }
    }

    private fun roundedBackground(color: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), stroke)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
