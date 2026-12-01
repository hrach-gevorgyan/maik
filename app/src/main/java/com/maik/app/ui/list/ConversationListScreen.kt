package com.maik.app.ui.list

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maik.app.*
import com.maik.app.R
import com.maik.app.data.*
import com.maik.app.ui.chat.shareText
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.*

/* ================= conversation list ================= */

@Composable
fun ConversationListScreen(vm: ChatViewModel) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val context = androidx.compose.ui.platform.LocalContext.current
    var menuFor by remember { mutableStateOf<Conversation?>(null) }
    var renaming by remember { mutableStateOf<Conversation?>(null) }
    var confirmDelete by remember { mutableStateOf<Conversation?>(null) }

    Column(Modifier.fillMaxSize()) {
        // The same 56 dp as TopBar on every other screen, so the bar holds still when
        // moving between them.
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Wordmark(size = 26)
            Spacer(Modifier.weight(1f))
            MaikIconButton(description = stringResource(R.string.list_settings), onClick = vm::openSettings) { Sliders(scheme.onBackground) }
        }
        HorizontalLine()

        // Search only earns its space once there is enough to search through.
        if (vm.conversations.size >= 2 || vm.query.isNotBlank()) {
            Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 8.dp)) {
                SearchField(vm.query) { vm.query = it }
            }
        }

        Box(Modifier.weight(1f)) {
            when {
                vm.conversations.isEmpty() -> EmptyList {
                    buzz()
                    vm.newChat()
                }

                vm.visibleConversations.isEmpty() -> Column(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        stringResource(R.string.list_nothing_matches, vm.query.trim()),
                        style = MaterialTheme.typography.bodyLarge,
                        color = scheme.muted
                    )
                }

                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 104.dp)
                ) {
                    itemsIndexed(
                        vm.visibleConversations,
                        key = { _, convo -> convo.id }
                    ) { _, convo ->
                        // No line between rows: the spacing alone separates them.
                        Box(Modifier.animateItem()) {
                            SwipeToDelete(onDelete = { confirmDelete = convo }) {
                                ConversationRow(
                                    convo = convo,
                                    onOpen = { vm.open(convo.id) },
                                    onLongPress = {
                                        buzz()
                                        menuFor = convo
                                    },
                                    writing = vm.generatingId == convo.id,
                                    onPin = { vm.togglePin(convo.id) },
                                    onRename = { renaming = convo },
                                    onDelete = { confirmDelete = convo }
                                )
                            }
                        }
                    }
                }
            }

            // With no chats yet the empty state carries its own New chat, right under
            // the words; a second one in the corner would only compete with it.
            if (vm.conversations.isNotEmpty()) {
                AppearsIn {
                    NewChatButton {
                        buzz()
                        vm.newChat()
                    }
                }
            }
        }
    }

    menuFor?.let { convo ->
        ActionSheet(
            title = convo.title,
            subtitle = pluralStringResource(R.plurals.list_message_count, convo.messages.size, convo.messages.size, relativeTime(convo.updatedAt)),
            actions = listOf(
                SheetAction(if (convo.pinned) stringResource(R.string.list_unpin) else stringResource(R.string.list_pin_to_top)) {
                    vm.togglePin(convo.id)
                    menuFor = null
                },
                SheetAction(stringResource(R.string.list_share_chat)) {
                    shareText(context, vm.chatAsText(convo.id))
                    menuFor = null
                },
                SheetAction(stringResource(R.string.list_rename)) {
                    renaming = convo
                    menuFor = null
                },
                SheetAction(stringResource(R.string.list_delete), destructive = true) {
                    confirmDelete = convo
                    menuFor = null
                }
            ),
            onDismiss = { menuFor = null }
        )
    }

    confirmDelete?.let { convo ->
        MaikDialog(
            title = stringResource(R.string.list_delete_this_chat),
            onDismiss = { confirmDelete = null },
            text = pluralStringResource(R.plurals.list_delete_detail, convo.messages.size, convo.title, convo.messages.size),
            confirmLabel = stringResource(R.string.list_delete),
            onConfirm = {
                vm.delete(convo.id)
                confirmDelete = null
            },
            destructive = true,
            dismissLabel = stringResource(R.string.list_cancel)
        )
    }

    renaming?.let { convo ->
        var draft by rememberSaveable(convo.id, stateSaver = TextFieldValue.Saver) {
            mutableStateOf(TextFieldValue(convo.title, selection = TextRange(0, convo.title.length)))
        }
        val focus = remember { FocusRequester() }
        fun save() {
            if (draft.text.isBlank()) return
            vm.rename(convo.id, draft.text)
            renaming = null
        }
        MaikDialog(
            title = stringResource(R.string.list_rename),
            onDismiss = { renaming = null },
            confirmLabel = stringResource(R.string.list_save),
            onConfirm = ::save,
            confirmEnabled = draft.text.isNotBlank(),
            dismissLabel = stringResource(R.string.list_cancel)
        ) {
            EditorField(
                value = draft,
                onValueChange = { draft = it },
                label = stringResource(R.string.list_rename),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.focusRequester(focus)
            )
            // The dialog has its own window; wait for its first frame before focusing.
            LaunchedEffect(convo.id) { focusAfterFirstFrame(focus) }
        }
    }
}

