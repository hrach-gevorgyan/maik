package com.maik.app.ui.setup

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.maik.app.*
import com.maik.app.R
import com.maik.app.data.*
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.*

/* ================= setup / download ================= */

@Composable
fun SetupScreen(vm: ChatViewModel) {
    val scheme = MaterialTheme.colorScheme
    val spec = vm.target
    val ram = remember { vm.totalRamBytes() }

    // Which card is picked. Starts on the model this screen was opened for, which on a
    // fresh install is the one that suits this phone's memory.
    var chosenId by rememberSaveable(spec.id) { mutableStateOf(Models.firstChoice(spec, ram)?.id) }

    // "Choose another model" from an error shows the cards again without touching
    // the error itself, so Back still finds it.
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(vm.stage::class) { if (vm.stage !is Stage.Broken) choosing = false }

    var warnMetered by remember { mutableStateOf(false) }
    val askNotifications = notificationAsker()

    // Whatever starts a download waits here while the mobile-data warning is open.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun startNow() {
        pending?.invoke()
        pending = null
        // Asked as the download starts, when the reason is obvious, and the download
        // runs the same whatever the answer.
        askNotifications()
    }

    // What is left to fetch, for the mobile-data warning to name.
    var pendingBytes by remember { mutableLongStateOf(0L) }

    fun guardedStart(model: ModelSpec, action: () -> Unit) {
        pending = action
        pendingBytes = (model.approxBytes - vm.partialBytes(model)).coerceAtLeast(0)
        if (vm.onMeteredNetwork()) warnMetered = true else startNow()
    }

    // Time left, from a smoothed rate. Reset whenever the download is not running, so
    // a pause is not counted as a slow connection.
    val eta = remember { DownloadEta() }
    var secondsLeft by remember { mutableStateOf<Long?>(null) }
    val running = vm.stage as? Stage.Downloading
    LaunchedEffect(running?.bytes, running?.verifying) {
        if (running == null || running.verifying || running.bytes <= 0) {
            if (running == null) eta.clear()
            secondsLeft = null
        } else {
            eta.add(running.bytes, SystemClock.elapsedRealtime())
            secondsLeft = eta.secondsLeft(running.total)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .heightIn(min = maxHeight)
            .padding(horizontal = 20.dp, vertical = 32.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Wordmark(size = 40)
        Spacer(Modifier.height(16.dp))

        // Keyed by the kind of view, so download progress ticking along doesn't restart
        // the transition; only moving from one state to the next does.
        AnimatedContent(
            targetState = vm.stage,
            contentKey = { s ->
                when {
                    showsCards(s, choosing) -> "cards"
                    s is Stage.Downloading -> "downloading" to s.verifying
                    else -> s::class
                }
            },
            transitionSpec = {
                (fadeIn(tween(Motion.NORMAL, delayMillis = 60)) +
                    slideInVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)) { it / 12 }) togetherWith
                    fadeOut(tween(Motion.QUICK)) using
                    SizeTransform(clip = false)
            },
            label = "setupStage"
        ) { s ->
        Column {
            when {
                showsCards(s, choosing) -> ModelChooser(
                    vm = vm,
                    ram = ram,
                    chosenId = chosenId,
                    onChoose = { chosenId = it },
                    onGo = { model ->
                        // A model already on the phone just opens a chat: no data to
                        // warn about, nothing to notify.
                        if (model.id in vm.installedModels()) vm.downloadModel(model)
                        else guardedStart(model) { vm.downloadModel(model) }
                    }
                )

                s is Stage.Downloading -> DownloadProgress(s, spec, secondsLeft, onCancel = vm::cancelDownload)

                s is Stage.Loading -> LoadingState(spec)

                s is Stage.Broken -> BrokenState(
                    vm, s,
                    onRefetch = { guardedStart(vm.target, vm::startDownload) },
                    onRedownload = { guardedStart(vm.target, vm::retry) },
                    onChooseAnother = { choosing = true }
                )
            }
        }
        }

        // On a fresh install there is nowhere to go back to and nothing to look at
        // without a model, so no exit is offered. Reached from a chat or Settings, Back
        // returns there.
        val installed = remember(vm.storageVersion) { vm.installedModels() }
        if (!(vm.conversations.isEmpty() && installed.isEmpty())) {
            Spacer(Modifier.height(16.dp))
            LeftAction(stringResource(R.string.setup_back), vm::back)
        }
    }
    }

    if (warnMetered) {
        // One sentence and two answers. It stays because 3.7 GB on a roaming SIM can
        // cost more than the phone.
        MaikDialog(
            title = stringResource(R.string.setup_mobile_data, fileSize(pendingBytes)),
            onDismiss = {
                warnMetered = false
                pending = null
            },
            confirmLabel = stringResource(R.string.setup_download_anyway),
            onConfirm = {
                warnMetered = false
                startNow()
            },
            destructive = true,
            dismissLabel = stringResource(R.string.setup_wait_for_wi_fi),
            // Waiting is the safe answer here, so it is the one in the accent colour.
            dismissColor = scheme.primary
        )
    }
}

