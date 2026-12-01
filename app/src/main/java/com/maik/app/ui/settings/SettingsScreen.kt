package com.maik.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.maik.app.*
import com.maik.app.R
import com.maik.app.BuildConfig
import com.maik.app.data.*
import com.maik.app.ui.chat.toast
import com.maik.app.ui.components.*
import com.maik.app.ui.theme.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings as one calm scroll. A menu of six pages made people open each one to
 * find a single switch; here everything is in sight, and only Instructions, which
 * needs a whole screen to type in, is a page of its own.
 */
@Composable
fun SettingsScreen(vm: ChatViewModel) {
    // Held out here so that coming back from Instructions lands where you left,
    // with the same parts open.
    val scroll = rememberScrollState()
    var advancedOpen by rememberSaveable { mutableStateOf(false) }
    var licencesOpen by rememberSaveable { mutableStateOf(false) }

    AnimatedContent(
        // Root, Models and the retired pages all show the same scroll, so moving
        // between them is not a page change and should not animate like one.
        targetState = vm.settingsPage == SettingsPage.Instructions,
        transitionSpec = { if (targetState) forward() else backward() },
        label = "settings"
    ) { instructions ->
        if (instructions) {
            InstructionsPage(vm)
        } else {
            SettingsList(
                vm = vm,
                scroll = scroll,
                advancedOpen = advancedOpen,
                onAdvanced = { advancedOpen = it },
                licencesOpen = licencesOpen,
                onLicences = { licencesOpen = it }
            )
        }
    }
}

