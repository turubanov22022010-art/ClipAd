package com.clipad.app

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(13, 16, 24)
        window.navigationBarColor = Color.rgb(13, 16, 24)
        window.decorView.systemUiVisibility = 0

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 36, 24, 24)
            setBackgroundColor(Color.rgb(13, 16, 24))
            gravity = Gravity.TOP
        }

        val title = TextView(this).apply {
            text = "ClipAd"
            textSize = 32f
            setTextColor(Color.WHITE)
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "Вертикальные видео с рекламными вставками"
            textSize = 14f
            setTextColor(Color.rgb(165, 174, 190))
            setPadding(0, 8, 0, 28)
        }
        root.addView(subtitle)

        val select = Button(this).apply {
            text = "Выбрать исходное видео"
            setOnClickListener {
                // Video picker and processing flow will be added in the next milestone.
            }
        }
        root.addView(select, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val status = TextView(this).apply {
            text = "Формат экспорта: 720 × 1280 • 30 FPS • MP4\n\n"
                + "План обработки:\n"
                + "1. Кадрирование 9:16 с настройкой центра\n"
                + "2. Деление на полные минутные фрагменты\n"
                + "3. Заморозка кадра на 00:30\n"
                + "4. Наложение MP4-рекламы с хромакеем\n"
                + "5. Автоматическое сохранение готовых файлов"
            textSize = 15f
            setTextColor(Color.rgb(220, 225, 235))
            setPadding(0, 24, 0, 0)
        }
        root.addView(status)
        setContentView(root)
    }
}
