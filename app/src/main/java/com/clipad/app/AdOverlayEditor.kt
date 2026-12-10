package com.clipad.app

import android.app.Activity
import android.app.Dialog
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

class AdOverlayEditor(
    private val activity: Activity,
    private val sourceUri: Uri,
    private val adUri: Uri,
    private val prefs: android.content.SharedPreferences,
    private val onSaved: () -> Unit
) {
    private var keyColor = prefs.getInt("key_color", Color.GREEN)
    private var tolerance = prefs.getInt("key_tolerance", 25)
    private var useAlpha = prefs.getBoolean("use_alpha", false)
    private var overlayX = prefs.getFloat("overlay_x", 38f)
    private var overlayY = prefs.getFloat("overlay_y", 170f)
    private var overlayWidth = prefs.getInt("overlay_width", 230)
    private var overlayHeight = prefs.getInt("overlay_height", 130)
    private var baseBitmap: Bitmap? = null
    private var adBitmap: Bitmap? = null
    private var keyedBitmap: Bitmap? = null
    private lateinit var overlay: ImageView
    private lateinit var keyLabel: TextView
    private lateinit var preview: FrameLayout
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var lastDistance = 0f
    private var moved = false

    fun show() {
        try {
            baseBitmap = frame(sourceUri, 30_000_000L)
            adBitmap = frame(adUri, 100_000L)
            if (baseBitmap == null || adBitmap == null) {
                Toast.makeText(activity, "Не удалось получить кадр одного из видео", Toast.LENGTH_LONG).show()
                return
            }
            showDialog()
        } catch (e: Exception) {
            Toast.makeText(activity, "Ошибка превью: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun frame(uri: Uri, timeUs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(activity, uri)
            val original = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return null
            val ratio = min(1f, 640f / max(original.width, original.height))
            val result = Bitmap.createScaledBitmap(original, (original.width * ratio).toInt().coerceAtLeast(1), (original.height * ratio).toInt().coerceAtLeast(1), true)
            if (result !== original) original.recycle()
            result
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun showDialog() {
        val dialog = Dialog(activity)
        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setBackgroundColor(Color.rgb(20, 24, 34))
        }
        root.addView(TextView(activity).apply {
            text = "Настройка рекламной вставки"
            textSize = 20f
            setTextColor(Color.WHITE)
            setPadding(0, 0, 0, dp(8))
        })
        root.addView(TextView(activity).apply {
            text = "Перетаскивай рекламу одним пальцем, меняй размер двумя. Нажми на цвет фона рекламы, чтобы выбрать его для хромакея."
            textSize = 13f
            setTextColor(0xFFD4D9E4.toInt())
            setPadding(0, 0, 0, dp(10))
        })
        preview = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        val sourceView = ImageView(activity).apply {
            setImageBitmap(baseBitmap)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        preview.addView(sourceView, FrameLayout.LayoutParams(-1, -1))
        overlay = ImageView(activity).apply {
            scaleType = ImageView.ScaleType.FIT_XY
            setOnTouchListener { view, event -> handleTouch(view, event) }
        }
        val params = FrameLayout.LayoutParams(dp(overlayWidth), dp(overlayHeight))
        params.leftMargin = dp(overlayX.toInt())
        params.topMargin = dp(overlayY.toInt())
        preview.addView(overlay, params)
        root.addView(preview, LinearLayout.LayoutParams(dp(300), dp(533)).apply {
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        })
        keyLabel = TextView(activity).apply {
            textSize = 13f
            setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, dp(2))
        }
        root.addView(keyLabel)
        val seekLabel = TextView(activity).apply {
            text = "Допуск хромакея: $tolerance"
            textSize = 13f
            setTextColor(Color.WHITE)
        }
        root.addView(seekLabel)
        root.addView(CheckBox(activity).apply {
            text = "Реклама уже с прозрачностью (MOV с Alpha)"
            setTextColor(Color.WHITE)
            isChecked = useAlpha
            setOnCheckedChangeListener { _, checked ->
                useAlpha = checked
                renderKeyed()
            }
        })
        root.addView(SeekBar(activity).apply {
            max = 255
            progress = tolerance
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    tolerance = value
                    seekLabel.text = "Допуск хромакея: $tolerance"
                    renderKeyed()
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        })
        val buttons = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Button(activity).apply {
            text = "Отмена"
            isAllCaps = false
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(Button(activity).apply {
            text = "Сохранить"
            isAllCaps = false
            setOnClickListener {
                prefs.edit()
                    .putInt("key_color", keyColor)
                    .putInt("key_tolerance", tolerance)
                    .putBoolean("use_alpha", useAlpha)
                    .putFloat("overlay_x", overlayX)
                    .putFloat("overlay_y", overlayY)
                    .putInt("overlay_width", overlayWidth)
                    .putInt("overlay_height", overlayHeight)
                    .apply()
                onSaved()
                dialog.dismiss()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(buttons)
        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            addView(root, ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ))
        }
        dialog.setContentView(scroll)
        renderKeyed()
        dialog.show()
        val maxDialogHeight = (activity.resources.displayMetrics.heightPixels - dp(56))
            .coerceAtLeast(dp(420))
        dialog.window?.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            maxDialogHeight
        )
    }

    private fun handleTouch(view: View, event: MotionEvent): Boolean {
        val params = view.layoutParams as FrameLayout.LayoutParams
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastX = event.rawX
                lastY = event.rawY
                moved = false
                lastDistance = 0f
                return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.pointerCount >= 2) lastDistance = distance(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val d = distance(event)
                    if (lastDistance > 0f) {
                        val factor = d / lastDistance
                        params.width = (params.width * factor).toInt().coerceIn(dp(80), dp(300))
                        params.height = (params.height * factor).toInt().coerceIn(dp(45), dp(533))
                        overlayWidth = (params.width / activity.resources.displayMetrics.density).toInt()
                        overlayHeight = (params.height / activity.resources.displayMetrics.density).toInt()
                        view.layoutParams = params
                        moved = true
                    }
                    lastDistance = d
                } else {
                    val dx = event.rawX - lastX
                    val dy = event.rawY - lastY
                    if (hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > dp(5)) moved = true
                    if (moved) {
                        params.leftMargin = (params.leftMargin + dx.toInt()).coerceIn(0, preview.width - params.width)
                        params.topMargin = (params.topMargin + dy.toInt()).coerceIn(0, preview.height - params.height)
                        view.layoutParams = params
                        overlayX = params.leftMargin / activity.resources.displayMetrics.density
                        overlayY = params.topMargin / activity.resources.displayMetrics.density
                    }
                    lastX = event.rawX
                    lastY = event.rawY
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved && event.pointerCount == 1) {
                    val bitmap = adBitmap
                    if (bitmap != null) {
                        val px = (event.x / view.width * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                        val py = (event.y / view.height * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                        keyColor = bitmap.getPixel(px, py)
                        renderKeyed()
                    }
                }
                return true
            }
        }
        return true
    }

    private fun distance(event: MotionEvent): Float {
        if (event.pointerCount < 2) return 0f
        return hypot((event.getX(0) - event.getX(1)).toDouble(), (event.getY(0) - event.getY(1)).toDouble()).toFloat()
    }

    private fun renderKeyed() {
        val source = adBitmap ?: return
        if (useAlpha) {
            keyedBitmap?.recycle()
            keyedBitmap = null
            if (::overlay.isInitialized) overlay.setImageBitmap(source)
            if (::keyLabel.isInitialized) keyLabel.text = "Режим Alpha: прозрачность берётся из самого MOV"
            return
        }
        val output = source.copy(Bitmap.Config.ARGB_8888, true)
        val pixels = IntArray(output.width * output.height)
        output.getPixels(pixels, 0, output.width, 0, 0, output.width, output.height)
        val kr = Color.red(keyColor)
        val kg = Color.green(keyColor)
        val kb = Color.blue(keyColor)
        val threshold = tolerance.toFloat() * 0.55f
        for (i in pixels.indices) {
            val color = pixels[i]
            val dr = (Color.red(color) - kr).toFloat()
            val dg = (Color.green(color) - kg).toFloat()
            val db = (Color.blue(color) - kb).toFloat()
            val distance = kotlin.math.sqrt(dr * dr + dg * dg + db * db)
            val alpha = when {
                distance <= threshold -> 0
                distance >= threshold + 55f -> 255
                else -> (((distance - threshold) / 55f) * 255f).toInt().coerceIn(0, 255)
            }
            pixels[i] = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
        }
        output.setPixels(pixels, 0, output.width, 0, 0, output.width, output.height)
        keyedBitmap?.recycle()
        keyedBitmap = output
        if (::overlay.isInitialized) overlay.setImageBitmap(output)
        if (::keyLabel.isInitialized) keyLabel.text = "Цвет ключа: #%06X".format(0xFFFFFF and keyColor) + " • нажми на другой участок для выбора"
    }

    private fun dp(value: Int): Int = (value * activity.resources.displayMetrics.density).toInt()
}