@Composable
private fun SettingsList(
    vm: ChatViewModel,
    scroll: ScrollState,
    advancedOpen: Boolean,
    onAdvanced: (Boolean) -> Unit,
    licencesOpen: Boolean,
    onLicences: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    // Up here, not inside a section: a scope that leaves the composition early would
    // abandon a backup halfway through writing it.
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<ModelSpec?>(null) }
    var confirmWipe by remember { mutableStateOf(false) }
    // Reading the disk is not observable state; the version is what makes a deletion
    // or a finished download show up here.
    val installed = remember(vm.storageVersion) { vm.installedModels() }
    val ram = remember { vm.totalRamBytes() }

    // "Choose a different model" links arrive as the Models page. The model section is
    // at the top, so showing it means scrolling there.
    val fromModelsLink = vm.settingsPage == SettingsPage.Models
    LaunchedEffect(fromModelsLink) { if (fromModelsLink) scroll.animateScrollTo(0) }
    // Root and Models look the same, so one back should leave both. Without this, back
    // from Models would land on Root and seem to do nothing.
    BackHandler(enabled = fromModelsLink) {
        vm.leaveModels()
        if (vm.screen == Screen.Settings) vm.back()
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // Serialising every chat is the slow part, not the write; the view model
            // takes its copy here and encodes off the main thread.
            val json = vm.backupJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray()) } != null
                }.getOrDefault(false)
            }
            toast(context, context.getString(if (ok) R.string.settings_backup_done else R.string.settings_backup_failed))
        }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            val added = text?.let { vm.restoreJson(it) }
            toast(
                context,
                if (added == null) context.getString(R.string.settings_restore_failed)
                else context.resources.getQuantityString(R.plurals.settings_restore_done, added, added)
            )
        }
    }

    Column(Modifier.fillMaxSize()) {
        TopBar(
            title = stringResource(R.string.settings_settings),
            onBack = {
                if (fromModelsLink) {
                    vm.leaveModels()
                    if (vm.screen == Screen.Settings) vm.openList()
                } else {
                    vm.openList()
                }
            }
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(20.dp))

            Section(stringResource(R.string.settings_section_model)) {
                Models.ALL.forEach { model ->
                    ModelCard(
                        vm = vm,
                        model = model,
                        installed = model.id in installed,
                        tooLittleRam = ram in 1 until model.minRamBytes,
                        onDelete = { confirmDelete = model }
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }

            Section(stringResource(R.string.settings_section_answers)) {
                SettingsCard {
                    val flat = vm.systemPrompt.replace('\n', ' ').trim()
                    NavRow(
                        title = stringResource(R.string.settings_instructions),
                        detail = when {
                            vm.systemPrompt == DEFAULT_SYSTEM_PROMPT -> stringResource(R.string.settings_instructions_default)
                            flat.length > 46 -> flat.take(46).trimEnd() + "…"
                            else -> flat
                        },
                        onClick = { vm.openSettingsPage(SettingsPage.Instructions) }
                    )
                }
            }

            Section(stringResource(R.string.settings_section_phone)) {
                SettingsCard {
                    SwitchRow(
                        title = stringResource(R.string.settings_keep_cool),
                        detail = stringResource(R.string.settings_keep_cool_detail),
                        checked = vm.keepCool,
                        onChange = vm::updateKeepCool
                    )
                    InsetLine()
                    SwitchRow(
                        title = stringResource(R.string.settings_vibration),
                        detail = stringResource(R.string.settings_vibration_detail),
                        checked = vm.hapticsEnabled,
                        onChange = vm::updateHaptics
                    )
                }
            }

            Section(stringResource(R.string.settings_section_look)) {
                ThemePicker(selected = vm.themeMode, onSelect = vm::updateThemeMode)
            }

            Section(stringResource(R.string.settings_section_chats)) {
                SettingsCard {
                    // Saving nothing would only make an empty file.
                    if (vm.conversations.isNotEmpty()) {
                        ActionRow(stringResource(R.string.settings_backup_chats)) { save.launch("maik-chats.json") }
                        InsetLine()
                    }
                    ActionRow(stringResource(R.string.settings_restore_chats)) {
                        open.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                    }
                    if (vm.conversations.isNotEmpty()) {
                        InsetLine()
                        ActionRow(stringResource(R.string.settings_delete_all_chats), color = scheme.error) {
                            confirmWipe = true
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Hint(stringResource(R.string.settings_backup_explainer), Modifier.padding(horizontal = 4.dp))
            }

            Section(stringResource(R.string.settings_section_about)) {
                SettingsCard {
                    Column(
                        Modifier
                            .semantics(mergeDescendants = true) {}
                            .padding(16.dp)
                    ) {
                        Wordmark(size = 26)
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.settings_about_line),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface
                        )
                        Spacer(Modifier.height(4.dp))
                        Hint(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME))
                    }
                    InsetLine()
                    ExpandRow(
                        title = stringResource(R.string.settings_licences),
                        open = licencesOpen,
                        onToggle = { onLicences(!licencesOpen) }
                    )
                    Collapsible(licencesOpen) {
                        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                            LICENCES.forEach { (what, licence) -> LicenceLine(what, licence) }
                            Spacer(Modifier.height(8.dp))
                            Hint(stringResource(R.string.settings_licence_note))
                            Spacer(Modifier.height(4.dp))
                            RowAction(stringResource(R.string.settings_source_code)) {
                                runCatching<Unit> {
                                    context.startActivity(
                                        android.content.Intent(
                                            android.content.Intent.ACTION_VIEW,
                                            android.net.Uri.parse("https://github.com/hrach-gevorgyan/maik")
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Kept out of the way: both are for when something needs looking into,
            // not everyday choices.
            ExpandHeading(
                title = stringResource(R.string.settings_section_advanced),
                open = advancedOpen,
                onToggle = { onAdvanced(!advancedOpen) }
            )
            Collapsible(advancedOpen) {
                Column {
                    Spacer(Modifier.height(4.dp))
                    SettingsCard {
                        SwitchRow(
                            title = stringResource(R.string.settings_use_gpu),
                            detail = stringResource(R.string.settings_use_gpu_detail),
                            checked = vm.useGpu,
                            onChange = vm::updateUseGpu
                        )
                        InsetLine()
                        SwitchRow(
                            title = stringResource(R.string.settings_show_speed),
                            detail = null,
                            checked = vm.debugMode,
                            onChange = vm::updateDebug
                        )
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    confirmDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            containerColor = scheme.surfaceVariant,
            title = { DialogTitle(stringResource(R.string.settings_delete_model_title, model.label)) },
            text = {
                Text(
                    stringResource(R.string.settings_delete_model_detail, fileSize(model.approxBytes)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteModel(model)
                    confirmDelete = null
                }) { Text(stringResource(R.string.settings_delete), color = scheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(stringResource(R.string.settings_cancel), color = scheme.onSurfaceVariant)
                }
            }
        )
    }

    if (confirmWipe) {
        AlertDialog(
            onDismissRequest = { confirmWipe = false },
            containerColor = scheme.surfaceVariant,
            title = { DialogTitle(stringResource(R.string.settings_delete_all_title)) },
            text = {
                Text(
                    stringResource(R.string.settings_delete_all_detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteAll()
                    confirmWipe = false
                }) { Text(stringResource(R.string.settings_delete_all), color = scheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmWipe = false }) {
                    Text(stringResource(R.string.settings_cancel), color = scheme.onSurfaceVariant)
                }
            }
        )
    }
}

/* ---------- model ---------- */

/**
 * One model, its state, and the one thing that makes sense to do with it now. The
 * whole card is the tap target for that thing; Delete is its own small button so it
 * is never hit by accident on the way.
 */
@Composable
private fun ModelCard(
    vm: ChatViewModel,
    model: ModelSpec,
    installed: Boolean,
    tooLittleRam: Boolean,
    onDelete: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val downloadingId by DownloadBus.modelId.collectAsState()
    val running by DownloadBus.running.collectAsState()
    val progress by DownloadBus.progress.collectAsState()
    val downloading = running && downloadingId == model.id
    val inUse = installed && vm.spec.id == model.id
    val fraction = progress?.let { if (it.total > 0) it.bytes.toFloat() / it.total else 0f } ?: 0f
    val partial = remember(vm.storageVersion, downloading) { vm.partialBytes(model) }
    val buzz = tap()

    val action: (() -> Unit)? = when {
        downloading || !installed -> ({ vm.openDownload(model) })
        !inUse -> ({ vm.selectModel(model) })
        else -> null
    }
    val actionLabel = when {
        downloading -> stringResource(R.string.settings_view_download)
        !installed -> stringResource(R.string.settings_download)
        !inUse -> stringResource(R.string.settings_use_for_new_chats)
        else -> null
    }

    val borderColor by animateColorAsState(
        if (inUse) scheme.primary else Color.Transparent, tween(Motion.NORMAL), label = "modelBorder"
    )
    Column(
        Modifier
            .fillMaxWidth()
            .animateContentSize(tween(Motion.NORMAL))
            .clip(Corners.card)
            .background(scheme.surfaceVariant)
            .border(2.dp, borderColor, Corners.card)
            .then(
                if (action != null) {
                    Modifier.clickable(onClickLabel = actionLabel, role = Role.Button) {
                        buzz()
                        action()
                    }
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                }
            )
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(model.label, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Spacer(Modifier.weight(1f))
            when {
                inUse -> Tag(stringResource(R.string.settings_in_use), scheme.primary)
                installed -> Tag(stringResource(R.string.settings_downloaded), scheme.muted)
            }
        }
        Spacer(Modifier.height(2.dp))
        Hint("${model.params} · ${fileSize(model.approxBytes)}")
        Spacer(Modifier.height(6.dp))
        Text(stringResource(model.blurbRes), style = MaterialTheme.typography.bodySmall, color = scheme.onSurface)
        if (model.heavy) {
            Spacer(Modifier.height(2.dp))
            Hint(stringResource(R.string.settings_heavy_model))
        }
        if (tooLittleRam && !installed) {
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.settings_low_memory),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error
            )
        }

        if (downloading) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth(),
                color = scheme.primary,
                trackColor = scheme.outline
            )
        }

        Spacer(Modifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The card already does this on tap; the words are there so you know it will.
            val status = if (downloading) {
                stringResource(R.string.settings_downloading, (fraction * 100).toInt())
            } else {
                actionLabel
            }
            if (status != null) {
                Text(
                    status,
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                    modifier = Modifier.padding(vertical = 14.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            if (installed && !downloading && !vm.isLoadingModel) {
                RowAction(stringResource(R.string.settings_delete), scheme.error, onDelete)
            }
        }
        if (!installed && !downloading && partial > 0) {
            Hint(stringResource(R.string.settings_partial_present, fileSize(partial), fileSize(model.approxBytes)))
            RowAction(stringResource(R.string.settings_remove_partial), scheme.error) { vm.removePartialDownload(model) }
        }
        if (installed && vm.isLoadingModel) {
            Hint(stringResource(R.string.settings_wait_for_load))
        }
    }
}

/* ---------- look ---------- */

/** Three choices of one kind, so one control: a row of segments, one lit. */
@Composable
private fun ThemePicker(selected: ThemeMode, onSelect: (ThemeMode) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(Corners.pill)
            .background(scheme.surfaceVariant)
            .padding(4.dp)
            .selectableGroup()
    ) {
        listOf(
            ThemeMode.SYSTEM to stringResource(R.string.settings_theme_system),
            ThemeMode.DARK to stringResource(R.string.settings_dark),
            ThemeMode.LIGHT to stringResource(R.string.settings_light)
        ).forEach { (mode, label) ->
            val on = selected == mode
            val fill by animateColorAsState(
                if (on) scheme.primary else Color.Transparent, tween(Motion.NORMAL), label = "segment"
            )
            val ink by animateColorAsState(
                if (on) scheme.onPrimary else scheme.onSurface, tween(Motion.NORMAL), label = "segmentText"
            )
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .clip(Corners.pill)
                    .background(fill)
                    .selectable(selected = on, role = Role.RadioButton) {
                        if (!on) {
                            buzz()
                            onSelect(mode)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, color = ink)
            }
        }
    }
}

/* ---------- instructions ---------- */

@Composable
private fun InstructionsPage(vm: ChatViewModel) {
    var draft by rememberSaveable { mutableStateOf(vm.systemPrompt) }
    val context = LocalContext.current

    // The arrow, the system back gesture and Save all keep what was typed. Unchanged
    // instructions aren't re-saved, because saving restarts the conversation.
    fun leave() {
        if (draft.trim().ifEmpty { DEFAULT_SYSTEM_PROMPT } != vm.systemPrompt) {
            vm.updateSystemPrompt(draft)
            toast(context, context.getString(R.string.settings_instructions_saved))
        }
        vm.openSettingsPage(SettingsPage.Root)
    }
    // Only while this is the page: during the exit animation it is still composed.
    BackHandler(enabled = vm.settingsPage == SettingsPage.Instructions) { leave() }

    Column(Modifier.fillMaxSize()) {
        TopBar(title = stringResource(R.string.settings_instructions), onBack = ::leave)
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .imePadding()
                .padding(20.dp)
        ) {
            Hint(stringResource(R.string.settings_instructions_explainer))
            Spacer(Modifier.height(16.dp))
            EditorField(
                draft,
                label = stringResource(R.string.settings_instructions),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Sentences
                )
            ) { draft = it }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hint(pluralStringResource(R.plurals.settings_character_count, draft.length, draft.length))
                Spacer(Modifier.weight(1f))
                if (draft != DEFAULT_SYSTEM_PROMPT) {
                    RowAction(stringResource(R.string.settings_reset)) { draft = DEFAULT_SYSTEM_PROMPT }
                }
            }
            Spacer(Modifier.height(14.dp))
            BigButton(stringResource(R.string.settings_save)) { leave() }
        }
    }
}

/* ---------- building blocks ---------- */

/** Everything maik is built out of, and what each may be used under. */
private val LICENCES = listOf(
    "LiteRT-LM" to "Apache 2.0, Google",
    "Android, Compose" to "Apache 2.0, Google",
    "Kotlin" to "Apache 2.0, JetBrains",
    "HK Grotesk" to "SIL Open Font Licence 1.1",
    "Gemma 4 E4B, E2B" to "Apache 2.0, Google"
)

/** A small caps tag over a group, and the same gap below every group. */
@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SectionTag(title, Modifier.padding(horizontal = 4.dp))
        Spacer(Modifier.height(8.dp))
        content()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTag(title: String, modifier: Modifier = Modifier) {
    Text(
        title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.muted,
        modifier = modifier.semantics { heading() }
    )
}

/** The one card shape in Settings, so groups read as groups and nothing else does. */
@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(Corners.card)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        content = content
    )
}

/** Between rows in one card; inset so the card's edge stays clean. */
@Composable
private fun InsetLine() {
    Box(
        Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outline)
    )
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.muted, modifier = modifier)
}

@Composable
private fun Tag(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .clip(Corners.pill)
            .border(1.dp, color.copy(alpha = 0.4f), Corners.pill)
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

@Composable
private fun SwitchRow(
    title: String,
    detail: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, role = Role.Switch) {
                buzz()
                onChange(it)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            if (detail != null) {
                Spacer(Modifier.height(2.dp))
                Hint(detail)
            }
        }
        Spacer(Modifier.width(14.dp))
        Switch(
            checked = checked,
            // The row handles the tap, so the switch isn't a second, separate stop.
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = scheme.onPrimary,
                checkedTrackColor = scheme.primary,
                uncheckedThumbColor = scheme.muted,
                uncheckedTrackColor = scheme.surface,
                uncheckedBorderColor = scheme.outline
            )
        )
    }
}

