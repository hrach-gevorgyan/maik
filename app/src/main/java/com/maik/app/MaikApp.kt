package com.maik.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.maik.app.engine.LocalEngine
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The process itself.
 *
 * maik keeps a multi-gigabyte model loaded between screens, which is the whole reason
 * the second question is answered instantly. This is where that decision is given a
 * limit: when Android says memory is short, the model goes back rather than waiting
 * for the process to be killed with the conversation inside it.
 */
class MaikApp : Application() {

    /** Activities currently started; zero means maik is not on screen. */
    private var visible = 0

    /** A release waiting for maik to stay in the background long enough to earn it. */
    private var pendingRelease: Job? = null

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) {
                visible++
                // Back before the grace period ran out: keep the model.
                pendingRelease?.cancel()
                pendingRelease = null
            }

            override fun onActivityStopped(activity: Activity) {
                visible = (visible - 1).coerceAtLeast(0)
            }

            override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when {
            // The system is short right now: give it back at once.
            level == TRIM_MEMORY_RUNNING_CRITICAL || level >= TRIM_MEMORY_COMPLETE -> releaseNow()

            // Merely in the background. Android sends this seconds after leaving, so
            // releasing here meant a cold reload — seconds of every core at full speed —
            // each time someone copied a word from the browser and came back. Wait a
            // few minutes first; a real shortage still arrives as one of the levels above.
            level >= TRIM_MEMORY_BACKGROUND && visible == 0 && pendingRelease == null -> {
                pendingRelease = LocalEngine.scope.launch {
                    delay(BACKGROUND_GRACE_MS)
                    pendingRelease = null
                    if (visible == 0) LocalEngine.releaseForMemory()
                }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        releaseNow()
    }

    private fun releaseNow() {
        pendingRelease?.cancel()
        pendingRelease = null
        LocalEngine.scope.launch { LocalEngine.releaseForMemory() }
    }

    private companion object {
        /** Long enough to look something up elsewhere; short enough not to hog memory. */
        const val BACKGROUND_GRACE_MS = 3 * 60_000L
    }
}
