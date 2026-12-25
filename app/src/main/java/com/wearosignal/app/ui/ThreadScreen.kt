package com.wearosignal.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.wearosignal.app.R
import com.wearosignal.app.messages.MessageRow
import com.wearosignal.app.messages.attachmentPlaceholder
import java.io.File
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val INCOMING_BUBBLE = Color(0xFF2C2C2E)

/** The fixed reaction palette (Signal's defaults) — a full emoji picker is unusable at watch size. */
private val REACTION_EMOJIS = listOf("❤️", "👍", "👎", "😂", "😮", "😢")

/**
 * One conversation as a chat: own messages right in the accent colour, incoming left;
 * group messages carry the sender's avatar and colour. Opens scrolled to the latest.
 * Long-pressing a bubble opens the reaction palette.
 */
@Composable
fun ThreadScreen(
  peer: String,
  title: String,
  isGroup: Boolean,
  messages: List<MessageRow>,
  favoriteEmojis: List<String>,
  quickReplies: List<String>,
  recentStickers: List<com.wearosignal.app.messages.MessagesRepository.RecentSticker> = emptyList(),
  polling: Boolean,
  pollProgress: String?,
  pollStatus: String?,
  sendingVoice: Boolean = false,
  sharingLocation: Boolean = false,
  onPoll: () -> Unit,
  onReply: () -> Unit,
  onSendEmoji: (String) -> Unit,
  onReplaceFavoriteEmoji: (Int) -> Unit = {},
  onSendSticker: (com.wearosignal.app.messages.MessagesRepository.RecentSticker) -> Unit = {},
  onShareLocation: () -> Unit = {},
  onSendQuickReply: (String) -> Unit,
  onEditQuickReply: (Int) -> Unit,
  onSendVoiceNote: (File) -> Unit,
  onReact: (MessageRow, String) -> Unit,
  onReactCustom: (MessageRow) -> Unit,
  onDeleteForMe: (MessageRow) -> Unit = {},
  onDeleteForEveryone: (MessageRow) -> Unit = {},
  isPinned: Boolean = false,
  onTogglePin: () -> Boolean = { false },
  onDeleteChat: () -> Unit = {}
) {
  val context = LocalContext.current
  val palette = LocalExpressivePalette.current
  // items: title + messages + reply bar; messages load asynchronously,
  // so scroll to the latest when they arrive rather than at creation
  val listState = rememberScalingLazyListState()
  LaunchedEffect(messages.size) {
    if (messages.isNotEmpty()) {
      listState.scrollToItem(messages.size + 1)
    }
  }

  var reactingTo by remember { mutableStateOf<MessageRow?>(null) }
  var showEmojiPicker by remember { mutableStateOf(false) }
  var showVoiceRecorder by remember { mutableStateOf(false) }
  var showChatSettings by remember { mutableStateOf(false) }
  var playingVideoPath by remember { mutableStateOf<String?>(null) }
  var editingQuickReplies by remember { mutableStateOf(false) }
  var localError by remember { mutableStateOf<String?>(null) }
  val checkingText = stringResource(R.string.conversations_checking)
  val sendingVoiceText = stringResource(R.string.thread_voice_sending)

  val micPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted ->
    if (granted) {
      localError = null
      showVoiceRecorder = true
    } else {
      localError = context.getString(R.string.thread_voice_mic_needed)
    }
  }

  fun startVoiceRecording() {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
      localError = null
      showVoiceRecorder = true
    } else {
      micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }
  }

  Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
    androidx.wear.compose.material.Scaffold(
      positionIndicator = {
        androidx.wear.compose.material.PositionIndicator(scalingLazyListState = listState)
      }
    ) {
      ScalingLazyColumn(state = listState) {
      item {
        Text(
          text = if (isGroup) "$title 👥" else title,
          style = MaterialTheme.typography.title3,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
        )
      }

      items(messages.size) { i ->
        val message = messages[i]
        // Collapse repeated sender chrome when the same person sends several in a row.
        val firstOfRun = i == 0 || messages[i - 1].senderAci != message.senderAci
        Column {
          if (i == 0 || !sameDay(messages[i - 1].sentAt, message.sentAt)) {
            DayDivider(message.sentAt)
          }
          MessageBubble(
            message = message,
            isGroup = isGroup,
            showSender = firstOfRun,
            onLongPress = { reactingTo = message },
            onPlayVideo = { path -> playingVideoPath = path }
          )
        }
      }

      // One status line above the buttons: live progress while checking/sending, else the last failure.
      val statusLine = when {
        sendingVoice -> sendingVoiceText
        polling -> pollProgress ?: checkingText
        localError != null -> "⚠ $localError"
        pollStatus != null -> "⚠ $pollStatus"
        else -> null
      }
      if (statusLine != null) {
        item {
          Text(
            text = statusLine,
            style = MaterialTheme.typography.caption3,
            color = if (polling || sendingVoice) Color(0xFF9E9E9E) else Color(0xFFFFAB91),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
          )
        }
      }

      // Unified Liquid Glass 3-button composer dock: [ 😊 | 🎤 (highlighted blue!) | ⌨️ ] + compact refresh
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .liquidGlassSurface(shape = RoundedCornerShape(999.dp))
              .padding(horizontal = 7.dp, vertical = 5.dp)
          ) {
            // 1. ＋ opens Most-Used Emojis, Recent Stickers & Share Location
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(34.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(palette.surfaceContainerHigh)
                .clickable { showEmojiPicker = true }
            ) {
              Text(
                text = "＋",
                style = MaterialTheme.typography.title3,
                color = palette.onSurface
              )
            }
            // 2. Primary Microphone button
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(palette.primary)
                .clickable(enabled = !sendingVoice) { startVoiceRecording() }
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_mic),
                contentDescription = stringResource(R.string.thread_voice_recording),
                tint = palette.onPrimary,
                modifier = Modifier.size(20.dp)
              )
            }
            // 3. Keyboard / Dictation
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(34.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(palette.surfaceContainerHigh)
                .clickable(onClick = onReply)
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_keyboard),
                contentDescription = stringResource(R.string.thread_reply),
                tint = palette.onSurface,
                modifier = Modifier.size(18.dp)
              )
            }
            // 4. Per-Chat Settings (replaces floating EdgeButton for visual consistency)
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(34.dp)
                .clip(androidx.compose.foundation.shape.CircleShape)
                .background(palette.surfaceContainerHigh)
                .clickable { showChatSettings = true }
            ) {
              Icon(
                painter = painterResource(R.drawable.ic_settings),
                contentDescription = stringResource(R.string.chat_settings_title),
                tint = palette.onSurface,
                modifier = Modifier.size(18.dp)
              )
            }
          }
        }
      }

      // 5 customizable quick replies right below the composer bar (scroll down to tap & send)
      items(quickReplies.size) { idx ->
        val replyText = quickReplies[idx]
        Chip(
          label = { Text(if (editingQuickReplies) "✎ $replyText" else replyText, maxLines = 1) },
          onClick = {
            if (editingQuickReplies) onEditQuickReply(idx) else onSendQuickReply(replyText)
          },
          colors = if (editingQuickReplies) ChipDefaults.primaryChipColors() else ChipDefaults.secondaryChipColors(),
          modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
        )
      }

      item {
        Chip(
          label = {
            Text(
              stringResource(
                if (editingQuickReplies) R.string.thread_quick_done else R.string.thread_quick_edit
              )
            )
          },
          onClick = { editingQuickReplies = !editingQuickReplies },
          colors = ChipDefaults.secondaryChipColors(),
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 14.dp)
        )
      }
      }
    }

    if (showVoiceRecorder) {
      VoiceRecorderOverlay(
        onSend = { file ->
          showVoiceRecorder = false
          onSendVoiceNote(file)
        },
        onCancel = { showVoiceRecorder = false }
      )
    }

    if (showEmojiPicker) {
      ChatActionHubOverlay(
        topEmojis = favoriteEmojis,
        recentStickers = recentStickers,
        sharingLocation = sharingLocation,
        onPickEmoji = { emoji ->
          showEmojiPicker = false
          onSendEmoji(emoji)
        },
        onPickSticker = { sticker ->
          showEmojiPicker = false
          onSendSticker(sticker)
        },
        onShareLocation = {
          showEmojiPicker = false
          onShareLocation()
        },
        onDismiss = { showEmojiPicker = false }
      )
    }

    if (showChatSettings) {
      ChatSettingsOverlay(
        peer = peer,
        chatTitle = title,
        initialPinned = isPinned,
        onTogglePin = onTogglePin,
        onDeleteChat = {
          showChatSettings = false
          onDeleteChat()
        },
        onDismiss = { showChatSettings = false }
      )
    }

    playingVideoPath?.let { path ->
      VideoPlayerOverlay(
        path = path,
        onDismiss = { playingVideoPath = null }
      )
    }

    reactingTo?.let { message ->
      ReactionPalette(
        quickEmojis = favoriteEmojis.take(6).ifEmpty { REACTION_EMOJIS },
        myReaction = message.myReaction,
        canDeleteForAll = message.fromSelf,
        onPick = { emoji ->
          reactingTo = null
          onReact(message, emoji)
        },
        onPickCustom = {
          reactingTo = null
          onReactCustom(message)
        },
        onDeleteForMe = {
          reactingTo = null
          onDeleteForMe(message)
        },
        onDeleteForAll = {
          reactingTo = null
          onDeleteForEveryone(message)
        },
        onDismiss = { reactingTo = null }
      )
    }
  }
}

