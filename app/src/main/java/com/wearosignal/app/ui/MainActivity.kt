package com.wearosignal.app.ui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.input.RemoteInputIntentHelper
import com.wearosignal.app.AppDeps
import com.wearosignal.app.R
import com.wearosignal.app.link.LinkingViewModel
import com.wearosignal.app.messages.ConversationRow
import com.wearosignal.app.messages.MessageRow
import com.wearosignal.app.messages.MessageSender
import com.wearosignal.app.poll.MaintenanceWorker
import com.wearosignal.app.poll.PollScheduler
import com.wearosignal.app.poll.Poller
import com.wearosignal.app.tile.Glanceables
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

  private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    setContent {
      WearOSignalTheme {
        WearSignalNavHost()
      }
    }
  }
}

@Composable
fun WearSignalNavHost() {
  val navController: NavHostController = rememberSwipeDismissableNavController()
  val startDestination = if (AppDeps.account.isLinked) "conversations" else "pairing"
  val scope = rememberCoroutineScope()

  // Selected conversation is held here instead of a route argument: peers are
  // base64 group ids ('/', '=') that don't survive route parsing.
  var openConversation by remember { mutableStateOf<ConversationRow?>(null) }
  var polling by remember { mutableStateOf(false) }
  var pollCount by remember { mutableIntStateOf(0) } // bumped after each poll so screens reload
  var pollStatus by remember { mutableStateOf<String?>(null) } // error text when the last poll failed
  var lastAutoPollAt by remember { mutableLongStateOf(0L) }
  val pollProgress by Poller.progress.collectAsState()

  fun pollNow() {
    if (polling) return
    polling = true
    lastAutoPollAt = System.currentTimeMillis()
    scope.launch {
      // Silent: the user is looking at the app, so notifying for what they're reading is noise.
      val result = withContext(Dispatchers.IO) { Poller.poll(silent = true) }
      polling = false
      pollCount++
      pollStatus = when (result) {
        is Poller.Result.Failure -> result.message
        is Poller.Result.Success -> null
      }
    }
  }

  // Auto-purge expired messages and auto-sync whenever the user opens or resumes the app.
  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME && AppDeps.account.isLinked) {
        scope.launch {
          val purged = withContext(Dispatchers.IO) { AppDeps.messages.purgeExpired() }
          if (purged > 0) pollCount++
        }
        val now = System.currentTimeMillis()
        if (!polling && now - lastAutoPollAt >= 5_000L) {
          pollNow()
        }
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  SwipeDismissableNavHost(navController = navController, startDestination = startDestination) {
    composable("pairing") {
      val viewModel: LinkingViewModel = viewModel()
      val context = androidx.compose.ui.platform.LocalContext.current
      PairingScreen(viewModel = viewModel) {
        PollScheduler.scheduleNext(context)
        MaintenanceWorker.ensureScheduled(context)
        navController.navigate("conversations") {
          popUpTo("pairing") { inclusive = true }
        }
      }
    }
    composable("settings") {
      StatusScreen(
        onChatsCleared = {
          openConversation = null
          pollCount++
          Glanceables.requestUpdate(AppDeps.context)
        },
        onUnlinked = {
          openConversation = null
          navController.navigate("pairing") {
            popUpTo(0) { inclusive = true }
          }
        },
        onSyncNow = {
          pollNow()
          navController.popBackStack()
        }
      )
    }
    composable("conversations") {
      var limit by remember { mutableIntStateOf(10) }
      var conversations by remember { mutableStateOf(listOf<ConversationRow>()) }
      var pinnedPeers by remember { mutableStateOf(AppDeps.account.pinnedPeers) }
      // Auto-sync silently once when opening the home screen so active chats stay fresh.
      LaunchedEffect(Unit) {
        if (AppDeps.account.isLinked && !polling) {
          pollNow()
        }
      }
      LaunchedEffect(pollCount, limit, pinnedPeers) {
        // Load extra rows so pinned conversations always float to the top cleanly.
        val all = withContext(Dispatchers.IO) { AppDeps.messages.conversations(limit + pinnedPeers.size + 1) }
        val pinnedSet = pinnedPeers.toSet()
        val pinnedOrdered = pinnedPeers.mapNotNull { p -> all.firstOrNull { it.peer == p } }
        val unpinned = all.filter { it.peer !in pinnedSet }
        conversations = pinnedOrdered + unpinned
      }
      ConversationsScreen(
        conversations = conversations.take(limit),
        pinnedPeers = pinnedPeers,
        hasMore = conversations.size > limit,
        polling = polling,
        pollProgress = pollProgress,
        pollStatus = pollStatus,
        onPoll = { pollNow() },
        onLoadMore = { limit += 10 },
        onOpen = { conversation ->
          openConversation = conversation
          navController.navigate("thread")
        },
        onTogglePin = { conversation ->
          val ok = AppDeps.account.togglePin(conversation.peer)
          pinnedPeers = AppDeps.account.pinnedPeers
          ok
        },
        onDeleteConversation = { conversation ->
          scope.launch {
            withContext(Dispatchers.IO) {
              MessageSender.deleteConversationSynced(conversation.peer, conversation.isGroup)
            }
            pinnedPeers = AppDeps.account.pinnedPeers
            pollCount++
            Glanceables.requestUpdate(AppDeps.context)
          }
        },
        onNewMessage = { navController.navigate("compose") },
        onOpenSettings = { navController.navigate("settings") }
      )
    }
    composable("thread") {
      val conversation = openConversation
      if (conversation == null) {
        navController.popBackStack()
        return@composable
      }
      var messages by remember { mutableStateOf(listOf<MessageRow>()) }
      var refreshKey by remember { mutableIntStateOf(0) }
      val context = LocalContext.current
      // Auto-refresh immediately on open + silently every 15s while this chat stays open on screen.
      LaunchedEffect(conversation.peer) {
        if (AppDeps.account.isLinked && !polling) {
          pollNow()
        }
        while (true) {
          kotlinx.coroutines.delay(15_000L)
          if (AppDeps.account.isLinked && !polling) {
            pollNow()
          }
        }
      }
      var recentStickers by remember {
        mutableStateOf(emptyList<com.wearosignal.app.messages.MessagesRepository.RecentSticker>())
      }
      LaunchedEffect(refreshKey, pollCount) {
        val newlySeen = withContext(Dispatchers.IO) {
          messages = AppDeps.messages.thread(conversation.peer, AppDeps.account.aci?.toString())
          recentStickers = AppDeps.messages.recentStickers(8)
          // Viewing the thread counts as reading: clear these from the tile/complication unread count.
          AppDeps.messages.markThreadSeen(conversation.peer)
        }
        if (newlySeen.isNotEmpty()) {
          Glanceables.requestUpdate(context)
          // Only an open thread counts as reading for the rest of Signal — never the
          // conversation list or the glanceables. Sync to our devices always; receipts
          // to senders per the toggle. Fire-and-forget so navigation doesn't cancel it.
          scope.launch(Dispatchers.IO) {
            MessageSender.sendReadSignals(newlySeen, AppDeps.account.sendReadReceipts)
          }
        }
      }
      var sendingVoice by remember { mutableStateOf(false) }
      var sharingLocation by remember { mutableStateOf(false) }
      var topEmojis by remember { mutableStateOf(AppDeps.account.topUsedEmojis(9)) }
      var quickReplies by remember { mutableStateOf(AppDeps.account.quickReplies) }
      val send = rememberSendLauncher(onSent = { refreshKey++ })
      val sendDirectText: (String) -> Unit = { text ->
        scope.launch {
          withContext(Dispatchers.IO) { MessageSender.send(conversation.peer, conversation.isGroup, text) }
          refreshKey++
        }
      }
      val sendEmojiAndTrack: (String) -> Unit = { emoji ->
        AppDeps.account.recordEmojiUsage(emoji)
        topEmojis = AppDeps.account.topUsedEmojis(9)
        sendDirectText(emoji)
      }
      fun fetchAndSendLocation() {
        if (sharingLocation) return
        sharingLocation = true
        scope.launch {
          val coords = withContext(Dispatchers.IO) {
            com.wearosignal.app.location.LocationHelper.fetchCurrentCoordinates(context)
          }
          if (coords != null) {
            val msg = com.wearosignal.app.location.LocationHelper.formatLocationMessage(coords.first, coords.second)
            withContext(Dispatchers.IO) { MessageSender.send(conversation.peer, conversation.isGroup, msg) }
            pollStatus = null
            refreshKey++
          } else {
            pollStatus = context.getString(R.string.thread_location_error)
          }
          sharingLocation = false
        }
      }
      val locationPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
      ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
          grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
          fetchAndSendLocation()
        } else {
          pollStatus = context.getString(R.string.thread_location_error)
        }
      }
      val shareLocationNow: () -> Unit = {
        val hasFine = androidx.core.content.ContextCompat.checkSelfPermission(
          context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val hasCoarse = androidx.core.content.ContextCompat.checkSelfPermission(
          context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hasFine || hasCoarse) {
          fetchAndSendLocation()
        } else {
          locationPermissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
          )
        }
      }
      val editQuickReply = rememberQuickReplyEditorLauncher { slotIndex, text ->
        val updated = quickReplies.toMutableList()
        if (slotIndex in updated.indices) {
          updated[slotIndex] = text
          quickReplies = updated
          AppDeps.account.quickReplies = updated
        }
      }
      fun react(message: MessageRow, emoji: String) {
        AppDeps.account.recordEmojiUsage(emoji)
        topEmojis = AppDeps.account.topUsedEmojis(9)
        scope.launch {
          withContext(Dispatchers.IO) {
            // Picking your current reaction again retracts it.
            val remove = message.reactions.any { it.mine && it.emoji == emoji }
            MessageSender.sendReaction(
              peer = conversation.peer,
              isGroup = conversation.isGroup,
              targetAuthorAci = message.senderAci,
              targetSentAt = message.sentAt,
              emoji = emoji,
              remove = remove
            )
          }
          refreshKey++
        }
      }
      val pickEmoji = rememberEmojiInputLauncher(onEmoji = ::react)
      ThreadScreen(
        peer = conversation.peer,
        title = conversation.title,
        isGroup = conversation.isGroup,
        messages = messages,
        favoriteEmojis = topEmojis,
        quickReplies = quickReplies,
        recentStickers = recentStickers,
        polling = polling,
        pollProgress = pollProgress,
        pollStatus = pollStatus,
        sendingVoice = sendingVoice,
        sharingLocation = sharingLocation,
        onPoll = { pollNow() },
        onReply = { send(conversation.peer, conversation.isGroup, conversation.title) },
        onSendEmoji = sendEmojiAndTrack,
        onSendSticker = { sticker ->
          scope.launch {
            val result = withContext(Dispatchers.IO) {
              MessageSender.sendStickerFile(
                peer = conversation.peer,
                isGroup = conversation.isGroup,
                file = java.io.File(sticker.path),
                contentType = sticker.contentType
              )
            }
            pollStatus = if (result is MessageSender.Result.Failure) result.message else null
            refreshKey++
          }
        },
        onShareLocation = shareLocationNow,
        onSendQuickReply = sendDirectText,
        onEditQuickReply = editQuickReply,
        onSendVoiceNote = { file ->
          sendingVoice = true
          scope.launch {
            val result = withContext(Dispatchers.IO) {
              try {
                MessageSender.sendVoiceNote(conversation.peer, conversation.isGroup, file)
              } finally {
                file.delete()
              }
            }
            sendingVoice = false
            pollStatus = if (result is MessageSender.Result.Failure) result.message else null
            refreshKey++
          }
        },
        onReact = ::react,
        onReactCustom = pickEmoji,
        onDeleteForMe = { message ->
          scope.launch {
            withContext(Dispatchers.IO) {
              MessageSender.deleteMessageForMe(
                peer = conversation.peer,
                isGroup = conversation.isGroup,
                authorAci = message.senderAci,
                sentAt = message.sentAt
              )
            }
            refreshKey++
            pollCount++
          }
        },
        onDeleteForEveryone = { message ->
          scope.launch {
            val result = withContext(Dispatchers.IO) {
              MessageSender.deleteMessageForEveryone(
                peer = conversation.peer,
                isGroup = conversation.isGroup,
                targetSentAt = message.sentAt
              )
            }
            pollStatus = if (result is MessageSender.Result.Failure) result.message else null
            refreshKey++
            pollCount++
          }
        },
        isPinned = conversation.peer in AppDeps.account.pinnedPeers,
        onTogglePin = { AppDeps.account.togglePin(conversation.peer) },
        onDeleteChat = {
          scope.launch {
            withContext(Dispatchers.IO) {
              MessageSender.deleteConversationSynced(conversation.peer, conversation.isGroup)
            }
            openConversation = null
            pollCount++
            Glanceables.requestUpdate(AppDeps.context)
            navController.popBackStack()
          }
        }
      )
    }
    composable("compose") {
      val send = rememberSendLauncher(onSent = { navController.popBackStack() })
      ComposeScreen(onPick = { entry -> send(entry.serviceId, false, entry.name) })
    }
  }
}