/**
 * The cards stand in for both "needs a model" and "ready": there is no separate
 * ready screen, and a model already on the phone is simply a card that opens a chat.
 */
private fun showsCards(stage: Stage, choosing: Boolean): Boolean =
    stage is Stage.NeedsModel || stage is Stage.Ready || (stage is Stage.Broken && choosing)

/* ================= the two cards ================= */

@Composable
private fun ModelChooser(
    vm: ChatViewModel,
    ram: Long,
    chosenId: String?,
    onChoose: (String) -> Unit,
    onGo: (ModelSpec) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val installed = remember(vm.storageVersion) { vm.installedModels() }
    val chosen = chosenId?.let(Models::byId)

    Column {
        Text(
            stringResource(R.string.setup_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onBackground
        )
        Spacer(Modifier.height(24.dp))

        Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Models.ALL.forEach { model ->
                ModelCard(
                    model = model,
                    selected = model.id == chosenId,
                    onPhone = model.id in installed,
                    fits = Models.fits(model, ram),
                    onClick = { onChoose(model.id) }
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        val partial = remember(chosen?.id, vm.storageVersion) { chosen?.let(vm::partialBytes) ?: 0L }
        BigButton(
            label = when {
                chosen == null -> stringResource(R.string.setup_download, "")
                chosen.id in installed -> stringResource(R.string.setup_start_chatting)
                partial > 0 -> stringResource(R.string.setup_continue_with_partial, fileSize(partial), fileSize(chosen.approxBytes))
                else -> stringResource(R.string.setup_download, chosen.label)
            }.trim(),
            enabled = chosen != null
        ) {
            chosen?.let(onGo)
        }

        Spacer(Modifier.height(16.dp))
        // Said once, here, before anyone spends gigabytes on it, and never repeated in
        // the app. Readable rather than faint: it is the one thing worth knowing.
        Text(
            stringResource(R.string.setup_disclaimer),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.muted
        )
    }
}

@Composable
private fun ModelCard(model: ModelSpec, selected: Boolean, onPhone: Boolean, fits: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val where = if (onPhone) stringResource(R.string.common_on_this_phone) else fileSize(model.approxBytes)
    val meta = stringResource(
        R.string.setup_card_meta,
        where,
        if (fits || onPhone) stringResource(model.speedRes) else stringResource(R.string.setup_needs_more_memory)
    )

    // Both cards are filled, so both read as cards on the dark ground; only the chosen
    // one gets an edge. A 1 dp outline on the other one was all but invisible.
    val edge by animateColorAsState(
        if (selected) scheme.primary else Color.Transparent, tween(Motion.NORMAL), label = "cardEdge"
    )
    val source = rememberPressSource()
    Row(
        Modifier
            .fillMaxWidth()
            .pressable(source, ROW_PRESS_SCALE)
            .clip(Corners.card)
            .background(scheme.surfaceVariant)
            .border(1.5.dp, edge, Corners.card)
            // A model that may not fit can still be picked: the memory figure is
            // guidance, and the person may know better. It is only never picked for them.
            .selectable(selected = selected, interactionSource = source, indication = LocalIndication.current, role = Role.RadioButton, onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(model.label, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(stringResource(model.blurbRes), style = MaterialTheme.typography.bodySmall, color = scheme.muted)
            Spacer(Modifier.height(8.dp))
            Text(
                meta,
                style = MaterialTheme.typography.bodySmall,
                color = if (fits || onPhone) scheme.onSurfaceVariant else scheme.error
            )
        }
        Spacer(Modifier.width(16.dp))
        RadioDot(selected)
    }
}

/** Drawn, not a RadioButton: the card itself carries the semantics and the tap. */
@Composable
private fun RadioDot(selected: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(22.dp)
            .clip(Corners.pill)
            // The empty ring is muted text colour, not outline: outline vanishes on the card.
            .border(2.dp, if (selected) scheme.primary else scheme.muted, Corners.pill),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Box(
                Modifier
                    .size(10.dp)
                    .clip(Corners.pill)
                    .background(scheme.primary)
            )
        }
    }
}

/* ================= download, load, error ================= */

@Composable
private fun DownloadProgress(s: Stage.Downloading, spec: ModelSpec, secondsLeft: Long?, onCancel: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val started = s.bytes > 0
    Column {
        Text(
            when {
                s.verifying -> stringResource(R.string.setup_verifying_title)
                started -> stringResource(R.string.setup_downloading, spec.label)
                else -> stringResource(R.string.setup_starting)
            },
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onBackground
        )
        Spacer(Modifier.height(24.dp))
        ProgressBar(s.fraction, indeterminate = !started || s.verifying)
        Spacer(Modifier.height(8.dp))
        // One line: how much, how long, and the percent on the right. Time left joins
        // the line only once the estimate has settled.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                when {
                    s.verifying -> stringResource(R.string.setup_verifying_detail)
                    started && secondsLeft != null -> stringResource(
                        R.string.setup_progress_eta,
                        fileSize(s.bytes),
                        fileSize(s.total),
                        timeLeft(secondsLeft)
                    )
                    started -> stringResource(R.string.setup_progress, fileSize(s.bytes), fileSize(s.total))
                    else -> stringResource(R.string.setup_connecting)
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.muted,
                modifier = Modifier.weight(1f)
            )
            if (started && !s.verifying) {
                Spacer(Modifier.width(8.dp))
                Text(
                    java.text.NumberFormat.getPercentInstance().format(s.fraction.toDouble()),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.setup_keeps_going),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.muted
        )
        Spacer(Modifier.height(24.dp))
        QuietButton(stringResource(R.string.setup_cancel), onClick = onCancel)
    }
}

/** Short enough to share a line with the size: "4 min left". */
@Composable
private fun timeLeft(seconds: Long): String = when {
    seconds < 60 -> stringResource(R.string.setup_eta_short_under_minute)
    seconds < 3600 -> stringResource(R.string.setup_eta_short_minutes, ((seconds + 30) / 60).toInt())
    else -> stringResource(R.string.setup_eta_short_hours, (seconds / 3600).toInt(), ((seconds % 3600) / 60).toInt())
}

@Composable
private fun LoadingState(spec: ModelSpec) {
    val scheme = MaterialTheme.colorScheme
    // A counter, so a long first load reads as working rather than frozen.
    val seconds = rememberElapsedSeconds(Unit)
    Column {
        Text(
            stringResource(R.string.setup_loading, spec.label),
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.onBackground
        )
        Spacer(Modifier.height(24.dp))
        // The same thin bar as a download, so the two steps read as one process.
        ProgressBar(0f, indeterminate = true)
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.setup_elapsed, seconds),
            style = MaterialTheme.typography.bodySmall,
            color = scheme.muted
        )
    }
}