/**
 * Full-screen overlay with the reaction palette. Our current reaction is highlighted;
 * picking it again retracts it (the caller derives remove from [myReaction]).
 * ＋ opens the system input for any other emoji; a current reaction from outside
 * the palette shows next to it so it stays retractable.
 */
/** Full-screen Liquid Glass per-chat notification & privacy settings overlay. */
@Composable
private fun ChatSettingsOverlay(
  peer: String,
  chatTitle: String,
  initialPinned: Boolean,
  onTogglePin: () -> Boolean,
  onDeleteChat: () -> Unit,
  onDismiss: () -> Unit
) {
  val account = com.wearosignal.app.AppDeps.account
  val palette = LocalExpressivePalette.current
  var notifyEnabled by remember(peer) { mutableStateOf(!account.isChatMuted(peer)) }
  var showSender by remember(peer) { mutableStateOf(account.showSenderForChat(peer)) }
  var showMessage by remember(peer) { mutableStateOf(account.showMessageForChat(peer)) }
  var pinned by remember(peer, initialPinned) { mutableStateOf(initialPinned) }
  var pinLimitNotice by remember(peer) { mutableStateOf(false) }
  var confirmDelete by remember(peer) { mutableStateOf(false) }
  var showingSafetyNumber by remember(peer) { mutableStateOf(false) }
  val isDirectChat = remember(peer) { org.signal.core.models.ServiceId.parseOrNull(peer) != null }

  if (showingSafetyNumber) {
    SafetyNumberOverlay(
      peer = peer,
      chatTitle = chatTitle,
      onDismiss = { showingSafetyNumber = false }
    )
    return
  }

  val settingsListState = rememberScalingLazyListState()
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black)
  ) {
    androidx.wear.compose.material.Scaffold(
      positionIndicator = {
        androidx.wear.compose.material.PositionIndicator(scalingLazyListState = settingsListState)
      }
    ) {
      ScalingLazyColumn(state = settingsListState, modifier = Modifier.fillMaxSize()) {
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)
        ) {
          Text(
            text = stringResource(R.string.chat_settings_title),
            style = MaterialTheme.typography.title3,
            color = Color.White,
            textAlign = TextAlign.Center
          )
          Text(
            text = chatTitle,
            style = MaterialTheme.typography.caption2,
            color = GlassColors.AccentCyan,
            maxLines = 1,
            textAlign = TextAlign.Center
          )
        }
      }
      item {
        GlassToggleCard(
          title = stringResource(R.string.chat_settings_notify),
          checked = notifyEnabled,
          onCheckedChange = { enabled ->
            notifyEnabled = enabled
            account.setChatMuted(peer, !enabled)
          }
        )
      }
      if (notifyEnabled) {
        item {
          GlassToggleCard(
            title = stringResource(R.string.chat_settings_show_sender),
            checked = showSender,
            onCheckedChange = { show ->
              showSender = show
              account.setShowSenderForChat(peer, show)
            }
          )
        }
        item {
          GlassToggleCard(
            title = stringResource(R.string.chat_settings_show_message),
            checked = showMessage,
            onCheckedChange = { show ->
              showMessage = show
              account.setShowMessageForChat(peer, show)
            }
          )
        }
      }
      if (isDirectChat) {
        item {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 6.dp, vertical = 3.dp)
              .liquidGlassSurface(RoundedCornerShape(20.dp), pinned = true)
              .clickable { showingSafetyNumber = true }
              .padding(horizontal = 12.dp, vertical = 10.dp)
          ) {
            Text(
              text = "🔒 ${stringResource(R.string.safety_number_title)}",
              style = MaterialTheme.typography.caption1,
              color = Color.White,
              textAlign = TextAlign.Center
            )
            Text(
              text = stringResource(R.string.safety_number_subtitle),
              style = MaterialTheme.typography.caption3,
              color = GlassColors.AccentCyan,
              textAlign = TextAlign.Center
            )
          }
        }
      }
      // Pin / Unpin chat card (moved from home long-press popup into Chat Settings)
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .liquidGlassSurface(RoundedCornerShape(20.dp), pinned = pinned)
            .clickable {
              val ok = onTogglePin()
              if (ok) {
                pinned = !pinned
                pinLimitNotice = false
              } else {
                pinLimitNotice = true
              }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
          Text(
            text = if (pinned) "📌 ${stringResource(R.string.conversations_unpin)}" else "📌 ${stringResource(R.string.conversations_pin)}",
            style = MaterialTheme.typography.caption1,
            color = palette.onSurface,
            textAlign = TextAlign.Center
          )
          if (pinLimitNotice) {
            Text(
              text = stringResource(R.string.conversations_pin_limit),
              style = MaterialTheme.typography.caption3,
              color = Color(0xFFFFAB91),
              textAlign = TextAlign.Center
            )
          }
        }
      }
      // Delete chat card (tap twice to confirm, synced with phone)
      item {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (confirmDelete) Color(0xFFD32F2F) else Color(0xFF4A1818))
            .clickable {
              if (!confirmDelete) {
                confirmDelete = true
              } else {
                onDeleteChat()
              }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
          Text(
            text = if (confirmDelete) stringResource(R.string.conversations_delete_confirm) else "🗑 ${stringResource(R.string.conversations_delete)}",
            style = MaterialTheme.typography.caption1,
            color = Color.White,
            textAlign = TextAlign.Center
          )
        }
      }
      item {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(42.dp)
              .liquidBlueGlowCircle()
              .clickable(onClick = onDismiss)
          ) {
            Text("✓", style = MaterialTheme.typography.title3, color = Color.White)
          }
        }
      }
      }
    }
  }
}

