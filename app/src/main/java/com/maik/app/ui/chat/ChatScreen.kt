package com.maik.app.ui.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.maik.app.ChatViewModel
import com.maik.app.R
import com.maik.app.Stage
import com.maik.app.data.*
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Must match the provider authority declared in AndroidManifest.xml. */
private const val FILE_PROVIDER_AUTHORITY = "com.maik.app.files"

/**
 * How much of the live reply was on screen when it was saved. A plain holder, not
 * state: it is read once, by the saved reply, and nothing redraws when it changes.
 */
private class RevealHandoff {
    var shown = 0
    var armed = false
}

/* ================= chat ================= */

@Composable
internal fun ChatScreen(vm: ChatViewModel) {
    val convo = vm.current ?: return
    var input by rememberSaveable(convo.id) { mutableStateOf("") }
    val listState = rememberLazyListState()
    val buzz = tap()
    val done = tick()
    // A soft tick when a reply lands, so you can look away while it writes.
    var wasBusy by remember { mutableStateOf(vm.busy) }
    // Stop already buzzed as it was pressed; the tick would make it a double buzz.
    val stoppedByHand = remember { booleanArrayOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    val replyReady = stringResource(R.string.chat_reply_ready)
    LaunchedEffect(vm.busy) {
        if (wasBusy && !vm.busy) {
            if (!stoppedByHand[0]) done()
            // TalkBack users otherwise hear nothing when an answer finishes.
            @Suppress("DEPRECATION")
            view.announceForAccessibility(replyReady)
        }
        stoppedByHand[0] = false
        wasBusy = vm.busy
    }
    val count = convo.messages.size
    var pickingModel by remember { mutableStateOf(false) }
    val composerFocus = remember { FocusRequester() }
    // A new chat exists to be typed in: keyboard up straight away.
    LaunchedEffect(convo.id) {
        if (convo.messages.isEmpty()) focusAfterFirstFrame(composerFocus)
    }
    val reader = rememberReadAloud()
    // Voice typing through the phone's own recogniser, which works offline where its
    // language pack is installed. Whatever it heard goes into the message box to check.
    val voice = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val heard = result.data
            ?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
            ?.firstOrNull()
        if (!heard.isNullOrBlank()) {
            input = if (input.isBlank()) heard else input.trimEnd() + " " + heard
        }
    }
    val photoContext = LocalContext.current
    var choosingPhoto by remember { mutableStateOf(false) }
    val photoFailed = stringResource(R.string.photo_failed)
    val pickPhoto = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) vm.attachPhoto(uri) { toast(photoContext, photoFailed) }
    }
    val takePhoto = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.TakePicture()
    ) { saved ->
        // The camera is the moment Android is most likely to kill us, so nothing about
        // the photo is kept in memory: the target file is fixed and rebuilt here.
        if (saved) {
            val uri = FileProvider.getUriForFile(photoContext, FILE_PROVIDER_AUTHORITY, vm.cameraTarget())
            vm.attachPhoto(uri) { toast(photoContext, photoFailed) }
        }
    }
    val voicePrompt = stringResource(R.string.voice_prompt)
    val voiceUnavailable = stringResource(R.string.voice_unavailable)
    var searching by rememberSaveable(convo.id) { mutableStateOf(false) }
    var findQuery by rememberSaveable(convo.id) { mutableStateOf("") }
    var findPosition by rememberSaveable(convo.id) { mutableStateOf(0) }
    val matches = remember(convo.messages, findQuery) { findInMessages(convo.messages, findQuery) }
    // Newest match first: that's the one nearest the bottom, where you already are.
    val currentMatch = matches.getOrNull(matches.size - 1 - findPosition.coerceIn(0, (matches.size - 1).coerceAtLeast(0)))
    var menuFor by remember { mutableStateOf<Int?>(null) }
    var selectingText by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<Int?>(null) }
    val context = LocalContext.current

    // The list is laid out from the bottom, so a growing reply pushes older messages
    // up by itself — no scrolling on every token, which is what made streaming judder.
    val atBottom by remember { derivedStateOf { !listState.canScrollBackward } }
    // Bottom-up, "forward" is towards older messages: true when some are hidden under
    // the top bar, which is the only time its divider has anything to separate.
    val scrolledUnder by remember { derivedStateOf { listState.canScrollForward } }
    val scope = rememberCoroutineScope()
    // How far the live reply had got, handed to the saved reply so it carries on from
    // there rather than showing its last words all at once.
    val handoff = remember(convo.id) { RevealHandoff() }
    // Set for a few seconds after answer length changes under a finished reply.
    var lengthHint by remember(convo.id) { mutableStateOf(0L) }
    LaunchedEffect(lengthHint) {
        if (lengthHint != 0L) {
            delay(3_000)
            lengthHint = 0L
        }
    }

    // Your own message always brings you back down; a reply arriving doesn't yank you
    // away from something you scrolled up to read.
    val lastFromUser = convo.messages.lastOrNull()?.fromUser == true
    // Everything already in the chat when it opened is drawn as-is; only what arrives
    // after that animates, so opening a long chat isn't a wave of movement.
    val alreadyThere = rememberSaveable(convo.id) { count }
    // Messages that have already risen in, so one scrolled away and back stays put.
    val risen = remember(convo.id) { HashSet<String>() }

    // Whether the reader is following the bottom of the chat. Only their own scrolling
    // turns it off; new items appearing below do not, since the list then keeps the
    // message they were looking at in place and briefly reports not being at the bottom.
    // A plain holder, read only when something new arrives.
    val following = remember(convo.id) { booleanArrayOf(true) }
    // Set while the chat itself is scrolling down, which must not count as the reader
    // scrolling away.
    val gliding = remember(convo.id) { booleanArrayOf(false) }
    suspend fun glide() {
        following[0] = true
        gliding[0] = true
        try {
            listState.glideToBottom()
        } finally {
            gliding[0] = false
        }
    }
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to atBottom }.collect { (scrolling, bottom) ->
            if (bottom) following[0] = true else if (scrolling && !gliding[0]) following[0] = false
        }
    }
    // What sits at the very bottom: when it changes, something new has arrived there.
    val bottomKey: Any? = when {
        hasFooter(vm, convo) -> "footer"
        vm.stoppedForHeat -> "heat"
        (vm.busy && vm.generatingId == convo.id) || vm.askWhenLoaded == convo.id -> "live"
        else -> convo.messages.lastOrNull()?.at
    }
    val seenCount = remember(convo.id) { intArrayOf(count) }
    LaunchedEffect(count, bottomKey) {
        val sent = lastFromUser && count > seenCount[0]
        seenCount[0] = count
        if (count > 0 && (sent || following[0])) {
            glide()
        }
    }

    Column(Modifier.fillMaxSize()) {
        if (searching) {
            FindBar(
                query = findQuery,
                onQuery = {
                    findQuery = it
                    findPosition = 0
                },
                count = matches.size,
                position = findPosition,
                onPrevious = { if (matches.isNotEmpty()) findPosition = (findPosition + 1) % matches.size },
                onNext = { if (matches.isNotEmpty()) findPosition = (findPosition - 1 + matches.size) % matches.size },
                onClose = {
                    searching = false
                    findQuery = ""
                    findPosition = 0
                }
            )
            androidx.activity.compose.BackHandler {
                searching = false
                findQuery = ""
            }
        } else TopBar(
            title = convo.title,
            onBack = vm::openList,
            divider = scrolledUnder,
            // Which model answers here, as a chip that looks like what it is: a
            // control. The chat's name is on the list already; this is what you
            // might want to change while you are in it.
            titleContent = {
                ModelChip(
                    label = vm.modelFor(convo).label,
                    enabled = !vm.busy,
                    onClick = { pickingModel = true }
                )
            },
            trailing = {
                if (convo.messages.isNotEmpty()) {
                    MaikIconButton(description = stringResource(R.string.find_in_chat), onClick = { searching = true }) {
                        Magnifier(MaterialTheme.colorScheme.onBackground)
                    }
                }
                // A new question without backing out to the list first.
                MaikIconButton(description = stringResource(R.string.list_new_chat), onClick = vm::newChat) {
                    Plus(MaterialTheme.colorScheme.onBackground)
                }
            }
        )

        StatusStrip(vm, vm.modelFor(convo))

        LaunchedEffect(currentMatch, searching) {
            val target = currentMatch ?: return@LaunchedEffect
            if (!searching) return@LaunchedEffect
            // Items drawn below the newest message, which the index has to step over.
            val above = (if (hasFooter(vm, convo)) 1 else 0) +
                (if (vm.stoppedForHeat) 1 else 0) +
                (if (vm.busy || vm.askWhenLoaded == convo.id) 1 else 0)
            listState.animateScrollToItem(above + (convo.messages.lastIndex - target))
        }

        Box(Modifier.weight(1f)) {
        LazyColumn(
            state = listState,
            reverseLayout = true,
            modifier = Modifier.fillMaxSize(),
            // One 20 dp edge for everything in the chat. No padding at the bottom: the
            // message box below brings its own 12 dp margin.
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.Bottom)
        ) {
            // Items are listed newest first, because the list is drawn bottom-up.
            if (hasFooter(vm, convo)) {
                item(key = "footer", contentType = 3) {
                    // Asked but never answered, e.g. Android closed maik meanwhile. It
                    // sits where the answer will appear.
                    Box(Modifier.animateItem(fadeInSpec = tween(Motion.NORMAL, delayMillis = 120), placementSpec = null)) {
                        Chip(stringResource(R.string.chat_get_an_answer), vm::answerLast)
                    }
                }
            }

            // Heat is about the reply just written, so the notice sits with it, at the
            // bottom, and goes away when tapped.
            if (vm.stoppedForHeat) {
                item(key = "heat") {
                    NoticeCard(
                        text = stringResource(R.string.chat_stopped_for_heat),
                        dismissLabel = stringResource(R.string.chat_heat_dismiss),
                        onDismiss = vm::dismissHeatNotice
                    )
                }
            }

            // The live reply has no timestamp yet, so it keeps a key of its own. Neither
            // it nor the finished message animates in or out — fade and placement specs
            // are off on both — so the handover is still a silent swap in the same slot.
            // Also shown for a question queued while the model starts, so it never sits
            // there looking ignored.
            val queued = vm.askWhenLoaded == convo.id
            // Only the chat the reply belongs to shows it.
            val mine = vm.busy && vm.generatingId == convo.id
            if (mine || queued) {
                item(key = "live", contentType = 1) {
                    Column(Modifier.animateItem(placementSpec = null, fadeOutSpec = null)) {
                        val revealed = rememberSmoothReveal(if (mine) vm.streaming else "", gpu = vm.useGpu, fade = true)
                        val text = revealed.text
                        SideEffect {
                            handoff.shown = text.length
                            handoff.armed = true
                        }
                        // At least as tall as the dots, so the first line of text takes
                        // their place without the list shifting.
                        Box(Modifier.heightIn(min = 40.dp)) {
                            // The dots hand over to the first words instead of blinking out.
                            AnimatedContent(
                                targetState = text.isEmpty(),
                                transitionSpec = {
                                    fadeIn(tween(Motion.NORMAL)) togetherWith fadeOut(tween(Motion.QUICK))
                                },
                                label = "live"
                            ) { waiting ->
                                if (waiting) {
                                    Thinking(startingModel = if (queued) vm.modelFor(convo).label else null)
                                } else {
                                    Bubble(Message(text, fromUser = false), fade = revealed.fade)
                                }
                            }
                        }
                        // Room for the copy / read / retry row the saved reply will have,
                        // held empty now so nothing jumps when the reply is finished.
                        Spacer(Modifier.height(ReplyActionsHeight))
                    }
                }
            }

            // Keyed on when each message was written, not where it sits: deleting or
            // editing one otherwise renumbers everything below it and the row
            // animations play on the wrong messages.
            val keys = messageKeys(convo.messages)
            for (index in convo.messages.indices.reversed()) {
                val msg = convo.messages[index]
                item(key = keys[index], contentType = if (msg.fromUser) 0 else 1) {
                    Column(Modifier.animateItem(fadeInSpec = null, placementSpec = null, fadeOutSpec = null)) {
                        val newest = index == convo.messages.lastIndex
                        // A reply that was streaming a moment ago picks up the reveal
                        // where the live one left it. Taken once, so scrolling it out of
                        // view and back shows it whole.
                        val revealFrom = remember {
                            if (!msg.fromUser && newest && handoff.armed) {
                                handoff.armed = false
                                // An error replaces the streamed text rather than finishing it.
                                if (msg.isError) -1 else handoff.shown
                            } else -1
                        }
                        val body = @Composable {
                            Column {
                                // It keeps fading in its last words too, until it has caught up.
                                val revealed = if (revealFrom >= 0) rememberSmoothReveal(msg.text, vm.useGpu, revealFrom, fade = true) else null
                                val shownText = revealed?.text ?: msg.text
                                // The newest reply keeps the live slot's minimum height, so a
                                // one-line answer is the same size saved as it was streaming.
                                Box(if (newest && !msg.fromUser) Modifier.heightIn(min = 40.dp) else Modifier) {
                                    Bubble(
                                        if (shownText.length == msg.text.length) msg else msg.copy(text = shownText),
                                        onLongPress = { menuFor = index },
                                        fade = revealed?.fade ?: emptyList(),
                                        match = when {
                                            !searching || index !in matches -> Match.None
                                            index == currentMatch -> Match.Current
                                            else -> Match.Other
                                        }
                                    )
                                }
                                if (vm.debugMode && msg.stats != null) SpeedLine(msg.stats)
                                if (!msg.fromUser) {
                                    if (newest) {
                                        LatestReplyActions(
                                            vm = vm,
                                            msg = msg,
                                            reader = reader,
                                            arriving = revealFrom >= 0
                                        )
                                    } else if (msg.stopped && !msg.isError) {
                                        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                                            StoppedNote()
                                        }
                                    }
                                }
                            }
                        }
                        // A reply has just been on screen as the live bubble; fading it in
                        // again when it is saved made it blink. Only your own new messages
                        // rise in.
                        if (msg.fromUser) {
                            // Played once per message: scrolled away and back, it is simply there.
                            val rise = remember { index >= alreadyThere && risen.add(keys[index]) }
                            AppearsIn(play = rise) { body() }
                        } else body()
                    }
                }
            }

            if (vm.dropped > 0) {
                item(key = "dropped") { ContextNotice(vm.dropped) }
            }
        }

        // An empty chat has nothing to anchor to the bottom, so its name sits where
        // the eye lands.
        if (convo.messages.isEmpty() && !vm.busy) {
            ChatEmptyState()
        }

        // Scrolled up while a reply grows below: offer the way back rather than
        // pulling the reader down.
        androidx.compose.animation.AnimatedVisibility(
            visible = !atBottom && count > 0,
            enter = fadeIn(tween(Motion.NORMAL)) +
                slideInVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)) { it / 2 } +
                scaleIn(tween(Motion.NORMAL), initialScale = 0.9f),
            exit = fadeOut(tween(Motion.QUICK)) + scaleOut(tween(Motion.QUICK), targetScale = 0.9f),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
        ) {
            JumpToLatest {
                scope.launch { glide() }
            }
        }
        }

        // A message can be deleted while its menu is open — from a backup restore, or
        // the reply it belonged to being retried — so the menu closes itself.
        LaunchedEffect(menuFor, count) {
            if (menuFor != null && convo.messages.getOrNull(menuFor!!) == null) menuFor = null
        }

        // Long press on any message: copy, select, share, edit, delete.
        menuFor?.let { index ->
            val msg = convo.messages.getOrNull(index)
            if (msg != null) {
                ActionSheet(
                    title = if (msg.fromUser) stringResource(R.string.chat_your_message) else stringResource(R.string.chat_maik_s_reply),
                    subtitle = relativeTime(msg.at),
                    actions = messageActions(
                        vm = vm,
                        msg = msg,
                        index = index,
                        latest = index == convo.messages.lastIndex,
                        onSelectText = { selectingText = msg.text },
                        onEdit = { editing = index },
                        onDone = { menuFor = null }
                    ),
                    onDismiss = { menuFor = null }
                )
            }
        }

        if (choosingPhoto) {
            ActionSheet(
                actions = listOf(
                    SheetAction(stringResource(R.string.photo_take)) {
                        choosingPhoto = false
                        val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, vm.cameraTarget())
                        runCatching { takePhoto.launch(uri) }
                    },
                    SheetAction(stringResource(R.string.photo_choose)) {
                        choosingPhoto = false
                        pickPhoto.launch(
                            androidx.activity.result.PickVisualMediaRequest(
                                androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                            )
                        )
                    }
                ),
                onDismiss = { choosingPhoto = false }
            )
        }

        selectingText?.let { text ->
            SelectableMessageSheet(text) { selectingText = null }
        }

        editing?.let { index ->
            val editedMessage = convo.messages.getOrNull(index)
            val original = editedMessage?.text.orEmpty()
            EditMessageDialog(
                initial = original,
                onSend = {
                    vm.editAndResend(index, editedMessage?.at ?: -1L, it)
                    editing = null
                },
                onDismiss = { editing = null }
            )
        }

        if (pickingModel) {
            ModelPicker(
                current = vm.modelFor(convo),
                installed = vm.installedModels(),
                onPick = {
                    // A model that is not here yet opens its download, rather than
                    // switching the chat to something that cannot answer.
                    if (it.id in vm.installedModels()) vm.setModelForCurrentChat(it) else vm.downloadForCurrentChat(it)
                    pickingModel = false
                },
                onDismiss = { pickingModel = false }
            )
        }

        vm.pendingSwitch?.let { choice ->
            if (choice.chatId == convo.id) ModelSwitchDialog(choice, onDismiss = vm::dismissSwitch, onChoose = vm::resolveSwitch)
        }

        // The ways to start, right above the box and so above the keyboard too, where
        // they stay in reach while you type. They go once the chat has begun.
        AnimatedVisibility(
            visible = convo.messages.isEmpty() && !vm.busy && vm.askWhenLoaded != convo.id,
            enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing))
        ) {
            Starters { prefix ->
                input = prefix
                // Straight into typing the rest, keyboard up.
                scope.launch { focusAfterFirstFrame(composerFocus) }
            }
        }

        AnimatedVisibility(
            visible = lengthHint != 0L,
            enter = fadeIn(tween(Motion.NORMAL)) + expandVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(Motion.QUICK)) + shrinkVertically(tween(Motion.NORMAL, easing = FastOutSlowInEasing))
        ) {
            LengthHint(
                short = vm.shortAnswers,
                canRedo = !vm.busy && vm.stage is Stage.Ready,
                onRedo = {
                    lengthHint = 0L
                    vm.regenerate()
                }
            )
        }

        val stage = vm.stage
        val photoNotSupported = stringResource(R.string.photo_not_supported, vm.modelFor(convo).label)
        val photoWhy = when {
            !vm.canSeePhotos -> photoNotSupported
            stage is Stage.Broken -> stringResource(R.string.chat_hint_broken)
            stage is Stage.NeedsModel -> stringResource(R.string.chat_hint_needs_model)
            else -> stringResource(R.string.chat_waiting_for_the_model)
        }
        Composer(
            value = input,
            onValueChange = { input = it },
            // A waiting question counts as busy: Stop cancels it, and a second
            // question cannot be stacked behind it.
            busy = vm.busy || vm.askWhenLoaded == convo.id,
            // A question typed while the model starts can be sent; it is asked the
            // moment the model is ready.
            ready = stage is Stage.Ready || stage is Stage.Loading,
            focusRequester = composerFocus,
            photo = vm.pendingPhoto,
            onAttach = { choosingPhoto = true },
            attachEnabled = vm.canSeePhotos && (stage is Stage.Ready || stage is Stage.Loading),
            onAttachUnavailable = { toast(context, photoWhy) },
            onRemovePhoto = vm::removePendingPhoto,
            think = vm.think,
            onToggleThink = vm::toggleThink,
            shortAnswers = vm.shortAnswers,
            onToggleLength = {
                vm.toggleAnswerLength()
                // Only worth saying when there is an answer the change will not touch.
                val last = convo.messages.lastOrNull()
                lengthHint = if (last != null && !last.fromUser && !last.isError && !vm.busy) System.nanoTime() else 0L
            },
            onVoice = {
                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, voicePrompt)
                runCatching { voice.launch(intent) }.onFailure { toast(context, voiceUnavailable) }
            },
            onSend = {
                buzz()
                lengthHint = 0L
                vm.send(input)
                input = ""
            },
            onStop = {
                buzz()
                stoppedByHand[0] = true
                vm.stop()
            }
        )
    }
}

