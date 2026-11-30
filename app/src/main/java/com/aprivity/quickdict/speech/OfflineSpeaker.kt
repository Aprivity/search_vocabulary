package com.aprivity.quickdict.speech

import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

class OfflineSpeaker(context: Context) : AutoCloseable {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private var closed = false
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            main.post {
                if (!closed && status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    val voice = engine?.voices.orEmpty()
                        .filter { it.locale.language == "en" && !it.isNetworkConnectionRequired &&
                            "notInstalled" !in it.features }
                        .sortedWith(compareBy({ if (it.locale == Locale.US) 0 else 1 }, { -it.quality }, { it.name }))
                        .firstOrNull()
                    if (engine != null && voice != null && engine.setVoice(voice) == TextToSpeech.SUCCESS) {
                        engine.setAudioAttributes(AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                        ready = true
                    }
                }
            }
        }
    }

    fun speak(word: String): Boolean = !closed && ready &&
        tts?.speak(word, TextToSpeech.QUEUE_FLUSH, null, "quickdict-${System.nanoTime()}") == TextToSpeech.SUCCESS

    override fun close() {
        closed = true
        ready = false
        main.removeCallbacksAndMessages(null)
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
