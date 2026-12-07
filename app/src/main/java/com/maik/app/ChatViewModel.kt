package com.maik.app

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation as LmConversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Message as LmMessage
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import com.maik.app.data.*
import com.maik.app.engine.*
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the engine is doing, independent of which screen you're looking at. */
sealed interface Stage {
    data object NeedsModel : Stage
    data class Downloading(val bytes: Long, val total: Long, val verifying: Boolean = false) : Stage {
        val fraction: Float get() = if (total > 0) bytes.toFloat() / total else 0f
    }

    data object Loading : Stage
    data object Ready : Stage

    /** [detail] is the raw engine message, kept for the expandable section. */
    data class Broken(val summary: String, val detail: String, val fix: Fix) : Stage
}

/** The one action that can actually cure a [Stage.Broken]. */
enum class Fix { RESUME_DOWNLOAD, REDOWNLOAD, RETRY_LOAD }

enum class Screen { List, Chat, Settings, Setup }

/** Which compute unit the loaded engine ended up on. */
enum class Backend { GPU, CPU, NONE }

/** An opened chat that was started with a different model from the one loaded. */
data class ModelSwitch(val chatId: String, val chatModel: ModelSpec, val loaded: ModelSpec)

class ChatViewModel(app: Application) : AndroidViewModel(app) {

    private val store = ModelStore(app.applicationContext)
    private val chats = ChatStore(app.applicationContext)
    private val photos = Photos(app.applicationContext)

    /** A photo chosen for the next message, not yet sent. */
    var pendingPhoto by mutableStateOf<String?>(null)
        private set

    /** Whether the model that would answer in the open chat can look at photos. */
    val canSeePhotos: Boolean get() = modelFor(current).vision

    /** Where the camera writes before the photo is imported. */
    fun cameraTarget(): java.io.File = photos.cameraTarget()

    /** Copies and shrinks a photo for the next message. */
    fun attachPhoto(uri: android.net.Uri, onFailed: () -> Unit) {
        viewModelScope.launch {
            // Claim the destination first: a save landing mid-copy would otherwise see
            // a file no message refers to and delete it out from under the import.
            val target = photos.reserve()
            photosBeingImported += target.absolutePath
            val file = try {
                withContext(Dispatchers.IO) { photos.importFrom(uri, target) }
            } finally {
                photosBeingImported -= target.absolutePath
            }
            if (file == null) onFailed() else pendingPhoto = file.absolutePath
            // The camera's full-size original has served its purpose either way.
            withContext(Dispatchers.IO) { photos.clearCameraCapture() }
        }
    }

    fun removePendingPhoto() {
        pendingPhoto = null
    }

    val conversations = mutableStateListOf<Conversation>()

    /** The model new chats use. */
    val spec: ModelSpec get() = preferred()

    /** The model the engine is loading or has loaded — what the setup screen offers. */
    var target by mutableStateOf(Models.DEFAULT)
        private set

    fun installedModels(): Set<String> = store.installed()

    var screen by mutableStateOf(Screen.List)
        private set
    var currentId by mutableStateOf<String?>(null)
        private set
    var stage by mutableStateOf<Stage>(Stage.NeedsModel)
        private set
    var busy by mutableStateOf(false)
        private set

    /**
     * Tracks a running reply in one place.
     *
     * The screen watches [busy]; the process watches the same fact, so that a
     * memory warning arriving mid-reply cannot take the model out from under it.
     */
    private fun markBusy(running: Boolean) {
        busy = running
        LocalEngine.generating = running
    }
    /** Only the speed line reads this, to name GPU or CPU. */
    private var backend = Backend.NONE
    var query by mutableStateOf("")

    /**
     * Settings is one scroll; only Instructions, which needs a whole screen to type
     * in, is a page of its own.
     */
    var instructionsOpen by mutableStateOf(false)
        private set
    var themeMode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    var systemPrompt by mutableStateOf(DEFAULT_SYSTEM_PROMPT)
        private set
    var hapticsEnabled by mutableStateOf(true)
        private set
    var useGpu by mutableStateOf(false)
        private set

    /** Whether replies are asked to be brief. */
    var shortAnswers by mutableStateOf(true)
        private set

    /** Whether the next question is thought through first. Spent by sending it. */
    var think by mutableStateOf(false)
        private set

    fun toggleThink() {
        think = !think
    }

    fun toggleAnswerLength() {
        shortAnswers = !shortAnswers
        store.setShortAnswers(shortAnswers)
        // The instruction is fixed when a conversation starts, so the next message needs
        // a new one. A reply being written now is left to finish: the hint promises the
        // change applies from the next message, not that this answer is cut off.
        if (busy) sessionStale = true else viewModelScope.launch { endSession() }
    }

    /** Eases off when the phone gets warm. */
    var keepCool by mutableStateOf(true)
        private set

    /** Set when a reply was cut short to let the phone cool down. */
    var stoppedForHeat by mutableStateOf(false)
        private set

    /** Shows the speed line under replies. Off unless asked for. */
    var debugMode by mutableStateOf(false)
        private set

    /** Bumped whenever a model file appears or disappears, so lists re-read the disk. */
    var storageVersion by mutableStateOf(0)
        private set

    /** The reply as it streams in, published a few times a second rather than per token. */
    var streaming by mutableStateOf("")
        private set

    /** How many old messages fell outside the context window on the last turn. */
    var dropped by mutableStateOf(0)
        private set

    /** When the current load began, so the status strip can show how long it's taking. */
    var loadStartedAt by mutableStateOf(0L)
        private set

    /** Asks which model to use when an opened chat was held with another one. */
    var pendingSwitch by mutableStateOf<ModelSwitch?>(null)
        private set

    /** The runtime conversation holding the open chat's context between turns. */
    private var session: LmConversation? = null
    private var sessionOwner: String? = null

    /** Whether the open conversation was set up to think; it can't be changed later. */
    private var sessionThinks = false

    private var job: Job? = null

    /** The model this screen asked to load, or null when nothing is loading. */
    private var loadingId by mutableStateOf<String?>(null)

    /** Whether any model is loading, for screens that must not act on models meanwhile. */
    val isLoadingModel: Boolean get() = loadingId != null

    /** Bumped per load request, so only the newest one sets the stage. */
    private var loadToken = 0