/** The one acid thing on the list: a pill with a plus and "New chat". */
@Composable
private fun NewChatPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val source = rememberPressSource()
    Row(
        modifier
            .pressable(source)
            .heightIn(min = 56.dp)
            .clip(Corners.pill)
            .background(scheme.primary)
            .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Plus(scheme.onPrimary)
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.list_new_chat),
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onPrimary
        )
    }
}

@Composable
private fun NewChatButton(onClick: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
        NewChatPill(onClick, Modifier.padding(20.dp))
    }
}

@Composable
private fun EmptyList(onNewChat: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        RisesIn(key = "empty") {
            Column {
                Wordmark(size = 40)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.list_empty),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.muted
                )
                Spacer(Modifier.height(24.dp))
                NewChatPill(onNewChat)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRow(
    convo: Conversation,
    writing: Boolean,
    onOpen: () -> Unit,
    onLongPress: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val pinned = stringResource(R.string.list_pinned)
    val pinLabel = stringResource(if (convo.pinned) R.string.list_unpin else R.string.list_pin_to_top)
    val renameLabel = stringResource(R.string.list_rename)
    val deleteLabel = stringResource(R.string.list_action_delete)
    val optionsLabel = stringResource(R.string.common_options)
    val source = rememberPressSource()
    Row(
        Modifier
            .fillMaxWidth()
            // Opaque, so the delete panel behind it only shows where the row has moved.
            .background(scheme.background)
            // Only the contents shrink, inside the opaque ground, so the panel never peeks out.
            .pressable(source, ROW_PRESS_SCALE)
            .combinedClickable(
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = onOpen,
                onLongClick = onLongPress,
                onLongClickLabel = optionsLabel
            )
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(pinLabel) { onPin(); true },
                    CustomAccessibilityAction(renameLabel) { onRename(); true },
                    CustomAccessibilityAction(deleteLabel) { onDelete(); true }
                )
            }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                convo.title,
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (convo.preview.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    convo.preview,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        // The pin sits with the time, so every title keeps the same left edge.
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (convo.pinned) {
                PinMark(
                    scheme.muted,
                    Modifier.semantics { contentDescription = pinned }
                )
                Spacer(Modifier.width(4.dp))
            }
            Text(
                if (writing) stringResource(R.string.chat_writing) else relativeTime(convo.updatedAt),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.muted
            )
        }
    }
}

/** A small push pin, drawn to match the other glyphs' weight. */
@Composable
private fun PinMark(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(14.dp).rotate(35f)) {
        val w = size.width
        val s = w * 0.12f
        // Cap, body and the flat rim the needle comes out of.
        drawLine(tint, Offset(w * 0.32f, w * 0.12f), Offset(w * 0.68f, w * 0.12f), s, StrokeCap.Round)
        val body = Path().apply {
            moveTo(w * 0.38f, w * 0.12f)
            lineTo(w * 0.62f, w * 0.12f)
            lineTo(w * 0.68f, w * 0.52f)
            lineTo(w * 0.32f, w * 0.52f)
            close()
        }
        drawPath(body, tint)
        drawLine(tint, Offset(w * 0.2f, w * 0.56f), Offset(w * 0.8f, w * 0.56f), s, StrokeCap.Round)
        drawLine(tint, Offset(w * 0.5f, w * 0.56f), Offset(w * 0.5f, w * 0.92f), w * 0.1f, StrokeCap.Round)
    }
}

/**
 * Swipe a chat aside to delete it. The row itself confirms first, so a swipe that
 * was meant as a scroll can never lose a conversation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeToDelete(onDelete: () -> Unit, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != SwipeToDismissBoxValue.Settled) {
                buzz()
                onDelete()
            }
            // Never actually dismiss: the confirmation decides, and the row springs back.
            false
        }
    )
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(scheme.error.copy(alpha = 0.12f))
                    .padding(horizontal = 20.dp),
                contentAlignment = if (state.dismissDirection == SwipeToDismissBoxValue.EndToStart)
                    Alignment.CenterEnd else Alignment.CenterStart
            ) {
                Text(
                    stringResource(R.string.list_delete),
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.error
                )
            }
        },
        content = { content() }
    )
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    val label = stringResource(R.string.list_search_conversations)
    // Filled, not outlined: on the near-black ground a border all but disappears.
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Magnifier(scheme.muted)
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
            if (value.isEmpty()) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.muted
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface),
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = label }
            )
        }
        if (value.isNotEmpty()) {
            val clear = stringResource(R.string.list_clear_search)
            val clearSource = rememberPressSource()
            Box(
                Modifier
                    .minimumInteractiveComponentSize()
                    .pressable(clearSource)
                    .clip(Corners.pill)
                    .clickable(clearSource, LocalIndication.current, role = Role.Button, onClickLabel = clear) {
                        onValueChange("")
                        focusManager.clearFocus()
                    }
                    .semantics { contentDescription = clear },
                contentAlignment = Alignment.Center
            ) {
                Close(scheme.onSurfaceVariant)
            }
        }
    }
}