/** A row that opens a page: its name, what it is set to now, and an arrow. */
@Composable
private fun NavRow(title: String, detail: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val buzz = tap()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button) {
                buzz()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = scheme.onSurface)
            Spacer(Modifier.height(2.dp))
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.rotate(180f)) { ChevronLeft(scheme.muted) }
    }
}

/** A row that does one thing when tapped. */
@Composable
private fun ActionRow(
    title: String,
    color: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    val buzz = tap()
    Text(
        title,
        style = MaterialTheme.typography.titleMedium,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(role = Role.Button) {
                buzz()
                onClick()
            }
            .padding(horizontal = 16.dp, vertical = 15.dp)
    )
}

/** Opens and closes the part below it; the arrow turns to say which. */
@Composable
private fun ExpandRow(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .expandable(open, onToggle)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Chevron(open)
    }
}

/** A section tag that is also the switch for its section. */
@Composable
private fun ExpandHeading(title: String, open: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(Corners.small)
            .expandable(open, onToggle)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SectionTag(title, Modifier.weight(1f))
        Chevron(open)
    }
}

@Composable
private fun Modifier.expandable(open: Boolean, onToggle: () -> Unit): Modifier {
    val buzz = tap()
    return clickable(
        // TalkBack says what the tap will do, so a closed part isn't a dead end.
        onClickLabel = stringResource(if (open) R.string.settings_hide else R.string.settings_show),
        role = Role.Button
    ) {
        buzz()
        onToggle()
    }
}

@Composable
private fun Chevron(open: Boolean) {
    // The glyph points left; a quarter turn either way makes it point down or up.
    val turn by animateFloatAsState(if (open) 90f else 270f, tween(Motion.NORMAL), label = "chevron")
    Box(Modifier.rotate(turn)) { ChevronLeft(MaterialTheme.colorScheme.muted) }
}

@Composable
private fun Collapsible(open: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = open,
        enter = expandVertically(tween(Motion.NORMAL)) + fadeIn(tween(Motion.NORMAL)),
        exit = shrinkVertically(tween(Motion.NORMAL)) + fadeOut(tween(Motion.NORMAL))
    ) { content() }
}

@Composable
private fun LicenceLine(what: String, licence: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .padding(vertical = 5.dp)
    ) {
        Text(
            what,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(130.dp)
        )
        Hint(licence)
    }
}

@Composable
private fun RowAction(
    label: String,
    color: Color = MaterialTheme.colorScheme.primary,
    onClick: () -> Unit
) {
    val buzz = tap()
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = color,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(Corners.small)
            .clickable(role = Role.Button) {
                buzz()
                onClick()
            }
            .padding(horizontal = 12.dp, vertical = 14.dp)
    )
}