/**
 * The row under the newest reply: icons for a good one, "Try again" for a failed one.
 * Always the same height, used or not, so it matches the space the live reply held
 * open. [arriving] is for a reply saved just now: the row fades in over 150 ms
 * instead of snapping in as the text finishes.
 */
@Composable
private fun LatestReplyActions(vm: ChatViewModel, msg: Message, reader: ReadAloud, arriving: Boolean) {
    val context = LocalContext.current
    val shown = remember { Animatable(if (arriving) 0f else 1f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(150)) }
    val canAct = !vm.busy && vm.stage is Stage.Ready
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = ReplyActionsHeight)
            .graphicsLayer { alpha = shown.value },
        contentAlignment = Alignment.CenterStart
    ) {
        if (msg.isError) {
            // Drawn 10 dp left, the action's own padding, so the word starts on the edge.
            if (canAct) TextAction(stringResource(R.string.chat_try_again), vm::regenerate, Modifier.offset(x = (-10).dp))
        } else {
            ReplyActions(
                reading = reader.speakingAt == msg.at,
                canRetry = canAct,
                canContinue = canAct && msg.truncated,
                stopped = msg.stopped,
                onCopy = { copyToClipboard(context, msg.text) },
                onRead = { reader.toggle(context, msg.at, msg.text) },
                onRetry = vm::regenerate,
                onContinue = vm::continueReply
            )
        }
    }
}