@Composable
private fun BrokenState(
    vm: ChatViewModel,
    stage: Stage.Broken,
    onRefetch: () -> Unit,
    onRedownload: () -> Unit,
    onChooseAnother: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var showDetail by remember { mutableStateOf(false) }

    Column {
        Text(
            stringResource(R.string.setup_that_didn_t_work),
            style = MaterialTheme.typography.headlineSmall,
            color = scheme.error
        )
        Spacer(Modifier.height(8.dp))
        Text(
            stage.summary,
            style = MaterialTheme.typography.bodyLarge,
            color = scheme.onSurfaceVariant
        )

        if (stage.detail.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            LeftAction(
                if (showDetail) stringResource(R.string.setup_hide_details) else stringResource(R.string.setup_show_details),
                onClick = { showDetail = !showDetail }
            )
            if (showDetail) {
                Text(
                    // Engine messages run to dozens of lines of Bazel paths; the
                    // first line is the only part that ever means anything.
                    stage.detail.lineSequence().first().take(240),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.muted
                )
            }
        }

        Spacer(Modifier.height(24.dp))
        when (stage.fix) {
            // "Continue" only when there is something to continue from.
            Fix.RESUME_DOWNLOAD -> BigButton(
                if (remember(vm.target.id, vm.storageVersion) { vm.partialBytes(vm.target) } > 0) stringResource(R.string.setup_continue_download)
                else stringResource(R.string.setup_try_again),
                onClick = onRefetch
            )
            Fix.REDOWNLOAD -> BigButton(stringResource(R.string.setup_download_again), onClick = onRedownload)
            Fix.RETRY_LOAD -> BigButton(stringResource(R.string.setup_try_again), onClick = vm::retry)
        }
        Spacer(Modifier.height(8.dp))
        LeftAction(stringResource(R.string.setup_choose_another), onChooseAnother)
    }
}