/**
 * Hosts the Wear OS native text-input (voice/keyboard/canned) and returns a callback that, given a
 * conversation peer (ServiceId or group id) and a display label, opens the input and sends the
 * typed text. Used for replies in a thread and for starting a new conversation.
 */
@Composable
fun rememberSendLauncher(onSent: () -> Unit): (peer: String, isGroup: Boolean, label: String) -> Unit {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val pending = remember { mutableStateOf<Pair<String, Boolean>?>(null) }

  val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) { result ->
    val target = pending.value
    pending.value = null
    val text = result.data
      ?.let { android.app.RemoteInput.getResultsFromIntent(it) }
      ?.getCharSequence(REPLY_INPUT_KEY)
      ?.toString()
      ?.trim()
    if (result.resultCode == android.app.Activity.RESULT_OK && target != null && !text.isNullOrEmpty()) {
      scope.launch {
        withContext(Dispatchers.IO) { MessageSender.send(target.first, target.second, text) }
        onSent()
      }
    }
  }

  return { peer, isGroup, label ->
    pending.value = peer to isGroup
    val remoteInput = android.app.RemoteInput.Builder(REPLY_INPUT_KEY)
      .setLabel(context.getString(R.string.thread_message_label, label))
      .build()
    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
    launcher.launch(intent)
  }
}