/** The way back down: a small round button with a chevron, named for TalkBack. */
@Composable
private fun JumpToLatest(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.chat_jump_to_latest)
    val source = rememberPressSource()
    Box(
        Modifier
            .size(48.dp)
            .pressable(source)
            .clip(Corners.pill)
            .semantics { contentDescription = label }
            .clickable(source, LocalIndication.current, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier.size(40.dp).clip(Corners.pill).background(scheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            ChevronVertical(scheme.onSurface, up = false)
        }
    }
}

/**
 * The name and the promise, at a fixed height in the empty chat. It is placed by the
 * tallest the area has been, so the keyboard opening does not slide it up the screen;
 * it moves only if the keyboard would otherwise cover it.
 */
@Composable
private fun ChatEmptyState() {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A plain holder rather than state: it only ever grows, and is read in the same pass.
        val tallest = remember { floatArrayOf(0f) }
        if (maxHeight.value > tallest[0]) tallest[0] = maxHeight.value
        val top = minOf((tallest[0] * 0.3f).dp, (maxHeight - 96.dp).coerceAtLeast(0.dp))
        Column(
            Modifier.fillMaxWidth().padding(top = top, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Wordmark(size = 40)
            Spacer(Modifier.height(8.dp))
            Text(
                // True whatever the model is doing; the strip above says that.
                stringResource(R.string.chat_private_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.muted
            )
        }
    }
}

/**
 * The things people most often want from a phone with no signal, as one scrolling row.
 * Each one starts the message rather than sending it, so it can be finished in your
 * own words.
 */
@Composable
private fun Starters(onStarter: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            R.string.starter_translate to R.string.starter_translate_prefix,
            R.string.starter_explain to R.string.starter_explain_prefix,
            R.string.starter_summarise to R.string.starter_summarise_prefix,
            R.string.starter_message to R.string.starter_message_prefix
        ).forEach { (label, prefix) ->
            val text = stringResource(prefix)
            Chip(stringResource(label)) { onStarter(text) }
        }
    }
}

