package com.maik.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.ui.platform.LocalDensity
import com.maik.app.ui.theme.LocalReducedMotion
import com.maik.app.ui.theme.Motion
import com.maik.app.ui.theme.animationsOff
import com.maik.app.ui.theme.predictiveBack
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.maik.app.data.*
import com.maik.app.engine.*
import com.maik.app.ui.chat.ChatScreen
import com.maik.app.ui.list.ConversationListScreen
import com.maik.app.ui.settings.SettingsScreen
import com.maik.app.ui.setup.SetupScreen
import com.maik.app.ui.theme.LocalHaptics
import com.maik.app.ui.theme.backward
import com.maik.app.ui.theme.forward
import com.maik.app.ui.theme.MaikTheme

class MainActivity : ComponentActivity() {
    private val vm: ChatViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        // Before super.onCreate, as the splash screen library requires. It stays up the
        // few milliseconds until chat history is read, so the list never flashes empty.
        installSplashScreen().setKeepOnScreenCondition { !vm.chatsLoaded }
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A long decode is exactly the workload this mode exists for: a lower clock the
        // phone can hold, instead of a boost followed by throttling.
        val power = getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager
        if (power?.isSustainedPerformanceModeSupported == true) {
            window.setSustainedPerformanceMode(true)
        }
        if (savedInstanceState == null) handle(intent)
        setContent { Root(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** Only the download notification lands on the download; nothing else jumps there. */
    private fun handle(intent: Intent?) {
        if (intent?.action == ACTION_NEW_CHAT) {
            intent.action = null
            vm.newChat()
            return
        }
        if (intent?.getStringExtra(EXTRA_OPEN) == OPEN_DOWNLOAD) {
            intent.removeExtra(EXTRA_OPEN)
            if (DownloadBus.running.value) vm.showDownload()
        }
    }

    companion object {
        const val EXTRA_OPEN = "open"
        const val OPEN_DOWNLOAD = "download"
        const val ACTION_NEW_CHAT = "com.maik.app.NEW_CHAT"
    }
}

@Composable
internal fun Root(vm: ChatViewModel = viewModel()) {
    val reducedMotion = remember { animationsOff() }
    MaikTheme(vm.themeMode) {
      CompositionLocalProvider(
          LocalHaptics provides vm.hapticsEnabled,
          LocalReducedMotion provides reducedMotion
      ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            // The screens run on a seekable transition so the back gesture can drive it
            // by hand: while the finger is down the screen underneath is already drawn,
            // and letting go plays the rest of the same movement.
            val screens = remember { SeekableTransitionState(vm.screen) }
            val transition = rememberTransition(screens, label = "screen")
            // Set while a back swipe is previewing, so the preview gets its own,
            // finger-driven look instead of the shared-axis one.
            var swiping by remember { mutableStateOf(false) }
            var fromLeftEdge by remember { mutableStateOf(true) }
            val scope = rememberCoroutineScope()
            LaunchedEffect(vm.screen) {
                if (screens.currentState != vm.screen || screens.targetState != vm.screen) {
                    screens.animateTo(vm.screen)
                }
                swiping = false
            }

            // Back always means "up one level", never "leave the app mid-chat". Search
            // and Instructions register their own handlers further down the tree, which
            // take precedence, and dialogs handle Back in their own windows.
            PredictiveBackHandler(enabled = vm.screen != Screen.List) { gesture ->
                val from = vm.screen
                val to = vm.backDestination()
                val preview = to != null && to != from && !reducedMotion
                try {
                    gesture.collect { event ->
                        if (preview) {
                            if (!swiping) {
                                fromLeftEdge = event.swipeEdge == BackEventCompat.EDGE_LEFT
                                swiping = true
                            }
                            screens.seekTo(event.progress, targetState = to)
                        }
                    }
                    // Let go: the same step Back always took. The screen change then
                    // finishes the transition from wherever the finger left it.
                    vm.back()
                    if (preview && vm.screen == from) {
                        // Back stayed put after all (state changed mid-swipe).
                        screens.animateTo(from)
                        swiping = false
                    }
                } catch (cancelled: CancellationException) {
                    // Swiped back the way it came: the screen settles where it was.
                    if (preview) {
                        scope.launch {
                            screens.animateTo(from)
                            swiping = false
                        }
                    }
                    throw cancelled
                }
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
                contentAlignment = androidx.compose.ui.Alignment.TopCenter
            ) {
              Box(Modifier.fillMaxHeight().widthIn(max = 680.dp)) {
                // On a wide screen — landscape, a tablet, split view — a chat that runs
                // the full width is unreadable. Text keeps a comfortable measure and
                // sits in the middle instead.
                val slide = with(LocalDensity.current) { Motion.AXIS_SLIDE.roundToPx() }
                transition.AnimatedContent(
                    transitionSpec = {
                        when {
                            swiping -> predictiveBack(slide, fromLeftEdge)
                            goesBack(initialState, targetState, vm.current?.messages.isNullOrEmpty()) -> backward(slide)
                            else -> forward(slide)
                        }
                    }
                ) { screen ->
                    when (screen) {
                        Screen.List -> ConversationListScreen(vm)
                        Screen.Settings -> SettingsScreen(vm)
                        Screen.Setup -> SetupScreen(vm)
                        // The chat stays on screen whatever the model is doing; its
                        // state shows as a strip above the messages instead.
                        Screen.Chat -> ChatScreen(vm)
                    }
                }
              }
            }
        }
      }
    }
}