    /** Where Back from setup or settings returns to. */
    private var returnTo = Screen.List

    /** The whole reply so far, including tokens not yet published to [streaming]. */
    private var liveReply = StringBuffer()

    /**
     * A chat whose question is waiting for the model to finish loading. The chat shows
     * it as "starting" rather than leaving the question sitting there unanswered.
     */
    var askWhenLoaded by mutableStateOf<String?>(null)
        private set

    /**
     * Forgets the question waiting for the model, or only [chatId]'s when given. The
     * message stays in the chat; it just won't be asked by itself once the model loads.
     */
    private fun clearQueuedQuestion(chatId: String? = null) {
        if (chatId == null || askWhenLoaded == chatId) askWhenLoaded = null
    }

    /** The chat the running reply belongs to, which is not always the one on screen. */
    var generatingId by mutableStateOf<String?>(null)
        private set

    /**
     * The longest reply the next conversation is allowed to write. Follows the
     * Short | Long choice the user can see, not Keep cool: "Long" being cut short
     * by an unrelated heat setting read as the model giving up.
     */
    private val replyCap: Int get() = if (shortAnswers) SHORT_REPLY_TOKENS else LONG_REPLY_TOKENS

    /** Thinking counts against the limit, so it gets room of its own. */
    private fun capFor(think: Boolean): Int = replyCap + if (think) THINK_TOKENS else 0

    /** Set by Stop: a cancelled runtime conversation doesn't answer again, so rebuild it. */
    private var sessionStale = false

    /** Bumped per turn so a stopped generation's late output is ignored. */
    private var generation = 0

    val current: Conversation?
        get() = conversations.firstOrNull { it.id == currentId }

    /** The model a chat is held with: whatever it pinned, else the current choice. */
    fun modelFor(convo: Conversation?): ModelSpec =
        convo?.modelId?.let { Models.byId(it) } ?: preferred()

    /**
     * The model the engine holds, or null. Not [Models.byId]: that falls back to the
     * default, and an unknown id must not pass for a loaded model.
     */
    private fun loadedModel(): ModelSpec? =
        LocalEngine.loadedId?.let { id -> Models.ALL.firstOrNull { it.id == id } }

    /** The chosen model, or one that's actually downloaded when the choice isn't. */
    private fun preferred(): ModelSpec {
        if (store.isReady(store.spec)) return store.spec
        val installed = store.installed()
        return Models.ALL.firstOrNull { it.id in installed } ?: store.spec
    }

    // Searching reads every message of every chat, and the list asks for this on each
    // recomposition — without this, once per keystroke would become once per frame.
    val visibleConversations: List<Conversation> by derivedStateOf {
        filterConversations(conversations, query)
    }


    /** False until chat history has been read from disk; the splash screen waits for it. */
    var chatsLoaded by mutableStateOf(false)
        private set

    /** False when this launch could not read the history file, which makes saving unsafe. */
    private var historyIsSafeToOverwrite = true

    /** Saving is warned about once, not on every message. */
    private var warnedAboutSaving = false

    /**
     * Photos copied in but not yet attached to anything.
     *
     * A save that lands during the copy would see a file no message refers to and tidy
     * it away, leaving the composer showing a thumbnail for a photo that is gone.
     */
    private val photosBeingImported = mutableSetOf<String>()

    init {
        systemPrompt = store.systemPrompt
        themeMode = store.themeMode
        hapticsEnabled = store.haptics
        debugMode = store.debug
        keepCool = store.keepCool
        shortAnswers = store.shortAnswers
        Thermal.watch(app.applicationContext)
        watchHeat()
        // The model can be handed back to the system while maik is in the background.
        // The open conversation belongs to that engine, so it is let go of first; the
        // next question notices the model is away and loads it again.
        LocalEngine.onRelease = {
            session = null
            sessionOwner = null
            sessionStale = true
        }

        // A crash in the middle of a drafter attempt turns the drafter off for that model.
        store.blameCrashedSpeculativeAttempt()
        // The process died during the last load. The GPU is the prime suspect: it can
        // crash natively, and no error handling sees that.
        val crashedOnGpu = store.lastLoadCrashed() && store.lastCrashWasGpu()
        val crashedOnCpu = store.lastLoadCrashed() && !store.lastCrashWasGpu()
        if (store.lastLoadCrashed()) store.clearCrashMarker()
        if (crashedOnGpu) {
            store.setUseGpu(false)
            toast(R.string.chat_gpu_crashed)
        }
        useGpu = store.useGpu

        val warm = loadedModel()
        val downloadingId = DownloadBus.modelId.value
        when {
            // The model is still loaded from before this screen was recreated.
            warm != null -> {
                target = warm
                backend = LocalEngine.backend
                stage = Stage.Ready
            }

            DownloadBus.running.value && downloadingId != null -> {
                target = Models.byId(downloadingId)
                val progress = DownloadBus.progress.value
                stage = Stage.Downloading(progress?.bytes ?: 0, progress?.total ?: target.approxBytes)
            }

            // The phone closed maik while loading this model last time. Loading it again on
            // its own would likely do the same, so ask first.
            crashedOnCpu && store.isReady(preferred()) -> {
                target = preferred()
                stage = Stage.Broken(text(R.string.model_crashed_last_time, preferred().label), "", Fix.RETRY_LOAD)
            }

            store.isReady(preferred()) -> loadEngine(preferred())

            else -> {
                target = store.spec
                stage = Stage.NeedsModel
            }
        }
        watchDownloads()
        // Models dropped from the catalogue would otherwise sit on the phone forever.
        LocalEngine.scope.launch(Dispatchers.IO) { store.removeRetired() }

        // History is parsed off the main thread; a long one would otherwise stall launch.
        viewModelScope.launch {
            val saved = withContext(Dispatchers.IO) { chats.load() }
            historyIsSafeToOverwrite = saved.trustworthy
            // Anything started in the moment before loading finished stays on top.
            val startedMeanwhile = conversations.map { it.id }.toSet()
            conversations.addAll(saved.conversations.filterNot { it.id in startedMeanwhile })
            // First launch, with nothing downloaded yet: start where the app can be set up.
            if (screen == Screen.List && stage is Stage.NeedsModel &&
                store.installed().isEmpty() && conversations.isEmpty()
            ) {
                screen = Screen.Setup
            }
            chatsLoaded = true
            if (startedMeanwhile.isNotEmpty()) persist()
        }
    }

