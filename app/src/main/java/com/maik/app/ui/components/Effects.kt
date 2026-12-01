package com.maik.app.ui.components

import android.content.Context
import android.os.SystemClock
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.delay

/** A short message over whatever is on screen; long for anything worth reading twice. */
internal fun toast(context: Context, text: String, long: Boolean = false) {
    Toast.makeText(context, text, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
}

/**
 * A field that has only just entered the tree cannot take focus yet, so this waits
 * for the frame that lays it out. Focus is refused outright if the field has gone.
 */
internal suspend fun focusAfterFirstFrame(target: FocusRequester) {
    withFrameNanos { }
    runCatching { target.requestFocus() }
}

/**
 * Whole seconds since [key] last changed, or since [since] (an elapsedRealtime) when
 * the start is known from elsewhere. It ticks only while on screen and stops by
 * itself when it leaves, so a forgotten counter costs nothing.
 */
@Composable
internal fun rememberElapsedSeconds(key: Any?, since: Long? = null): Int {
    val start = remember(key, since) { since ?: SystemClock.elapsedRealtime() }
    fun elapsedMillis() = (SystemClock.elapsedRealtime() - start).coerceAtLeast(0)
    var seconds by remember(start) { mutableIntStateOf((elapsedMillis() / 1000).toInt()) }
    LaunchedEffect(start) {
        while (true) {
            val millis = elapsedMillis()
            seconds = (millis / 1000).toInt()
            // Woken on the next whole second rather than a second from now, so the
            // count never drifts behind the clock.
            delay(1000 - millis % 1000)
        }
    }
    return seconds
}