/** Full-screen Liquid Glass Signal Safety Number viewer for 1:1 chats. */
@Composable
private fun SafetyNumberOverlay(
  peer: String,
  chatTitle: String,
  onDismiss: () -> Unit
) {
  val rows = remember(peer) {
    runCatching { com.wearosignal.app.crypto.SafetyNumberHelper.computeFormattedSafetyNumber(peer) }.getOrNull()
  }

  val safetyListState = rememberScalingLazyListState()
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black)
  ) {
    androidx.wear.compose.material.Scaffold(
      positionIndicator = {
        androidx.wear.compose.material.PositionIndicator(scalingLazyListState = safetyListState)
      }
    ) {
      ScalingLazyColumn(state = safetyListState, modifier = Modifier.fillMaxSize()) {
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp)
        ) {
          Text(
            text = "🔒 ${stringResource(R.string.safety_number_title)}",
            style = MaterialTheme.typography.caption1,
            color = Color.White,
            textAlign = TextAlign.Center
          )
          Text(
            text = chatTitle,
            style = MaterialTheme.typography.caption3,
            color = GlassColors.AccentCyan,
            maxLines = 1,
            textAlign = TextAlign.Center
          )
        }
      }
      if (rows != null) {
        item {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 6.dp, vertical = 4.dp)
              .liquidGlassSurface(RoundedCornerShape(18.dp), pinned = true)
              .padding(horizontal = 10.dp, vertical = 10.dp)
          ) {
            rows.forEach { line ->
              Text(
                text = line,
                style = MaterialTheme.typography.caption2.copy(
                  fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace
                ),
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(vertical = 2.dp)
              )
            }
          }
        }
        item {
          Text(
            text = stringResource(R.string.safety_number_hint),
            style = MaterialTheme.typography.caption3,
            color = GlassColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
          )
        }
      } else {
        item {
          Text(
            text = stringResource(R.string.safety_number_unavailable),
            style = MaterialTheme.typography.caption2,
            color = GlassColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp)
              .liquidGlassSurface(RoundedCornerShape(16.dp))
              .padding(12.dp)
          )
        }
      }
      item {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(40.dp)
              .liquidBlueGlowCircle()
              .clickable(onClick = onDismiss)
          ) {
            Text("✓", style = MaterialTheme.typography.title3, color = Color.White)
          }
        }
      }
      }
    }
  }
}

