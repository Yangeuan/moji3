package com.example.audio

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import java.util.Locale
import java.util.UUID

/**
 * Zero-permission, offline Android TextToSpeech controller for reading aloud
 * MoWu structured notes and flashcards with clean Compose lifecycle teardown.
 */
@Stable
class StudyTtsSpeaker(context: Context) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null

    var isReady by mutableStateOf(false)
        private set

    var isSpeaking by mutableStateOf(false)
        private set

    var activeTag by mutableStateOf<String?>(null)
        private set

    init {
        val appContext = context.applicationContext
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = tts
                if (engine != null) {
                    val zhRes = engine.setLanguage(Locale.SIMPLIFIED_CHINESE)
                    if (zhRes == TextToSpeech.LANG_MISSING_DATA || zhRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                        engine.setLanguage(Locale.CHINESE)
                    }
                    engine.setSpeechRate(1.0f)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post { isSpeaking = true }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                isSpeaking = false
                                activeTag = null
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                isSpeaking = false
                                activeTag = null
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post {
                                isSpeaking = false
                                activeTag = null
                            }
                        }
                    })
                    mainHandler.post { isReady = true }
                }
            }
        }
    }

    /**
     * Speaks [text] aloud. If the same [tag] is already speaking, toggles off and stops.
     * Returns true if playback started or toggled cleanly, false if TTS engine is unavailable.
     */
    fun toggleSpeak(text: String, tag: String): Boolean {
        val engine = tts ?: return false
        if (!isReady) return false
        if (isSpeaking && activeTag == tag) {
            stop()
            return true
        }
        val cleaned = text.trim()
            .replace(Regex("""[#*`>\-_]{2,}"""), " ")
            .replace(Regex("""\s+"""), " ")
            .take(3600)
        if (cleaned.isBlank()) return false

        engine.stop()
        activeTag = tag
        isSpeaking = true
        val utteranceId = "mowu_${UUID.randomUUID()}"
        val res = engine.speak(cleaned, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (res != TextToSpeech.SUCCESS) {
            isSpeaking = false
            activeTag = null
            return false
        }
        return true
    }

    fun stop() {
        tts?.stop()
        isSpeaking = false
        activeTag = null
    }

    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        isReady = false
        isSpeaking = false
        activeTag = null
    }
}

@Composable
fun rememberStudyTtsSpeaker(): StudyTtsSpeaker {
    val context = LocalContext.current
    val speaker = remember(context) { StudyTtsSpeaker(context) }
    DisposableEffect(speaker) {
        onDispose { speaker.release() }
    }
    return speaker
}