/**
 * Hosts the Wear OS native text-input for reacting with any emoji (Gboard's emoji tab, or voice).
 * Returns a callback that opens the input for a message; the first emoji typed is passed to
 * [onEmoji] with that message.
 */
@Composable
fun rememberEmojiInputLauncher(onEmoji: (MessageRow, String) -> Unit): (MessageRow) -> Unit {
  val context = LocalContext.current
  val pending = remember { mutableStateOf<MessageRow?>(null) }

  val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) { result ->
    val message = pending.value
    pending.value = null
    val text = result.data
      ?.let { android.app.RemoteInput.getResultsFromIntent(it) }
      ?.getCharSequence(REACTION_INPUT_KEY)
      ?.toString()
    val emoji = text?.let { firstEmoji(it) }
    if (result.resultCode == android.app.Activity.RESULT_OK && message != null && emoji != null) {
      onEmoji(message, emoji)
    }
  }

  return { message ->
    pending.value = message
    val remoteInput = android.app.RemoteInput.Builder(REACTION_INPUT_KEY)
      .setLabel(context.getString(R.string.thread_react_label))
      .build()
    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
    launcher.launch(intent)
  }
}

/**
 * The first grapheme cluster of [text], if it looks like an emoji. Grapheme-aware because
 * emoji are multi-code-point (skin tones, ZWJ sequences like ❤️‍🔥) — String.take(1) would
 * corrupt them. Plain text (a voice reply of "ok") is rejected rather than sent as a reaction.
 */
