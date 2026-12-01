package com.maik.app.ui.chat

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.maik.app.R
import com.maik.app.data.speakableText
import com.maik.app.ui.components.toast
import java.util.Locale

/**
 * Reads replies aloud with the phone's own offline voice. One at a time; starting
 * another stops the first.
 *
 * The speech engine is started the first time something is read, not when a chat
 * opens: binding it wakes another app's process, and most chats are never read aloud.
 */
class ReadAloud internal constructor(private val context: Context) {
    /** The message being read, by its timestamp, or null when silent. */
    var speakingAt by mutableStateOf<Long?>(null)
        private set

    private var engine: TextToSpeech? = null
    private var ready = false

    /** Asked for before the engine finished starting; read as soon as it has. */
    private var waiting: Pair<Long, String>? = null
    private var onUnavailable: (() -> Unit)? = null

    /** Reads [text]; [unavailable] is called if the phone has no speech engine. */
    fun speak(at: Long, text: String, unavailable: () -> Unit) {
        speakingAt = at
        if (ready) {
            say(at, text)
            return
        }
        waiting = at to text
        onUnavailable = unavailable
        if (engine == null) start()
    }

    fun stop() {
        waiting = null
        engine?.stop()
        speakingAt = null
    }

    private fun say(at: Long, text: String) {
        engine?.speak(speakableText(text), TextToSpeech.QUEUE_FLUSH, null, at.toString())
    }

    private fun start() {
        var tts: TextToSpeech? = null
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                runCatching { tts?.language = Locale.getDefault() }
                waiting?.let { (at, text) -> say(at, text) }
            } else {
                speakingAt = null
                onUnavailable?.invoke()
                // Let a later tap try again, in case a voice has been installed since.
                release()
            }
            waiting = null
            onUnavailable = null
        }
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == speakingAt?.toString()) speakingAt = null
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                speakingAt = null
            }
        })
        engine = tts
    }

    /** Stops and lets go of the engine; nothing should talk from the background. */
    internal fun release() {
        engine?.stop()
        engine?.shutdown()
        engine = null
        ready = false
        waiting = null
        speakingAt = null
    }
}

@Composable
fun rememberReadAloud(): ReadAloud {
    val context = LocalContext.current
    val reader = remember { ReadAloud(context.applicationContext) }
    // Leaving the chat stops the voice.
    DisposableEffect(reader) { onDispose { reader.release() } }
    return reader
}

/**
 * Reads [text] aloud, or stops if it is the message already being read. A phone with
 * no voice installed says so, rather than the button seeming to do nothing.
 */
internal fun ReadAloud.toggle(context: Context, at: Long, text: String) {
    if (speakingAt == at) {
        stop()
    } else {
        speak(at, text) { toast(context, context.getString(R.string.voice_no_speech_engine), long = true) }
    }
}