/**
 * Full-screen Material 3 Expressive Action Hub opened by tapping ＋ in the chat dock:
 * - Share current watch GPS location (📍)
 * - Auto-learned most-used emojis on the watch
 * - Recently received stickers ready to re-send in 1 tap
 */
@Composable
private fun ChatActionHubOverlay(
  topEmojis: List<String>,
  recentStickers: List<com.wearosignal.app.messages.MessagesRepository.RecentSticker>,
  sharingLocation: Boolean,
  onPickEmoji: (String) -> Unit,
  onPickSticker: (com.wearosignal.app.messages.MessagesRepository.RecentSticker) -> Unit,
  onShareLocation: () -> Unit,
  onDismiss: () -> Unit
) {
  val palette = LocalExpressivePalette.current
  val hubListState = rememberScalingLazyListState()
  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black)
  ) {
    androidx.wear.compose.material.Scaffold(
      positionIndicator = {
        androidx.wear.compose.material.PositionIndicator(scalingLazyListState = hubListState)
      }
    ) {
      ScalingLazyColumn(state = hubListState, modifier = Modifier.fillMaxSize()) {
      item {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .liquidGlassSurface(RoundedCornerShape(999.dp), pinned = true)
            .clickable(enabled = !sharingLocation, onClick = onShareLocation)
            .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
          Text(
            text = if (sharingLocation) {
              "📍 ${stringResource(R.string.thread_location_sending)}"
            } else {
              "📍 ${stringResource(R.string.thread_share_location)}"
            },
            style = MaterialTheme.typography.caption1,
            color = palette.primary,
            textAlign = TextAlign.Center
          )
        }
      }
      item {
        Text(
          text = stringResource(R.string.thread_most_used_emojis),
          style = MaterialTheme.typography.caption3,
          color = palette.onSurfaceVariant,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 2.dp)
        )
      }
      item {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
          topEmojis.take(9).chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
              row.forEach { emoji ->
                PaletteButton(
                  label = emoji,
                  highlighted = false,
                  onClick = { onPickEmoji(emoji) }
                )
              }
            }
          }
        }
      }
      if (recentStickers.isNotEmpty()) {
        item {
          Text(
            text = stringResource(R.string.thread_recent_stickers),
            style = MaterialTheme.typography.caption3,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)
          )
        }
        items(recentStickers.chunked(3).size) { rowIdx ->
          val row = recentStickers.chunked(3)[rowIdx]
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
          ) {
            row.forEach { sticker ->
              val bmp = remember(sticker.path) { BitmapFactory.decodeFile(sticker.path) }
              if (bmp != null) {
                Box(
                  contentAlignment = Alignment.Center,
                  modifier = Modifier
                    .size(48.dp)
                    .liquidGlassSurface(RoundedCornerShape(14.dp))
                    .clickable { onPickSticker(sticker) }
                    .padding(4.dp)
                ) {
                  Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Sticker",
                    modifier = Modifier.fillMaxSize()
                  )
                }
              }
            }
          }
        }
      }
      item {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(38.dp)
              .liquidBlueGlowCircle()
              .clickable(onClick = onDismiss)
          ) {
            Text("✕", style = MaterialTheme.typography.caption1, color = palette.onPrimary)
          }
        }
      }
      }
    }
  }
}

