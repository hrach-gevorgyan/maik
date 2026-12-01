package com.maik.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.maik.app.ChatViewModel
import com.maik.app.Fix
import com.maik.app.R
import com.maik.app.Stage
import com.maik.app.data.ModelSpec
import com.maik.app.ui.components.TextAction
import com.maik.app.ui.components.rememberElapsedSeconds
import com.maik.app.ui.theme.Motion

/**
 * What the model is doing, above the messages, with the one action that helps. The
 * chat itself never disappears behind a setup page. Its actions are the way out of
 * the state it describes, so they are full-strength text, not the muted grey of a
 * caption. Green stays for Send and Stop.
 */
@Composable
internal fun StatusStrip(vm: ChatViewModel, model: ModelSpec) {
    val scheme = MaterialTheme.colorScheme
    val stage = vm.stage

    AnimatedVisibility(
        visible = stage !is Stage.Ready,
        enter = expandVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)) + fadeIn(tween(Motion.NORMAL)),
        exit = shrinkVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)) + fadeOut(tween(Motion.QUICK))
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(scheme.surfaceVariant)
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            when (stage) {
                is Stage.Loading -> {
                    val seconds = rememberElapsedSeconds(vm.loadStartedAt, since = vm.loadStartedAt)
                    StripText(stringResource(R.string.chat_starting_model, vm.target.label) + if (seconds > 2) stringResource(R.string.chat_s, seconds) else "")
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = scheme.onSurface,
                        trackColor = scheme.outlineVariant
                    )
                }

                is Stage.Downloading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StripText(
                            if (stage.verifying) stringResource(R.string.setup_verifying_title)
                            else stringResource(R.string.chat_downloading, vm.target.label, (stage.fraction * 100).toInt()),
                            Modifier.weight(1f)
                        )
                        TextAction(stringResource(R.string.chat_view), vm::showDownload, color = scheme.onSurface)
                    }
                    LinearProgressIndicator(
                        progress = { stage.fraction },
                        modifier = Modifier.fillMaxWidth(),
                        color = scheme.onSurface,
                        trackColor = scheme.outlineVariant
                    )
                }

                is Stage.NeedsModel -> Row(verticalAlignment = Alignment.CenterVertically) {
                    StripText(stringResource(R.string.chat_isn_t_on_this_phone, model.label), Modifier.weight(1f))
                    TextAction(stringResource(R.string.chat_download), color = scheme.onSurface, onClick = { vm.openDownload(model) })
                }

                is Stage.Broken -> {
                    Text(
                        stage.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.error
                    )
                    Row {
                        when (stage.fix) {
                            Fix.RETRY_LOAD -> TextAction(stringResource(R.string.chat_try_again), vm::retry, color = scheme.onSurface)
                            Fix.RESUME_DOWNLOAD -> TextAction(stringResource(R.string.chat_continue_download), color = scheme.onSurface, onClick = { vm.openDownload(vm.target) })
                            Fix.REDOWNLOAD -> TextAction(stringResource(R.string.chat_download_again), color = scheme.onSurface, onClick = { vm.openDownload(vm.target) })
                        }
                        if (vm.useGpu && stage.fix == Fix.RETRY_LOAD) {
                            TextAction(stringResource(R.string.chat_try_safe_mode), color = scheme.onSurface, onClick = { vm.updateUseGpu(false) })
                        }
                    }
                }

                Stage.Ready -> Unit
            }
        }
    }
}

@Composable
private fun StripText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
    )
}