/* ================= small pieces ================= */

/**
 * A low-key action whose words start on the content's left edge. TextAction pads its
 * words by 10 dp inside a 48 dp target; pulling it back by that much lines the text
 * up with everything above it while keeping the whole target.
 */
@Composable
private fun LeftAction(label: String, onClick: () -> Unit) {
    TextAction(label, onClick, modifier = Modifier.offset(x = (-10).dp))
}

/** A filled, quiet button for the safe way out ("Cancel"): no border to vanish. */
@Composable
private fun QuietButton(label: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val source = rememberPressSource()
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .pressable(source)
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
            .clickable(interactionSource = source, indication = null, role = Role.Button) {
                buzz()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = scheme.onSurface)
    }
}

/**
 * Asks for Android's notification permission at most once per visit, and only where
 * there is one to ask for (Android 13 and later, not yet granted). No explainer first:
 * it is asked the moment a download starts, which is explanation enough, and the
 * answer changes nothing about the download itself.
 */
@Composable
private fun notificationAsker(): () -> Unit {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return {}

    val context = LocalContext.current
    var asked by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    return {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!asked && !granted) {
            asked = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

@Composable
private fun ProgressBar(fraction: Float, indeterminate: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val animated by animateFloatAsState(fraction, tween(Motion.NORMAL), label = "dl")

    Box(
        Modifier
            .fillMaxWidth()
            .then(
                if (indeterminate) Modifier.progressSemantics()
                else Modifier.progressSemantics(fraction.coerceIn(0f, 1f))
            )
            .height(6.dp)
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
    ) {
        if (indeterminate) {
            // A bar that moves while nothing is measurable yet, so "connecting"
            // never looks like "stuck at zero".
            val t = rememberInfiniteTransition(label = "sweep")
            val x by t.animateFloat(
                initialValue = -0.35f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
                label = "x"
            )
            BoxWithConstraints {
                Box(
                    Modifier
                        .offset(x = maxWidth * x)
                        .fillMaxHeight()
                        .width(maxWidth * 0.35f)
                        .clip(Corners.pill)
                        .background(scheme.primary)
                )
            }
        } else {
            Box(
                Modifier
                    .fillMaxWidth(animated.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(Corners.pill)
                    .background(scheme.primary)
            )
        }
    }
}