/**
 * What a long press on a message offers. The newest reply already shows copy and
 * read aloud underneath it, so its sheet leaves those out; older replies keep Copy.
 * Each action closes the menu through [onDone] once it has run.
 */
@Composable
private fun messageActions(
    vm: ChatViewModel,
    msg: Message,
    index: Int,
    latest: Boolean,
    onSelectText: () -> Unit,
    onEdit: () -> Unit,
    onDone: () -> Unit
): List<SheetAction> {
    val context = LocalContext.current
    fun action(label: String, destructive: Boolean = false, run: () -> Unit) =
        SheetAction(label, destructive) {
            run()
            onDone()
        }
    return buildList {
        // A failed reply has no copy icon under it, so it keeps Copy here.
        if (msg.fromUser || !latest || msg.isError) {
            add(action(stringResource(R.string.chat_copy)) { copyToClipboard(context, msg.text) })
        }
        add(action(stringResource(R.string.chat_select_text), run = onSelectText))
        add(action(stringResource(R.string.chat_share)) { shareText(context, msg.text) })
        if (msg.fromUser && !vm.busy && vm.stage is Stage.Ready) {
            add(action(stringResource(R.string.chat_edit_and_send_again), run = onEdit))
        }
        if (!vm.busy) {
            add(action(stringResource(R.string.chat_delete_message), destructive = true) {
                vm.deleteMessage(index, msg.at)
            })
        }
    }
}

/**
 * Down to the newest message with a soft spring rather than a jump. The list is laid
 * out bottom-up, so the bottom is item 0 at offset 0. When that item is already on
 * screen the exact distance is known and a gentle spring covers it; from further up,
 * the list's own animated scroll finds its way there.
 */
internal suspend fun LazyListState.glideToBottom() {
    if (!canScrollBackward) return
    if (firstVisibleItemIndex == 0) {
        animateScrollBy(
            -firstVisibleItemScrollOffset.toFloat(),
            spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
        )
    } else {
        animateScrollToItem(0)
    }
}