private fun firstEmoji(text: String): String? {
  val trimmed = text.trim()
  if (trimmed.isEmpty()) return null
  val breaker = android.icu.text.BreakIterator.getCharacterInstance()
  breaker.setText(trimmed)
  val end = breaker.next()
  if (end == android.icu.text.BreakIterator.DONE) return null
  val grapheme = trimmed.substring(0, end)
  return grapheme.takeIf { g -> g.any { it.code > 0x2000 } }
}

@Composable
fun rememberFavoriteEmojiLauncher(onPicked: (slotIndex: Int, emoji: String) -> Unit): (Int) -> Unit {
  val context = LocalContext.current
  val pendingSlot = remember { mutableStateOf<Int?>(null) }
  val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) { result ->
    val slot = pendingSlot.value
    pendingSlot.value = null
    val text = result.data
      ?.let { android.app.RemoteInput.getResultsFromIntent(it) }
      ?.getCharSequence(REACTION_INPUT_KEY)
      ?.toString()
    val emoji = text?.let { firstEmoji(it) } ?: text?.trim()?.takeIf { it.isNotEmpty() }
    if (result.resultCode == android.app.Activity.RESULT_OK && slot != null && emoji != null) {
      onPicked(slot, emoji)
    }
  }

  return { slotIndex ->
    pendingSlot.value = slotIndex
    val remoteInput = android.app.RemoteInput.Builder(REACTION_INPUT_KEY)
      .setLabel(context.getString(R.string.thread_emoji_pick_favorite))
      .build()
    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
    launcher.launch(intent)
  }
}

@Composable
fun rememberQuickReplyEditorLauncher(onEdited: (slotIndex: Int, text: String) -> Unit): (Int) -> Unit {
  val context = LocalContext.current
  val pendingSlot = remember { mutableStateOf<Int?>(null) }
  val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
    ActivityResultContracts.StartActivityForResult()
  ) { result ->
    val slot = pendingSlot.value
    pendingSlot.value = null
    val text = result.data
      ?.let { android.app.RemoteInput.getResultsFromIntent(it) }
      ?.getCharSequence(REPLY_INPUT_KEY)
      ?.toString()
      ?.trim()
    if (result.resultCode == android.app.Activity.RESULT_OK && slot != null && !text.isNullOrEmpty()) {
      onEdited(slot, text)
    }
  }

  return { slotIndex ->
    pendingSlot.value = slotIndex
    val remoteInput = android.app.RemoteInput.Builder(REPLY_INPUT_KEY)
      .setLabel(context.getString(R.string.thread_quick_edit_label))
      .build()
    val intent = RemoteInputIntentHelper.createActionRemoteInputIntent()
    RemoteInputIntentHelper.putRemoteInputsExtra(intent, listOf(remoteInput))
    launcher.launch(intent)
  }
}

private const val REPLY_INPUT_KEY = "reply_text"
private const val REACTION_INPUT_KEY = "reaction_emoji"
