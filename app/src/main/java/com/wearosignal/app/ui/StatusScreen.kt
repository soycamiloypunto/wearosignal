package com.wearosignal.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.wearosignal.app.AppDeps
import com.wearosignal.app.BuildConfig
import com.wearosignal.app.R
import com.wearosignal.app.poll.PollScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

/**
 * Liquid Glass Wear OS Settings screen: centered frosted glass cards with glowing cyan-blue
 * switches, circular interval pills (1m / 5m / 15m), Clear Chats card, and circular Unlink button.
 */
@Composable
fun StatusScreen(
  onChatsCleared: () -> Unit = {},
  onUnlinked: () -> Unit = {},
  onSyncNow: () -> Unit = {}
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val account = AppDeps.account
  val listState = rememberScalingLazyListState()
  var intervalMinutes by remember { mutableIntStateOf(account.pollIntervalMinutes) }
  var backgroundPolling by remember { mutableStateOf(account.backgroundPollingEnabled) }
  var readReceipts by remember { mutableStateOf(account.sendReadReceipts) }
  var lockscreenPrivacy by remember { mutableStateOf(account.lockscreenPrivacyEnabled) }
  var override by remember { mutableStateOf(account.phoneConnectedOverride) }
  var confirmClearChats by remember { mutableStateOf(false) }
  var confirmUnlink by remember { mutableStateOf(false) }

  val palette = LocalExpressivePalette.current
  var themeMode by remember { mutableStateOf(account.themeMode) }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(palette.background)
  ) {
    ScalingLazyColumn(state = listState) {
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp)
        ) {
          Text(
            text = stringResource(R.string.conversations_settings),
            style = MaterialTheme.typography.title3.copy(fontWeight = FontWeight.Bold),
            color = palette.onSurface,
            textAlign = TextAlign.Center
          )
          Text(
            text = account.e164 ?: stringResource(R.string.status_not_linked),
            style = MaterialTheme.typography.caption2,
            color = palette.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 2.dp)
          )
          val last = account.lastPollAt
          Text(
            text = if (last == 0L) {
              stringResource(R.string.status_never_polled)
            } else {
              stringResource(R.string.status_last_poll, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(last)))
            },
            style = MaterialTheme.typography.caption3,
            color = palette.onSurfaceVariant,
            textAlign = TextAlign.Center
          )
        }
      }

      // Manual sync backup inside Settings (home & chat sync automatically)
      item {
        Box(
          contentAlignment = Alignment.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .liquidGlassSurface(RoundedCornerShape(999.dp), pinned = true)
            .clickable(onClick = onSyncNow)
            .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
          Text(
            text = "⟳ ${stringResource(R.string.conversations_check)}",
            style = MaterialTheme.typography.caption1.copy(fontWeight = FontWeight.Bold),
            color = palette.primary,
            textAlign = TextAlign.Center
          )
        }
      }

      // Material 3 Expressive Theme selector (Auto / Dark / Light)
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp, vertical = 3.dp)
            .liquidGlassSurface(RoundedCornerShape(26.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp)
        ) {
          Text(
            text = stringResource(R.string.status_theme),
            style = MaterialTheme.typography.caption1,
            fontWeight = FontWeight.SemiBold,
            color = palette.onSurface,
            textAlign = TextAlign.Center
          )
          Spacer(modifier = Modifier.height(6.dp))
          Row(
            horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
          ) {
            val options = listOf(
              com.wearosignal.app.account.AccountStore.THEME_AUTO to stringResource(R.string.status_theme_auto),
              com.wearosignal.app.account.AccountStore.THEME_DARK to stringResource(R.string.status_theme_dark),
              com.wearosignal.app.account.AccountStore.THEME_LIGHT to stringResource(R.string.status_theme_light)
            )
            options.forEach { (mode, label) ->
              val selected = themeMode == mode
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .clip(RoundedCornerShape(999.dp))
                  .background(if (selected) palette.primary else palette.surfaceContainerHigh)
                  .clickable {
                    themeMode = mode
                    account.themeMode = mode
                  }
                  .padding(horizontal = 8.dp, vertical = 5.dp)
              ) {
                Text(
                  text = label,
                  style = MaterialTheme.typography.caption3.copy(fontWeight = FontWeight.Bold),
                  color = if (selected) palette.onPrimary else palette.onSurfaceVariant,
                  maxLines = 1
                )
              }
            }
          }
        }
      }

      item {
        GlassToggleCard(
          title = stringResource(R.string.status_notifications),
          subtitle = if (backgroundPolling) {
            stringResource(R.string.status_polls_every, intervalMinutes)
          } else {
            stringResource(R.string.status_phone_forwards)
          },
          checked = backgroundPolling,
          onCheckedChange = { checked ->
            backgroundPolling = checked
            account.backgroundPollingEnabled = checked
            PollScheduler.scheduleNext(context)
          }
        )
      }

      if (backgroundPolling) {
        item {
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
          ) {
            listOf(1, 5, 15).forEach { mins ->
              val selected = intervalMinutes == mins
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .size(42.dp)
                  .then(if (selected) Modifier.liquidBlueGlowCircle() else Modifier.liquidGlassSurface(shape = CircleShape))
                  .clickable {
                    intervalMinutes = mins
                    account.pollIntervalMinutes = mins
                    PollScheduler.scheduleNext(context)
                  }
              ) {
                Text(
                  text = "${mins}m",
                  style = MaterialTheme.typography.caption1.copy(fontWeight = FontWeight.Bold),
                  color = Color.White
                )
              }
            }
          }
        }
      }

      item {
        GlassToggleCard(
          title = stringResource(R.string.status_read_receipts),
          subtitle = stringResource(
            if (readReceipts) R.string.status_read_receipts_on_desc else R.string.status_read_receipts_off_desc
          ),
          checked = readReceipts,
          onCheckedChange = { checked ->
            readReceipts = checked
            account.sendReadReceipts = checked
          }
        )
      }

      item {
        GlassToggleCard(
          title = stringResource(R.string.status_lockscreen),
          subtitle = stringResource(
            if (lockscreenPrivacy) R.string.status_lockscreen_private_desc else R.string.status_lockscreen_show_desc
          ),
          checked = lockscreenPrivacy,
          onCheckedChange = { checked ->
            lockscreenPrivacy = checked
            account.lockscreenPrivacyEnabled = checked
          }
        )
      }

      if (BuildConfig.DEBUG) {
        item {
          Chip(
            label = {
              Text(
                when (override) {
                  null -> stringResource(R.string.status_phone_auto)
                  true -> stringResource(R.string.status_phone_connected)
                  false -> stringResource(R.string.status_phone_away)
                }
              )
            },
            onClick = {
              override = when (override) {
                null -> true
                true -> false
                false -> null
              }
              account.phoneConnectedOverride = override
            },
            colors = ChipDefaults.secondaryChipColors(),
            modifier = Modifier.fillMaxWidth()
          )
        }
      }

      // Frosted Clear All Chats card
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .liquidGlassSurface(shape = RoundedCornerShape(24.dp))
            .clickable {
              if (!confirmClearChats) {
                confirmClearChats = true
              } else {
                confirmClearChats = false
                scope.launch {
                  withContext(Dispatchers.IO) {
                    AppDeps.messages.clearAllChats()
                    AppDeps.account.pinnedPeers = emptyList()
                  }
                  onChatsCleared()
                }
              }
            }
            .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
          Text(
            text = stringResource(
              if (confirmClearChats) R.string.status_clear_chats_confirm else R.string.status_clear_chats
            ),
            style = MaterialTheme.typography.caption1.copy(fontWeight = FontWeight.Bold),
            color = if (confirmClearChats) Color(0xFFFF8A80) else Color.White,
            textAlign = TextAlign.Center
          )
          Text(
            text = stringResource(R.string.status_clear_chats_desc),
            style = MaterialTheme.typography.caption3,
            color = GlassColors.TextSecondary,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        }
      }

      // Circular Unlink Watch button
      item {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(50.dp)
              .clip(CircleShape)
              .background(
                Brush.radialGradient(
                  if (confirmUnlink) listOf(Color(0xFFEF4444), Color(0xFF991B1B))
                  else listOf(Color(0xFF7F1D1D), Color(0xFF450A0A))
                )
              )
              .clickable {
                if (!confirmUnlink) {
                  confirmUnlink = true
                } else {
                  scope.launch {
                    withContext(Dispatchers.IO) { AppDeps.clearAllLocalData(context) }
                    onUnlinked()
                  }
                }
              }
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_logout),
              contentDescription = stringResource(R.string.status_unlink),
              tint = Color.White,
              modifier = Modifier.size(22.dp)
            )
          }
          Text(
            text = stringResource(
              if (confirmUnlink) R.string.status_unlink_confirm else R.string.status_unlink
            ),
            style = MaterialTheme.typography.caption2,
            color = if (confirmUnlink) Color(0xFFFF8A80) else GlassColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp)
          )
        }
      }

      item {
        Text(
          text = "${stringResource(R.string.app_name)} v${BuildConfig.VERSION_NAME}\n${stringResource(R.string.status_about)}",
          style = MaterialTheme.typography.caption3,
          color = GlassColors.TextSecondary,
          textAlign = TextAlign.Center,
          modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 14.dp)
        )
      }
    }
  }
}