    /* ---------- navigation ---------- */

    fun openList() {
        dropIfEmpty(currentId)
        screen = Screen.List
        currentId = null
    }

    /**
     * A chat opened and left without a word in it is not a conversation. Without this,
     * every "New chat" tapped and backed out of left a blank row in the list for good.
     */
    private fun dropIfEmpty(id: String?) {
        val convo = conversations.firstOrNull { it.id == id } ?: return
        if (convo.messages.isNotEmpty() || id == generatingId || id == askWhenLoaded) return
        conversations.remove(convo)
        persist()
    }

    /** Brings the download into view, e.g. when returning from its notification. */
    fun showDownload() {
        setupOpenedFromSettings = false
        rememberReturn()
        screen = Screen.Setup
    }

    private fun rememberReturn() {
        if (screen == Screen.Chat || screen == Screen.List) {
            returnTo = if (currentId != null && screen == Screen.Chat) Screen.Chat else Screen.List
        }
    }

    /** A download screen opened from Settings goes back to Settings. */
    private var setupOpenedFromSettings = false

    /** Opens the download screen for a model, without changing what new chats use. */
    fun openDownload(model: ModelSpec) {
        setupOpenedFromSettings = screen == Screen.Settings
        if (!(stage is Stage.Downloading && target.id == model.id)) {
            target = model
            if (!store.isReady(model)) stage = Stage.NeedsModel
        }
        rememberReturn()
        screen = Screen.Setup
    }

    /** Total memory on this phone, for warning before a model that won't fit. */
    fun totalRamBytes(): Long = totalRam(getApplication())

    /**
     * The setup screen's one button. Choosing a model there is choosing it for new
     * chats too; one already on the phone opens a chat at once instead of fetching.
     */
    fun downloadModel(model: ModelSpec) {
        // A running download owns the target until it ends.
        if (stage is Stage.Downloading) return
        target = model
        if (store.isReady(model)) modelArrived(model) else startDownload()
    }

    /** The chat whose model picker asked for this download, to switch once it lands. */
    private var pinChatAfterDownload: String? = null

    /** Opens the download for a model the open chat wants to switch to. */
    fun downloadForCurrentChat(model: ModelSpec) {
        pinChatAfterDownload = currentId
        openDownload(model)
    }

    /**
     * A model is on the phone and the download screen is done with it. Go back to
     * wherever the download was started from: a first run lands in a new chat; a
     * download started from a chat returns to that chat (switching it, if its picker
     * asked); one started from Settings returns to Settings. Only the first run makes
     * it the model for new chats — elsewhere that is the user's choice, not a side
     * effect of a download.
     */
    private fun modelArrived(model: ModelSpec) {
        val pin = pinChatAfterDownload
        pinChatAfterDownload = null
        when {
            setupOpenedFromSettings -> {
                setupOpenedFromSettings = false
                screen = Screen.Settings
            }

            returnTo == Screen.Chat && current != null -> {
                screen = Screen.Chat
                if (pin != null && pin == currentId) setModelForCurrentChat(model)
                else ensureEngineFor(modelFor(current))
            }

            else -> startChatWith(model)
        }
    }

    /** A new chat with this model, which loads while the chat opens. */
    private fun startChatWith(model: ModelSpec) {
        store.select(model)
        newChat()
    }

    fun openSettings() {
        rememberReturn()
        instructionsOpen = false
        screen = Screen.Settings
    }

    fun openInstructions() {
        instructionsOpen = true
    }

    fun closeInstructions() {
        instructionsOpen = false
    }

    /**
     * The screen [back] would land on, or null when it would stay on this one (closing
     * a dialog or Instructions). The back gesture uses it to show that screen underneath
     * while the finger is still down; it must agree with [back].
     */
    fun backDestination(): Screen? = when {
        pendingSwitch != null -> null
        screen == Screen.List -> null
        screen == Screen.Settings && instructionsOpen -> null
        screen == Screen.Setup && setupOpenedFromSettings -> Screen.Settings
        else -> backTarget(screen, returnTo, currentId)
    }

    /** One step back. Instructions returns to the settings scroll first. */
    fun back() {
        when {
            pendingSwitch != null -> pendingSwitch = null
            screen == Screen.Settings && instructionsOpen -> instructionsOpen = false

            screen == Screen.Setup && setupOpenedFromSettings -> {
                setupOpenedFromSettings = false
                screen = Screen.Settings
            }

            else -> when (backTarget(screen, returnTo, currentId)) {
                Screen.Chat -> {
                    screen = Screen.Chat
                    // Settings may have shown another model's download state; the chat
                    // must report its own model, not that one.
                    if (stage !is Stage.Downloading) ensureEngineFor(modelFor(current))
                }
                else -> openList()
            }
        }
    }

    fun open(id: String) {
        // Leaving a chat cancels its waiting question, as it stops a running reply:
        // otherwise the answer would stream into whichever chat is open by then.
        if (askWhenLoaded != id) clearQueuedQuestion()
        if (id != currentId) dropIfEmpty(currentId)
        stoppedForHeat = false
        if (busy && id != generatingId) stop()
        val convo = conversations.firstOrNull { it.id == id } ?: return
        currentId = id
        dropped = 0
        screen = Screen.Chat

        val wanted = modelFor(convo)
        val loaded = loadedModel()

        // Mid-load, don't claim the old engine is ready; just follow the chat's model.
        if (loadingId != null) {
            ensureEngineFor(wanted)
            return
        }
        // A chat held with a different model than the loaded one: ask, don't guess.
        if (convo.messages.isNotEmpty() && loaded != null && loaded.id != wanted.id) {
            target = loaded
            backend = LocalEngine.backend
            stage = Stage.Ready
            pendingSwitch = ModelSwitch(id, wanted, loaded)
            return
        }
        ensureEngineFor(wanted)
    }

    /** Closing the question without answering it leaves the chat exactly as it was. */
    fun dismissSwitch() {
        pendingSwitch = null
    }

