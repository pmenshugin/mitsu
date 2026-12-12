package ru.mitsu.aiphone

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.*
import android.graphics.Color
import android.view.ViewGroup
import androidx.core.app.ActivityCompat
import org.json.JSONArray
import org.json.JSONObject

class MainActivity : Activity() {
    private val prefs by lazy { getSharedPreferences("contacts", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(20, 15, 35)
        window.navigationBarColor = Color.rgb(20, 15, 35)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 36, 24, 24)
            setBackgroundColor(Color.rgb(20, 15, 35))
        }
        val title = TextView(this).apply {
            text = "MITSU AI PHONE"
            textSize = 26f
            setTextColor(Color.WHITE)
        }
        status = TextView(this).apply {
            text = "Мицу готова к запуску"
            textSize = 16f
            setTextColor(Color.LTGRAY)
            setPadding(0, 18, 0, 18)
        }
        val start = Button(this).apply {
            text = "Включить ожидание «Мицу»"
            setOnClickListener { requestAndStart() }
        }
        val stop = Button(this).apply {
            text = "Остановить прослушивание"
            setOnClickListener {
                stopService(Intent(this@MainActivity, MitsuListeningService::class.java))
                status.text = "Прослушивание остановлено"
            }
        }
        val add = Button(this).apply {
            text = "Добавить контакт"
            setOnClickListener { addContactDialog() }
        }
        val hint = TextView(this).apply {
            text = "Команда: «Мицу» → сигнал → «Позвони Ивану».\nЗвонок откроется в стандартной звонилке."
            setTextColor(Color.LTGRAY)
            setPadding(0, 14, 0, 18)
        }
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        layout.addView(title); layout.addView(status); layout.addView(start)
        layout.addView(stop); layout.addView(add); layout.addView(hint)
        layout.addView(list)
        setContentView(ScrollView(this).apply { addView(layout) })
        renderContacts()
    }

    private fun requestAndStart() {
        val permissions = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33) permissions.add(Manifest.permission.POST_NOTIFICATIONS)
        val missing = permissions.filter {
            ActivityCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            ActivityCompat.requestPermissions(this, missing.toTypedArray(), 77)
            return
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            status.text = "В системе не найден сервис распознавания речи. Установите совместимый движок распознавания."
            return
        }
        if (Build.VERSION.SDK_INT >= 26)
            startForegroundService(Intent(this, MitsuListeningService::class.java))
        else startService(Intent(this, MitsuListeningService::class.java))
        status.text = "Мицу ожидает ключевое слово"
    }

    private fun addContactDialog() {
        val name = EditText(this).apply { hint = "Имя" }
        val phone = EditText(this).apply { hint = "Номер телефона"; inputType = 3 }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8)
            addView(name); addView(phone)
        }
        android.app.AlertDialog.Builder(this).setTitle("Новый контакт").setView(box)
            .setPositiveButton("Сохранить") { _, _ ->
                val n = name.text.toString().trim()
                val p = phone.text.toString().trim()
                if (n.isNotBlank() && p.isNotBlank()) {
                    val arr = loadContacts()
                    arr.put(JSONObject().put("name", n).put("phone", p))
                    prefs.edit().putString("items", arr.toString()).apply()
                    renderContacts()
                }
            }.setNegativeButton("Отмена", null).show()
    }

    private fun loadContacts(): JSONArray =
        try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }

    private fun renderContacts() {
        list.removeAllViews()
        val arr = loadContacts()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val row = TextView(this).apply {
                text = "• ${obj.optString("name")} — ${obj.optString("phone")}"
                textSize = 17f; setTextColor(Color.WHITE); setPadding(0, 8, 0, 8)
            }
            list.addView(row)
        }
    }
}