@Composable
private fun ReactionPalette(
  quickEmojis: List<String>,
  myReaction: String?,
  canDeleteForAll: Boolean,
  onPick: (String) -> Unit,
  onPickCustom: () -> Unit,
  onDeleteForMe: () -> Unit,
  onDeleteForAll: () -> Unit,
  onDismiss: () -> Unit
) {
  val palette = LocalExpressivePalette.current
  val reactionListState = rememberScalingLazyListState()
  Box(
    modifier = Modifier.fillMaxSize().background(Color.Black)
  ) {
    androidx.wear.compose.material.Scaffold(
      positionIndicator = {
        androidx.wear.compose.material.PositionIndicator(scalingLazyListState = reactionListState)
      }
    ) {
      ScalingLazyColumn(
        state = reactionListState,
        modifier = Modifier.fillMaxSize()
      ) {
        item {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
          ) {
            quickEmojis.chunked(3).forEach { rowEmojis ->
              Row(horizontalArrangement = Arrangement.Center) {
                rowEmojis.forEach { emoji ->
                  PaletteButton(
                    label = emoji,
                    highlighted = emoji == myReaction,
                    onClick = { onPick(emoji) }
                  )
                }
              }
            }
            Row(horizontalArrangement = Arrangement.Center) {
              if (myReaction != null && myReaction !in quickEmojis) {
                PaletteButton(label = myReaction, highlighted = true, onClick = { onPick(myReaction) })
              }
              PaletteButton(label = "＋", highlighted = false, onClick = onPickCustom)
            }
          }
        }
        // Stacked full-width delete buttons (scrollable, readable on round watches)
        item {
          Chip(
            label = {
              Text(
                text = "🗑 ${stringResource(R.string.thread_delete_for_me)}",
                style = MaterialTheme.typography.caption2,
                maxLines = 1
              )
            },
            onClick = onDeleteForMe,
            colors = ChipDefaults.chipColors(backgroundColor = Color(0xFF4A1C1C), contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
          )
        }
        if (canDeleteForAll) {
          item {
            Chip(
              label = {
                Text(
                  text = "🗑 ${stringResource(R.string.thread_delete_for_all)}",
                  style = MaterialTheme.typography.caption2,
                  maxLines = 1
                )
              },
              onClick = onDeleteForAll,
              colors = ChipDefaults.chipColors(backgroundColor = Color(0xFFB71C1C), contentColor = Color.White),
              modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp)
            )
          }
        }
        item {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 14.dp)
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(38.dp)
                .liquidBlueGlowCircle()
                .clickable(onClick = onDismiss)
            ) {
              Text("✕", style = MaterialTheme.typography.caption1, color = palette.onPrimary)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PaletteButton(label: String, highlighted: Boolean, onClick: () -> Unit) {
  Button(
    onClick = onClick,
    colors = if (highlighted) ButtonDefaults.primaryButtonColors() else ButtonDefaults.secondaryButtonColors(),
    modifier = Modifier.padding(3.dp).size(44.dp)
  ) {
    Text(text = label, style = MaterialTheme.typography.title3)
  }
}

/**
 * Signal-style receipt state: checkmarked circles — one hollow = sent,
 * two hollow = delivered, two filled (check knocked out) = read.
 */
@Composable
private fun ReceiptCircles(delivered: Boolean, read: Boolean, color: Color, knockout: Color) {
  val two = delivered || read
  val dotColor = if (read) color else color.copy(alpha = 0.65f)
  Canvas(modifier = Modifier.size(width = if (two) 17.dp else 8.dp, height = 8.dp)) {
    val radius = size.height / 2f
    val stroke = 1.dp.toPx()

    fun check(centerX: Float, checkColor: Color) {
      val path = Path().apply {
        moveTo(centerX - radius * 0.42f, radius * 1.02f)
        lineTo(centerX - radius * 0.08f, radius * 1.38f)
        lineTo(centerX + radius * 0.48f, radius * 0.62f)
      }
      drawPath(path, checkColor, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }

    fun circle(centerX: Float) {
      if (read) {
        // Filled circle, check knocked out in the bubble colour.
        drawCircle(dotColor, radius, Offset(centerX, radius))
        check(centerX, knockout)
      } else {
        drawCircle(dotColor, radius - stroke / 2f, Offset(centerX, radius), style = Stroke(stroke))
        check(centerX, dotColor)
      }
    }

    circle(radius)
    if (two) {
      circle(size.width - radius)
    }
  }
}

/** The image, animated GIF/sticker, audio pill, or video pill when downloaded, else a placeholder. */
@Composable
private fun AttachmentContent(
  message: MessageRow,
  contentColor: Color,
  onPlayVideo: (String) -> Unit,
  modifier: Modifier
) {
  val path = message.attachmentPath
  val isAudio = message.attachmentType?.startsWith("audio/") == true
  val isVideo = message.attachmentType?.startsWith("video/") == true
  val isImage = message.attachmentType?.startsWith("image/") == true
  val isAnimated = path != null && (path.endsWith(".gif", ignoreCase = true) || path.endsWith(".webp", ignoreCase = true))

  if (isAudio && path != null && File(path).exists()) {
    AudioPlayPill(path = path, contentColor = contentColor, modifier = modifier)
    return
  }

  if (isVideo && path != null && File(path).exists()) {
    VideoPlayPill(contentColor = contentColor, onPlay = { onPlayVideo(path) }, modifier = modifier)
    return
  }

  if (isAnimated && File(path!!).exists()) {
    AnimatedMediaView(
      path = path,
      modifier = modifier
        .padding(bottom = if (message.body.isNotEmpty()) 3.dp else 0.dp)
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
    )
    return
  }

  val bitmap = remember(path, isImage) {
    if (isImage && path != null) BitmapFactory.decodeFile(path)?.asImageBitmap() else null
  }

  if (bitmap != null) {
    Image(
      bitmap = bitmap,
      contentDescription = "Photo",
      modifier = modifier
        .padding(bottom = if (message.body.isNotEmpty()) 3.dp else 0.dp)
        .fillMaxWidth()
        .aspectRatio(bitmap.width.toFloat() / bitmap.height.toFloat())
        .clip(RoundedCornerShape(10.dp))
    )
  } else {
    Text(
      text = attachmentPlaceholder(message.attachmentType) + if (isImage || isAudio || isVideo) "…" else "",
      style = MaterialTheme.typography.body2,
      color = contentColor.copy(alpha = 0.7f),
      modifier = modifier
    )
  }
}

private fun sameDay(a: Long, b: Long): Boolean {
  val calA = Calendar.getInstance().apply { timeInMillis = a }
  val calB = Calendar.getInstance().apply { timeInMillis = b }
  return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
    calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
}

@Composable
private fun DayDivider(at: Long) {
  Text(
    text = SimpleDateFormat("EEE d MMM", Locale.getDefault()).format(Date(at)),
    style = MaterialTheme.typography.caption3,
    color = Color(0xFF9E9E9E),
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
  )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubble(
  message: MessageRow,
  isGroup: Boolean,
  showSender: Boolean,
  onLongPress: () -> Unit,
  onPlayVideo: (String) -> Unit
) {
  val fromSelf = message.fromSelf
  val bubbleShape = if (fromSelf) {
    RoundedCornerShape(14.dp, 14.dp, 4.dp, 14.dp)
  } else {
    RoundedCornerShape(14.dp, 14.dp, 14.dp, 4.dp)
  }

  Box(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
    Row(
      verticalAlignment = Alignment.Bottom,
      modifier = Modifier
        .align(if (fromSelf) Alignment.CenterEnd else Alignment.CenterStart)
        .widthIn(max = 150.dp)
    ) {
      if (isGroup && !fromSelf) {
        if (showSender) {
          Avatar(name = message.sender, colorKey = message.senderAci, avatarKey = message.senderAci, size = 20.dp)
        } else {
          Box(modifier = Modifier.widthIn(min = 20.dp)) {} // keep bubbles of a run aligned
        }
      }

      Column(modifier = Modifier.padding(start = if (isGroup && !fromSelf) 4.dp else 0.dp)) {
        if (isGroup && !fromSelf && showSender) {
          Text(
            text = message.sender,
            style = MaterialTheme.typography.caption3,
            color = senderColor(message.senderAci),
            modifier = Modifier.padding(start = 6.dp, bottom = 1.dp)
          )
        }
        Column(
          horizontalAlignment = Alignment.End,
          modifier = Modifier
            .clip(bubbleShape)
            .background(if (fromSelf) MaterialTheme.colors.primary else INCOMING_BUBBLE)
            .combinedClickable(onClick = {}, onLongClick = onLongPress)
            .padding(horizontal = 8.dp, vertical = 5.dp)
        ) {
          val contentColor = if (fromSelf) MaterialTheme.colors.onPrimary else Color.White
          if (message.attachmentType != null) {
            AttachmentContent(
              message = message,
              contentColor = contentColor,
              onPlayVideo = onPlayVideo,
              modifier = Modifier.align(Alignment.Start)
            )
          }
          if (message.body.isNotEmpty()) {
            Text(
              text = message.body,
              style = MaterialTheme.typography.body2,
              color = contentColor,
              modifier = Modifier.align(Alignment.Start)
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
              text = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(message.sentAt)),
              style = MaterialTheme.typography.caption3,
              color = contentColor.copy(alpha = 0.55f)
            )
            if (fromSelf) {
              Spacer(modifier = Modifier.width(3.dp))
              ReceiptCircles(
                delivered = message.delivered,
                read = message.read,
                color = contentColor,
                knockout = MaterialTheme.colors.primary
              )
            }
          }
        }
        if (message.reactions.isNotEmpty()) {
          Row(modifier = Modifier.padding(top = 1.dp).align(if (fromSelf) Alignment.End else Alignment.Start)) {
            message.reactions.forEach { reaction ->
              Text(
                text = if (reaction.count > 1) "${reaction.emoji} ${reaction.count}" else reaction.emoji,
                style = MaterialTheme.typography.caption3,
                color = Color.White,
                modifier = Modifier
                  .padding(end = 2.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .background(if (reaction.mine) MaterialTheme.colors.primaryVariant else INCOMING_BUBBLE)
                  .padding(horizontal = 4.dp, vertical = 1.dp)
              )
            }
          }
        }
      }
    }
  }
}