    /** Answers [pendingSwitch]: load the chat's own model, or carry on with the loaded one. */
    fun resolveSwitch(useChatModel: Boolean) {
        val choice = pendingSwitch ?: return
        pendingSwitch = null
        if (useChatModel) {
            ensureEngineFor(choice.chatModel)
        } else {
            replace(choice.chatId) { it.copy(modelId = choice.loaded.id) }
            persist()
        }
    }

    fun newChat() {
        // Already in an empty chat: that is the new chat.
        if (screen == Screen.Chat && current?.messages?.isEmpty() == true) return
        clearQueuedQuestion()
        dropIfEmpty(currentId)
        stoppedForHeat = false
        if (busy) stop()
        val model = preferred()
        val fresh = Conversation(id = UUID.randomUUID().toString(), title = text(R.string.chat_new_chat_title), modelId = model.id)
        conversations.add(0, fresh)
        currentId = fresh.id
        dropped = 0
        query = ""
        screen = Screen.Chat
        ensureEngineFor(model)
    }

    fun delete(id: String) {
        if (currentId == id) {
            if (busy) stop()
            currentId = null
            screen = Screen.List
        }
        if (sessionOwner == id) viewModelScope.launch { endSession() }
        conversations.removeAll { it.id == id }
        persist()
    }

    /** Pins or unpins a chat, so it stays at the top of the list. */
    fun togglePin(id: String) {
        replace(id) { it.copy(pinned = !it.pinned) }
        persist()
    }

    /** Removes one message from the open chat; the next turn rebuilds the context. */
    fun deleteMessage(index: Int, at: Long) {
        val convo = current ?: return
        if (busy || convo.messages.getOrNull(index)?.at != at) return
        clearQueuedQuestion(convo.id)
        // Your message and the reply it got go together; a reply with no question above it
        // would confuse both you and the model.
        val removeUpTo = if (convo.messages[index].fromUser) {
            val next = convo.messages.withIndex().drop(index + 1).firstOrNull { it.value.fromUser }?.index
            next ?: convo.messages.size
        } else {
            index + 1
        }
        replace(convo.id) { it.copy(messages = it.messages.filterIndexed { i, _ -> i !in index until removeUpTo }) }
        persist()
        viewModelScope.launch { endSession() }
    }

    /**
     * Replaces one of your messages and asks again from there. Everything after it
     * goes, because it was an answer to the old wording.
     */
    fun editAndResend(index: Int, at: Long, text: String) {
        val convo = current ?: return
        val clean = text.trim()
        if (busy || clean.isEmpty() || convo.messages.getOrNull(index)?.at != at) return
        clearQueuedQuestion(convo.id)
        if (!convo.messages[index].fromUser) return
        val kept = convo.messages.take(index) + convo.messages[index].copy(text = clean)
        replace(convo.id) {
            it.copy(
                title = if (index == 0) Conversation.titleFrom(clean) else it.title,
                messages = kept,
                updatedAt = System.currentTimeMillis()
            )
        }
        bumpToTop(convo.id)
        persist()
        generate(convo.id, freshSession = true)
    }

    /** A chat as plain text, for sharing into any other app. */
    fun chatAsText(id: String): String {
        val convo = conversations.firstOrNull { it.id == id } ?: return ""
        val you = text(R.string.export_you)
        val maik = text(R.string.export_maik)
        return buildString {
            appendLine(convo.title)
            convo.messages.filterNot { it.isError }.forEach { m ->
                appendLine()
                appendLine(if (m.fromUser) "$you:" else "$maik:")
                appendLine(m.text)
            }
        }.trim()
    }

