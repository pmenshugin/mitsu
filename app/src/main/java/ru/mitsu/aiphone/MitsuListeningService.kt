package ru.mitsu.aiphone

import android.app.*
import android.content.Intent
import android.os.*
import android.speech.*
import android.net.Uri
import android.media.AudioManager
import android.media.ToneGenerator
import java.util.Locale
import org.json.JSONArray

class MitsuListeningService : Service() {
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tones: ToneGenerator
    private var waitingForCommand = false
    private var restarting = false
    private val handler = Handler(Looper.getMainLooper())
    private val channel = "mitsu_listener"

    override fun onCreate() {
        super.onCreate()
        tones = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 65)
        createChannel()
        val notification = Notification.Builder(this, channel)
            .setContentTitle("Мицу активна")
            .setContentText("Ожидание обращения «Мицу»")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setOngoing(true).build()
        startForeground(12, notification)
        beginListening()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val c = NotificationChannel(channel, "Мицу — голосовое ожидание",
                NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(c)
        }
    }

    private fun beginListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        try {
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { scheduleRestart() }
                override fun onResults(results: Bundle?) {
                    val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val phrase = texts?.firstOrNull()?.lowercase(Locale("ru")) ?: ""
                    handlePhrase(phrase)
                    scheduleRestart(350)
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val phrase = partialResults?.getStringArrayList(
                        SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.lowercase(Locale("ru")) ?: ""
                    if (!waitingForCommand && phrase.contains("мицу")) {
                        waitingForCommand = true
                        tones.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            recognizer?.startListening(intent)
        } catch (_: Exception) { scheduleRestart(1500) }
    }

    private fun handlePhrase(raw: String) {
        val phrase = raw.replace("ё", "е")
        if (!waitingForCommand && phrase.contains("мицу")) {
            waitingForCommand = true
            tones.startTone(ToneGenerator.TONE_PROP_BEEP, 160)
            val afterWake = phrase.substringAfter("мицу").trim()
            if (afterWake.isNotBlank()) processCommand(afterWake)
            return
        }
        if (waitingForCommand) processCommand(phrase)
    }

    private fun processCommand(command: String) {
        waitingForCommand = false
        val normalized = command.replace("ё", "е")
            .replace("пожалуйста", "")
            .removePrefix("мицу")
            .trim()
        if (normalized.isBlank()) {
            waitingForCommand = true
            speak("Я слушаю")
            return
        }
        when {
            normalized.contains("позвони") || normalized.contains("набери") -> {
                val query = normalized.substringAfter("позвони",
                    normalized.substringAfter("набери", "")).trim()
                val contact = findContact(query)
                if (contact != null) {
                    speak("Звоню ${contact.first}")
                    val dial = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(contact.second)}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    startActivity(dial)
                } else speak("Не нашла такой контакт. Проверьте записную книжку.")
            }
            normalized.contains("время") -> {
                val now = java.text.SimpleDateFormat("HH:mm", Locale("ru")).format(java.util.Date())
                speak("Сейчас $now")
            }
            else -> speak("Команду пока не распознала.")
        }
    }

    private fun findContact(query: String): Pair<String, String>? {
        val prefs = getSharedPreferences("contacts", MODE_PRIVATE)
        val arr = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name")
            if (query.isBlank() || name.lowercase(Locale("ru")).contains(query.lowercase(Locale("ru"))))
                return name to o.optString("phone")
        }
        return null
    }

    private fun speak(text: String) {
        val tts = android.speech.tts.TextToSpeech(this, { status ->
            if (status == android.speech.tts.TextToSpeech.SUCCESS) {
                val engine = ttsRef
                engine?.language = Locale("ru", "RU")
                engine?.speak(text, android.speech.tts.TextToSpeech.QUEUE_FLUSH, null, "mitsu_reply")
            }
        }, null)
        ttsRef = tts
    }
    private var ttsRef: android.speech.tts.TextToSpeech? = null

    private fun scheduleRestart(delay: Long = 700) {
        if (restarting) return
        restarting = true
        handler.postDelayed({
            restarting = false
            if (Build.VERSION.SDK_INT >= 29) {
                // A foreground microphone service can continue while it remains active.
            }
            beginListening()
        }, delay)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        START_STICKY

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        recognizer?.destroy()
        ttsRef?.shutdown()
        tones.release()
        super.onDestroy()
    }
    override fun onBind(intent: Intent?) = null
}