    /** Every chat as the same JSON maik keeps on disk. */
    suspend fun backupJson(): String {
        // The list is only ever changed on the main thread, so it is copied here before
        // the encoding moves off it — reading it from IO while a reply is being
        // appended would fail the backup with an obscure error.
        val snapshot = conversations.toList()
        return withContext(Dispatchers.IO) {
            historyJson.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(Conversation.serializer()),
                snapshot
            )
        }
    }

    /**
     * Adds chats from a backup. A chat already here is kept as it is; nothing is ever
     * overwritten or deleted. Returns how many were added, or null if the file isn't one.
     */
    suspend fun restoreJson(json: String): Int? {
        // Parsing a long history is the slow half and needs no state; merging it does,
        // and stays here on the main thread where the list is read.
        val restored = withContext(Dispatchers.IO) { decodeConversations(historyJson, json) } ?: return null
        val have = conversations.map { it.id }.toSet()
        val fresh = restored.filterNot { it.id in have }
        conversations.addAll(fresh)
        val sorted = conversations.sortedByDescending { it.updatedAt }
        conversations.clear()
        conversations.addAll(sorted)
        persist()
        return fresh.size
    }

    fun rename(id: String, title: String) {
        val clean = title.trim().ifEmpty { return }
        replace(id) { it.copy(title = clean) }
        persist()
    }

    fun deleteAll() {
        if (busy) stop()
        viewModelScope.launch { endSession() }
        conversations.clear()
        currentId = null
        screen = Screen.List
        persist()
    }

    /* ---------- settings ---------- */

    fun updateThemeMode(mode: ThemeMode) {
        store.setThemeMode(mode)
        themeMode = mode
    }

    fun updateHaptics(enabled: Boolean) {
        store.setHaptics(enabled)
        hapticsEnabled = enabled
    }

    fun updateKeepCool(enabled: Boolean) {
        store.setKeepCool(enabled)
        keepCool = enabled
        // The thread count is fixed when the engine is built, so it is rebuilt. A
        // reply being written is not stopped for it: the reload waits for the reply
        // to finish and drops the old conversation itself.
        rebuildEngine()
    }

    fun updateDebug(enabled: Boolean) {
        store.setDebug(enabled)
        debugMode = enabled
    }

    fun updateUseGpu(enabled: Boolean) {
        store.setUseGpu(enabled)
        useGpu = enabled
        // The engine is rebuilt on the new backend; the loader drops the old one first.
        rebuildEngine()
    }

    /**
     * Reloads the target with the current engine settings, when one is loaded, loading
     * or failed. Nothing is loaded for a model still downloading or not on the phone.
     */
    private fun rebuildEngine() {
        if (store.isReady(target) && (stage is Stage.Ready || stage is Stage.Broken || stage is Stage.Loading)) {
            loadEngine(target, force = true)
        }
    }

    fun updateSystemPrompt(text: String) {
        store.setSystemPrompt(text)
        systemPrompt = store.systemPrompt
        // The instruction is fixed when a conversation starts; start a new one next turn.
        viewModelScope.launch { endSession() }
    }

    /* ---------- model ---------- */

    /** Picks the model new chats use, and goes straight to the download if it's missing. */
    fun selectModel(next: ModelSpec) {
        store.select(next)
        target = next
        if (store.isReady(next)) {
            // "For new chats" means exactly that: loading it now would push out the
            // model the open chat uses, and the next message would load that one back
            // — two multi-gigabyte loads for nothing. Load only when it is needed here.
            if (modelFor(current).id == next.id) ensureEngineFor(next)
            if (screen == Screen.Setup) screen = Screen.List
        } else {
            stage = Stage.NeedsModel
            screen = Screen.Setup
        }
    }

    /** Pins the open chat to a model, loading it if needed. */
    fun setModelForCurrentChat(next: ModelSpec) {
        val convo = current ?: return
        replace(convo.id) { it.copy(modelId = next.id) }
        persist()
        ensureEngineFor(next)
    }

    private fun ensureEngineFor(wanted: ModelSpec) {
        target = wanted
        when {
            LocalEngine.loadedId == wanted.id && loadingId == null &&
                LocalEngine.builtWith(useGpu, keepCool) -> {
                backend = LocalEngine.backend
                stage = Stage.Ready
            }

            loadingId == wanted.id -> stage = Stage.Loading
            !store.isReady(wanted) -> stage = Stage.NeedsModel
            else -> loadEngine(wanted)
        }
    }

    /** True when the active connection would bill you for the download. */
    fun onMeteredNetwork(): Boolean {
        val cm = getApplication<Application>()
            .getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }

    fun startDownload() {
        if (stage is Stage.Downloading) return
        // Already here: load it rather than fetch gigabytes again.
        if (store.isReady(target)) {
            ensureEngineFor(target)
            return
        }
        val other = DownloadBus.modelId.value
        if (DownloadBus.running.value && other != null && other != target.id) {
            stage = Stage.Broken(
                text(R.string.model_still_downloading, Models.byId(other).label),
                "",
                Fix.RESUME_DOWNLOAD
            )
            return
        }
        stage = Stage.Downloading(store.partialBytes(target), target.approxBytes)
        // A foreground service, so it keeps going when the screen locks.
        DownloadService.start(getApplication(), target.id)
    }

    fun cancelDownload() {
        getApplication<Application>().startService(
            Intent(getApplication(), DownloadService::class.java)
                .setAction(DownloadService.ACTION_CANCEL)
        )
        stage = Stage.NeedsModel
    }

    /**
     * Watches the phone's own thermal reading. A phone that is throttling is already
     * uncomfortable to hold, and a long reply is the one thing maik can give back.
     */
    private fun watchHeat() {
        viewModelScope.launch {
            Thermal.status.collect { status ->
                if (keepCool && Thermal.isHot(status) && busy) {
                    stoppedForHeat = true
                    stop()
                }
            }
        }
    }

    fun dismissHeatNotice() {
        stoppedForHeat = false
    }

    private fun watchDownloads() {
        viewModelScope.launch {
            DownloadBus.progress.collect { progress ->
                if (progress != null && DownloadBus.running.value && DownloadBus.modelId.value == target.id) {
                    stage = Stage.Downloading(progress.bytes, progress.total, progress.verifying)
                }
            }
        }
        viewModelScope.launch {
            DownloadBus.events.collect { event ->
                // Once per finished download; the effects below never bump it again.
                if (event is Download.Done) storageVersion++
                // Only the model this screen is waiting for; an event for another
                // model must never knock over a chat that's using this one.
                val (next, effect) = reduceDownload(stage, target.id, event, screen == Screen.Setup)
                stage = next
                when (effect) {
                    Effect.None -> Unit
                    // Finished on the download screen: straight on to where the
                    // download was started from; see modelArrived.
                    Effect.OpenChat -> modelArrived(target)

                    // A download finishing in the background is only loaded if the open chat
                    // is waiting for it; otherwise it would evict the model in use.
                    Effect.LoadTarget ->
                        if (modelFor(current).id == target.id) ensureEngineFor(target)
                }
            }
        }
    }

    fun retry() {
        when (val broken = stage) {
            is Stage.Broken -> when (broken.fix) {
                Fix.RETRY_LOAD -> loadEngine(target)
                Fix.RESUME_DOWNLOAD -> startDownload()
                Fix.REDOWNLOAD -> {
                    viewModelScope.launch {
                        withContext(Dispatchers.IO) { store.delete(target) }
                        storageVersion++
                        startDownload()
                    }
                }
            }

            else -> if (store.isReady(target)) loadEngine(target) else stage = Stage.NeedsModel
        }
    }

    /** Deletes a model's file, unloading it first if it is the one in use. */
    fun deleteModel(s: ModelSpec) {
        // Never while any load runs: closing engines underneath it would break it.
        if (loadingId != null) return
        viewModelScope.launch {
            if (LocalEngine.loadedId == s.id) {
                endSession()
                LocalEngine.unload(s.id)
                backend = Backend.NONE
            }
            val freed = withContext(Dispatchers.IO) {
                val before = store.bytesFor(s)
                store.delete(s)
                before
            }
            storageVersion++
            // Deleting gigabytes deserves a word back, not silence.
            toast(R.string.settings_model_deleted, s.label, sizeText(freed))
            if (s.id == target.id) stage = Stage.NeedsModel
        }
    }

    private fun loadEngine(model: ModelSpec, force: Boolean = false) {
        if (!force && loadingId == model.id) return
        val token = ++loadToken
        loadingId = model.id
        target = model
        loadStartedAt = SystemClock.elapsedRealtime()
        stage = Stage.Loading
        val previous = job
        viewModelScope.launch {
            val result = runCatching {
                previous?.join()
                // The conversation belongs to the engine being replaced.
                dropSession()
                LocalEngine.load(store, model, useGpu, keepCool)
            }
            // A newer request replaced this one; that load will set the stage.
            if (token != loadToken) return@launch
            loadingId = null
            result
                .onSuccess {
                    backend = it
                    stage = Stage.Ready
                    // A question that arrived while the model was away is asked now.
                    askWhenLoaded?.let { queued ->
                        clearQueuedQuestion()
                        generate(queued, freshSession = true)
                    }
                }
                .onFailure { e ->
                    if (e is CancellationException) return@onFailure
                    // The queued question stays in the chat; the strip offers Try again.
                    clearQueuedQuestion()
                    backend = Backend.NONE
                    stage = brokenFor(model, e)
                }
        }
    }

    /** Only a file that fails its check is a bad download; everything else is not. */
    private suspend fun brokenFor(model: ModelSpec, e: Throwable): Stage.Broken {
        val detail = e.message ?: e::class.java.simpleName
        val damaged = withContext(Dispatchers.IO) { store.check(model) } != null
        return when {
            damaged -> Stage.Broken(
                text(R.string.model_file_damaged, model.label),
                detail,
                Fix.REDOWNLOAD
            )

            e is OutOfMemoryError || detail.contains("memory", ignoreCase = true) -> Stage.Broken(
                text(R.string.model_not_enough_memory, model.label),
                detail,
                Fix.RETRY_LOAD
            )

            else -> Stage.Broken(text(R.string.model_could_not_be_loaded, model.label), detail, Fix.RETRY_LOAD)
        }
    }

    /* ---------- generation ---------- */

    /**
     * Sends a message. [withPhoto] is false for "Continue", which is about the last
     * answer: a photo attached for the next question must wait for that question,
     * not ride along with "Please continue".
     */
    fun send(text: String, withPhoto: Boolean = true) {
        val photo = pendingPhoto.takeIf { withPhoto }
        val prompt = text.trim().ifEmpty { if (photo != null) text(R.string.photo_default_question) else "" }
        val convo = current ?: return
        // One question at a time, including one still waiting for the model.
        if (prompt.isEmpty() || busy || askWhenLoaded != null) return
        if (photo != null) pendingPhoto = null
        // Like the photo, Think waits for the next real question.
        val thinking = think && withPhoto
        if (withPhoto) think = false

        val isFirst = convo.messages.isEmpty()
        replace(convo.id) {
            it.copy(
                title = if (isFirst) Conversation.titleFrom(prompt) else it.title,
                modelId = it.modelId ?: target.id,
                messages = it.messages + Message(prompt, fromUser = true, imagePath = photo, think = thinking),
                updatedAt = System.currentTimeMillis()
            )
        }
        bumpToTop(convo.id)
        persist()
        generate(convo.id, freshSession = false)
    }

    /** Answers the last message when it was never answered, e.g. after Android closed maik. */
    fun answerLast() {
        val convo = current ?: return
        if (busy || convo.messages.lastOrNull()?.fromUser != true) return
        generate(convo.id, freshSession = true)
    }

    /** Asks the model to carry on from a reply that hit the length limit. */
    fun continueReply() {
        send(text(R.string.chat_continue_prompt), withPhoto = false)
    }

    /** Drops the last reply and asks again from the same point. */
    fun regenerate() {
        val convo = current ?: return
        if (busy) return
        val trimmed = convo.messages.dropLastWhile { !it.fromUser }
        if (trimmed.isEmpty()) return
        replace(convo.id) { it.copy(messages = trimmed) }
        persist()
        // The live conversation still holds the answer being thrown away.
        generate(convo.id, freshSession = true)
    }

    private fun generate(conversationId: String, freshSession: Boolean) {
        val convo = conversations.firstOrNull { it.id == conversationId } ?: return
        // There must be a question to answer. A queued one can be deleted before the
        // model is ready, and the last message would then be a reply — or nothing.
        if (convo.messages.lastOrNull()?.fromUser != true) return
        val model = modelFor(convo)
        // The engine is handed back when the phone is short of memory, so "ready" and
        // "loaded" can disagree by the time the next question arrives. Load it again
        // and ask once it is back, rather than showing an error for something the user
        // did not do.
        if (stage is Stage.Ready && LocalEngine.loadedId != model.id && store.isReady(model)) {
            askWhenLoaded = conversationId
            loadEngine(model, force = true)
            return
        }
        // Sent while the model was still starting: keep the question and ask it the
        // moment the model is ready, instead of a grey Send button that does nothing.
        if (stage is Stage.Loading && loadingId == model.id) {
            askWhenLoaded = conversationId
            return
        }
        if (stage !is Stage.Ready || LocalEngine.loadedId != model.id) {
            finish(conversationId, text(R.string.model_not_loaded_yet, model.label), isError = true)
            return
        }
        // Status only changes on a transition, so a phone that is already throttling
        // would never trigger the stop. Check before adding more heat.
        if (keepCool && Thermal.isHot()) {
            finish(conversationId, text(R.string.chat_too_hot_to_start), isError = true)
            return
        }

        markBusy(true)
        streaming = ""
        stoppedForHeat = false
        generatingId = conversationId
        val turn = ++generation
        val prompt = convo.messages.last().text
        val previous = job

        // A fresh buffer per turn: a stopped reply still winding down can only ever
        // append to its own.
        val reply = StringBuffer()
        liveReply = reply
        job = viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            var firstTokenAt = 0L
            var chunks = 0
            var lastPublish = 0L
            try {
                // A stopped reply may still be winding down in the runtime.
                previous?.join()
                if (freshSession || sessionStale) {
                    sessionStale = false
                    dropSession()
                }
                val conversation = sessionFor(convo, model)
                // Stopped before the conversation existed: don't start a hidden reply.
                if (turn != generation) return@launch

                // Not cancellable: the native call must wind down before anything can
                // close the conversation. stop() ends it early through cancelProcess().
                withContext(Dispatchers.Default + NonCancellable) {
                    val image = convo.messages.last().imagePath?.takeIf { model.vision && java.io.File(it).exists() }
                    val input = if (image != null) {
                        Contents.of(Content.ImageFile(image), Content.Text(prompt))
                    } else {
                        Contents.of(prompt)
                    }
                    conversation.sendMessageAsync(input).collect { chunk ->
                        val piece = textOf(chunk)
                        if (piece.isEmpty()) return@collect
                        val now = SystemClock.elapsedRealtime()
                        if (firstTokenAt == 0L) firstTokenAt = now
                        chunks++
                        if (turn != generation) return@collect
                        reply.append(piece)
                        // Publishing per token re-lays-out the whole reply dozens of
                        // times a second. A few times a second reads the same.
                        if (now - lastPublish >= PUBLISH_EVERY_MS) {
                            lastPublish = now
                            val snapshot = reply.toString()
                            withContext(Dispatchers.Main) {
                                if (turn == generation) streaming = snapshot
                            }
                        }
                    }
                }

                if (turn == generation) {
                    finish(
                        conversationId,
                        reply.toString().trim().ifEmpty { "…" },
                        isError = false,
                        stats = statsFor(conversation, started, firstTokenAt, chunks),
                        truncated = hitReplyCap(tokensWritten(conversation, chunks), capFor(convo.messages.last().think))
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (turn == generation) {
                    dropSession()
                    android.util.Log.w("maik", "Reply failed", e)
                    finish(conversationId, text(R.string.chat_reply_failed), isError = true)
                }
            }
        }
    }

    /**
     * Stops the reply where it is and keeps what was already written. The runtime won't
     * answer again on a cancelled conversation, so the next turn rebuilds it from the chat.
     */
    fun stop() {
        // A question still waiting for the model is cancelled like a running reply.
        clearQueuedQuestion()
        if (!busy) return
        val conversationId = generatingId ?: currentId ?: return
        val partial = liveReply.toString()
        generatingId = null
        generation++
        runCatching { session?.cancelProcess() }
        sessionStale = true
        val running = job
        job?.cancel()
        streaming = ""
        markBusy(false)
        // A cancelled conversation is never answered on again, and its memory of the
        // chat is held in the engine until it is closed. Let go of it now rather than
        // at the next question, which may never come — but only once the runtime has
        // actually stopped: the decode runs non-cancellably, and closing underneath it
        // frees memory still in use. It is detached first, so a question asked before
        // the decode winds down builds a fresh conversation instead of having this one
        // closed underneath it.
        val cancelled = session
        session = null
        sessionOwner = null
        if (cancelled != null) {
            viewModelScope.launch {
                running?.join()
                LocalEngine.closeConversation(cancelled)
            }
        }
        keepPartialReply(conversationId, partial)
    }

    /** Keeps what a cut-off reply had written, marked as stopped. Nothing written, nothing kept. */
    private fun keepPartialReply(conversationId: String, partial: String) {
        val kept = partial.trim()
        if (kept.isEmpty()) return
        appendReply(conversationId, Message(kept, fromUser = false, stopped = true))
        persist()
    }

    /** Adds a reply to a chat and marks the chat as just used. */
    private fun appendReply(conversationId: String, reply: Message) {
        replace(conversationId) {
            it.copy(messages = it.messages + reply, updatedAt = System.currentTimeMillis())
        }
    }

    /**
     * One runtime conversation for the open chat, reused across turns so the model
     * keeps its context instead of re-reading the chat. It is rebuilt only for a
     * different chat, or once this one is close to filling the window.
     */
    private suspend fun sessionFor(convo: Conversation, model: ModelSpec): LmConversation {
        val thinks = convo.messages.last().think
        session?.let { existing ->
            if (sessionOwner == convo.id && sessionThinks == thinks &&
                !overflowed(existing, model)
            ) return existing
        }
        dropSession()

        // Answer length is a standing instruction, not part of your message: a small
        // model reads an added line as something to comment on. The language
        // line is kept apart from the editable instructions so your own cannot lose
        // it: asked in Armenian or Spanish, a small model otherwise drifts back to
        // English. No date: given one, it reads every "Dec 2" as this year's.
        val instructions = systemPrompt + "\n\n" +
            text(if (shortAnswers) R.string.style_short_instruction else R.string.style_detailed_instruction) +
            " " + text(R.string.style_language_instruction)

        val history = convo.messages.dropLast(1).filterNot { it.isError }
        val recent = ContextBudget.recentTurns(history, model.contextTokens, instructions)
        dropped = history.size - recent.size

        val fresh = withContext(NonCancellable) {
            LocalEngine.conversation(
            ConversationConfig(
                systemInstruction = Contents.of(instructions),
                initialMessages = recent.map {
                    if (it.fromUser) LmMessage.user(it.text) else LmMessage.model(it.text)
                },
                // Writing a word costs far more energy than reading one, so the
                // cheapest answer is a shorter one. Long enough for a few paragraphs,
                // short enough that a looping model gives up rather than cooking.
                maxOutputToken = capFor(thinks),
                // Each model has its own sampling — see Sampling.
                // The seed changes each turn, so Retry really differs.
                samplerConfig = SamplerConfig(
                    topK = model.sampling.topK,
                    topP = model.sampling.topP,
                    temperature = model.sampling.temperature,
                    seed = (System.nanoTime() and 0x7fffffff).toInt()
                ),
                // Capped, so a hard question costs a wait rather than a hot phone. What
                // it thinks arrives on a separate channel and is never shown.
                thinkingConfig = if (thinks) ThinkingConfig(true, THINK_TOKENS) else ThinkingConfig(false)
            )
        )
        }
        session = fresh
        sessionOwner = convo.id
        sessionThinks = thinks
        return fresh
    }

    /** Stops any reply, waits for the runtime to let go, then closes the conversation. */
    private suspend fun endSession() {
        if (busy) stop()
        job?.join()
        dropSession()
    }

    /** Closes the open conversation. Its fields are cleared before any suspension. */
    private suspend fun dropSession() {
        val old = session ?: return
        session = null
        sessionOwner = null
        LocalEngine.closeConversation(old)
    }

    /** True once the conversation is close to filling its model's window. */
    private fun overflowed(existing: LmConversation, model: ModelSpec): Boolean =
        ContextBudget.isFull(runCatching { existing.getTokenCount() }.getOrDefault(0), model.contextTokens)

    private fun textOf(message: LmMessage): String =
        message.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }

    /**
     * How many tokens the last reply used, as the runtime counted them. Counting the
     * pieces the stream delivers is only a fallback: with the drafter on, one piece
     * can carry several accepted tokens, and a reply that hit the cap would not show
     * Continue.
     */
    @OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
    private fun tokensWritten(conversation: LmConversation, chunks: Int): Int =
        runCatching { conversation.getBenchmarkInfo().lastDecodeTokenCount }
            .getOrNull()?.takeIf { it > 0 } ?: chunks

    /** "0.4s to first word · 38 tok/s · GPU", preferring the runtime's own measurements. */
    @OptIn(com.google.ai.edge.litertlm.ExperimentalApi::class)
    private fun statsFor(conversation: LmConversation, started: Long, firstTokenAt: Long, chunks: Int): String {
        val ended = SystemClock.elapsedRealtime()
        val info = runCatching { conversation.getBenchmarkInfo() }.getOrNull()
        val ttft = info?.timeToFirstTokenInSecond?.takeIf { it > 0 }
            ?: if (firstTokenAt > 0) (firstTokenAt - started) / 1000.0 else 0.0
        val rate = info?.lastDecodeTokensPerSecond?.takeIf { it > 0 }
            ?: if (firstTokenAt in 1 until ended) chunks * 1000.0 / (ended - firstTokenAt) else 0.0
        return text(
            R.string.chat_speed_line, ttft, rate,
            text(if (backend == Backend.GPU) R.string.settings_gpu else R.string.settings_cpu)
        ) + (if (backend == Backend.GPU) "" else " ×${Thermal.threadsFor(keepCool)}") +
            (if (LocalEngine.speculative) " · drafter" else "")
    }

    private fun finish(
        conversationId: String,
        text: String,
        isError: Boolean,
        stats: String? = null,
        truncated: Boolean = false
    ) {
        streaming = ""
        markBusy(false)
        generatingId = null
        appendReply(
            conversationId,
            Message(text, fromUser = false, isError = isError, stats = stats, truncated = truncated)
        )
        persist()
    }

    /* ---------- plumbing ---------- */

    /** A translated string. The view model has no composable scope, so it asks Android. */
    private fun text(id: Int, vararg args: Any): String =
        getApplication<Application>().getString(id, *args)

    /** "2.6 GB", in the phone's own units and number format. */
    private fun sizeText(bytes: Long): String = android.text.format.Formatter.formatShortFileSize(getApplication(), bytes)

    /** Bytes already fetched of an unfinished download of [model]. */
    fun partialBytes(model: ModelSpec): Long = store.partialBytes(model)

    /** Discards an unfinished download, freeing its space. */
    fun removePartialDownload(model: ModelSpec) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { store.removePartial(model) }
            storageVersion++
        }
    }

    private inline fun replace(id: String, transform: (Conversation) -> Conversation) {
        val index = conversations.indexOfFirst { it.id == id }
        if (index >= 0) conversations[index] = transform(conversations[index])
    }

    private fun bumpToTop(id: String) {
        val index = conversations.indexOfFirst { it.id == id }
        if (index > 0) conversations.add(0, conversations.removeAt(index))
    }

    /** Says something short, from wherever in the view model noticed it. */
    private fun toast(resId: Int, vararg args: Any) {
        android.widget.Toast
            .makeText(getApplication(), text(resId, *args), android.widget.Toast.LENGTH_LONG)
            .show()
    }

    /** Saves off the main thread, in order, and outlives this screen. */
    private fun persist() {
        // Saving before history has loaded would replace it with whatever is in memory.
        if (!chatsLoaded) return
        // The history file is there but could not be read this launch. The chats in
        // memory are only the ones started since; writing them would delete the rest.
        // Nothing is saved until maik is restarted, and that must be said out loud.
        if (!historyIsSafeToOverwrite) {
            if (!warnedAboutSaving) {
                warnedAboutSaving = true
                toast(R.string.chat_history_unreadable)
            }
            return
        }
        val snapshot = conversations.toList()
        val kept = snapshot.flatMap { c -> c.messages.mapNotNull { it.imagePath } }.toSet() +
            listOfNotNull(pendingPhoto) + photosBeingImported
        LocalEngine.scope.launch(Dispatchers.IO) { photos.keepOnly(kept) }
        LocalEngine.scope.launch(LocalEngine.saves) {
            val written = chats.save(snapshot)
            // A phone with no room left is the usual reason. Saying nothing would let
            // someone keep chatting for an hour and lose all of it at the next launch.
            if (!written && !warnedAboutSaving) {
                warnedAboutSaving = true
                withContext(Dispatchers.Main) { toast(R.string.chat_could_not_save) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        val wasBusy = busy
        // This screen is gone but the process is not: leaving the running flag set
        // would tell the engine a reply is in progress forever, and it would never be
        // handed back under memory pressure.
        markBusy(false)
        // Whatever was written so far is kept, exactly as if Stop had been tapped.
        val owner = generatingId
        if (wasBusy && owner != null) keepPartialReply(owner, liveReply.toString())
        // The engine stays loaded for the next screen. Only the conversation goes.
        val old = session ?: return
        session = null
        sessionOwner = null
        val running = job
        if (wasBusy) runCatching { old.cancelProcess() }
        LocalEngine.scope.launch {
            // Closing while the runtime still decodes would free memory it's using.
            running?.join()
            LocalEngine.closeConversation(old)
        }
    }

    companion object {
        /**
         * How often the visible reply catches up with what has been written. Every
         * publish re-lays out the reply and re-styles its markdown; at 60 ms that was
         * sixteen times a second for words nobody reads that fast. Six times a second
         * still reads as streaming.
         */
        private const val PUBLISH_EVERY_MS = 160L

        /**
         * Room to finish the thought. Much less and answers are cut off
         * mid-explanation, so the model reads as stupid when it was simply
         * interrupted. A reply that ends on its own costs less than one the user has
         * to ask for twice.
         */
        private const val SHORT_REPLY_TOKENS = 768

        private const val LONG_REPLY_TOKENS = 1536

        /** The most it may think before answering: about a minute on a phone. */
        private const val THINK_TOKENS = 400

        /** Pieces arrive a token or two at a time; this close to the cap, it was the cap. */
        private const val TRUNCATION_SLACK = 4

        /** Whether a reply of [tokens] stopped at [cap] rather than ending on its own, so Continue is offered. */
        internal fun hitReplyCap(tokens: Int, cap: Int): Boolean = tokens >= cap - TRUNCATION_SLACK
    }
}
