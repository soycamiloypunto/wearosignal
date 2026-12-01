package com.wearosignal.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.ColorScheme as M3ColorScheme
import androidx.wear.compose.material3.MaterialTheme as M3MaterialTheme
import androidx.wear.compose.material3.dynamicColorScheme
import androidx.wear.compose.material.Colors as M2Colors
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.wearosignal.app.AppDeps
import com.wearosignal.app.account.AccountStore

/**
 * Material 3 Expressive tonal palette for WearOSignal supporting Automatic, Dark (OLED),
 * and Light themes, plus Wear OS 6 dynamic watch-face color extraction when available.
 */
data class ExpressivePalette(
  val isDark: Boolean,
  val background: Color,
  val surfaceContainer: Color,
  val surfaceContainerHigh: Color,
  val primary: Color,
  val onPrimary: Color,
  val primaryContainer: Color,
  val onPrimaryContainer: Color,
  val secondaryContainer: Color,
  val onSurface: Color,
  val onSurfaceVariant: Color,
  val outlineVariant: Color,
  val errorContainer: Color,
  val onErrorContainer: Color
)

private val ExpressiveDarkPalette = ExpressivePalette(
  isDark = true,
  background = Color(0xFF000000),
  surfaceContainer = Color(0xFF1A1F2C),
  surfaceContainerHigh = Color(0xFF232B3E),
  primary = Color(0xFFA8C7FA),
  onPrimary = Color(0xFF062E6F),
  primaryContainer = Color(0xFF1B4B9A),
  onPrimaryContainer = Color(0xFFD3E3FD),
  secondaryContainer = Color(0xFF28344A),
  onSurface = Color(0xFFE8EDF7),
  onSurfaceVariant = Color(0xFFA8B5CC),
  outlineVariant = Color(0xFF364156),
  errorContainer = Color(0xFF8C1D18),
  onErrorContainer = Color(0xFFF9DEDC)
)

private val ExpressiveLightPalette = ExpressivePalette(
  isDark = false,
  background = Color(0xFFF4F7FC),
  surfaceContainer = Color(0xFFE6EDF8),
  surfaceContainerHigh = Color(0xFFD9E4F5),
  primary = Color(0xFF1A56DB),
  onPrimary = Color(0xFFFFFFFF),
  primaryContainer = Color(0xFFD3E3FD),
  onPrimaryContainer = Color(0xFF062E6F),
  secondaryContainer = Color(0xFFDDE6F5),
  onSurface = Color(0xFF111827),
  onSurfaceVariant = Color(0xFF4B5B78),
  outlineVariant = Color(0xFFC2D0E6),
  errorContainer = Color(0xFFFADBD8),
  onErrorContainer = Color(0xFF7F1D1D)
)

val LocalExpressivePalette = staticCompositionLocalOf { ExpressiveDarkPalette }

/** Static fallback tokens kept for compatibility across screens. */
object GlassColors {
  val AccentCyan = Color(0xFFA8C7FA)
  val AccentBlue = Color(0xFF3B82F6)
  val AccentDeepBlue = Color(0xFF1B4B9A)
  val GlassTop = Color(0xFF1A1F2C)
  val GlassBottom = Color(0xFF1A1F2C)
  val PinnedGlassTop = Color(0xFF232B3E)
  val PinnedGlassBottom = Color(0xFF232B3E)
  val RimTop = Color(0xFF364156)
  val RimBottom = Color(0xFF2A3346)
  val TextSecondary = Color(0xFFA8B5CC)
}

/**
 * Root WearOSignal Material 3 Expressive theme.
 * Resolves "auto" (follows system/watch theme), "dark" (OLED M3 Expressive), or "light".
 * On Wear OS 6+, uses system dynamic watch-face colors in Dark/Auto mode.
 */
@Composable
fun WearOSignalTheme(content: @Composable () -> Unit) {
  val themeMode by AppDeps.account.themeModeFlow.collectAsState()
  val systemDark = isSystemInDarkTheme()
  val useDark = when (themeMode) {
    AccountStore.THEME_LIGHT -> false
    AccountStore.THEME_DARK -> true
    else -> systemDark
  }
  val context = LocalContext.current
  val dynamicM3: M3ColorScheme? = if (useDark) dynamicColorScheme(context) else null

  val palette = if (useDark) {
    if (dynamicM3 != null) {
      ExpressiveDarkPalette.copy(
        primary = dynamicM3.primary,
        onPrimary = dynamicM3.onPrimary,
        primaryContainer = dynamicM3.primaryContainer,
        onPrimaryContainer = dynamicM3.onPrimaryContainer,
        surfaceContainer = dynamicM3.surfaceContainer,
        surfaceContainerHigh = dynamicM3.surfaceContainerHigh,
        onSurface = dynamicM3.onSurface,
        onSurfaceVariant = dynamicM3.onSurfaceVariant,
        outlineVariant = dynamicM3.outlineVariant
      )
    } else {
      ExpressiveDarkPalette
    }
  } else {
    ExpressiveLightPalette
  }

  val m3Scheme = dynamicM3 ?: M3ColorScheme(
    primary = palette.primary,
    onPrimary = palette.onPrimary,
    primaryContainer = palette.primaryContainer,
    onPrimaryContainer = palette.onPrimaryContainer,
    secondaryContainer = palette.secondaryContainer,
    background = palette.background,
    surfaceContainer = palette.surfaceContainer,
    surfaceContainerHigh = palette.surfaceContainerHigh,
    onSurface = palette.onSurface,
    onSurfaceVariant = palette.onSurfaceVariant,
    outlineVariant = palette.outlineVariant,
    errorContainer = palette.errorContainer,
    onErrorContainer = palette.onErrorContainer
  )

  val m2Colors = M2Colors(
    primary = palette.primary,
    primaryVariant = palette.primaryContainer,
    secondary = palette.primary,
    secondaryVariant = palette.secondaryContainer,
    background = palette.background,
    surface = palette.surfaceContainer,
    error = Color(0xFFEF4444),
    onPrimary = palette.onPrimary,
    onSecondary = palette.onPrimary,
    onBackground = palette.onSurface,
    onSurface = palette.onSurface,
    onSurfaceVariant = palette.onSurfaceVariant,
    onError = Color.White
  )

  CompositionLocalProvider(LocalExpressivePalette provides palette) {
    M3MaterialTheme(colorScheme = m3Scheme) {
      MaterialTheme(colors = m2Colors) {
        Box(modifier = Modifier.background(palette.background)) {
          content()
        }
      }
    }
  }
}

/** Material 3 Expressive tonal surface container (adapts automatically to Dark/Light/Dynamic). */
fun Modifier.liquidGlassSurface(
  shape: Shape = RoundedCornerShape(26.dp),
  pinned: Boolean = false
): Modifier = composed {
  val p = LocalExpressivePalette.current
  val fill = if (pinned) p.primaryContainer.copy(alpha = if (p.isDark) 0.55f else 0.72f) else p.surfaceContainer
  val stroke = if (pinned) p.primary.copy(alpha = 0.45f) else p.outlineVariant.copy(alpha = 0.55f)
  this
    .clip(shape)
    .background(fill)
    .border(1.dp, stroke, shape)
}

/** Material 3 Expressive primary action pill/circle. */
fun Modifier.liquidBlueGlowCircle(): Modifier = composed {
  val p = LocalExpressivePalette.current
  this
    .clip(CircleShape)
    .background(p.primary)
}

/** Expressive Material 3 toggle switch pill. */
@Composable
fun GlassSwitchPill(
  checked: Boolean,
  modifier: Modifier = Modifier,
  width: Dp = 44.dp,
  height: Dp = 26.dp
) {
  val p = LocalExpressivePalette.current
  val trackBg = if (checked) p.primary else p.surfaceContainerHigh
  val knobColor = if (checked) p.onPrimary else p.onSurfaceVariant
  val knobSize = if (checked) height - 6.dp else height - 10.dp
  Box(
    modifier = modifier
      .width(width)
      .height(height)
      .clip(CircleShape)
      .background(trackBg)
      .border(1.dp, if (checked) p.primary else p.outlineVariant, CircleShape)
      .padding(horizontal = 3.dp),
    contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
  ) {
    Box(
      modifier = Modifier
        .size(knobSize)
        .clip(CircleShape)
        .background(knobColor)
    )
  }
}

/** Material 3 Expressive tonal settings toggle card. */
@Composable
fun GlassToggleCard(
  title: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  subtitle: String? = null,
  modifier: Modifier = Modifier
) {
  val p = LocalExpressivePalette.current
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier
      .fillMaxWidth()
      .padding(horizontal = 6.dp, vertical = 3.dp)
      .liquidGlassSurface(RoundedCornerShape(26.dp), pinned = checked)
      .clickable { onCheckedChange(!checked) }
      .padding(horizontal = 12.dp, vertical = 10.dp)
  ) {
    Text(
      text = title,
      style = MaterialTheme.typography.caption1,
      fontWeight = FontWeight.SemiBold,
      color = p.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(6.dp))
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.Center
    ) {
      GlassSwitchPill(checked = checked)
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text = if (checked) "On" else "Off",
        style = MaterialTheme.typography.caption2,
        fontWeight = FontWeight.Bold,
        color = if (checked) p.primary else p.onSurfaceVariant
      )
    }
    if (subtitle != null) {
      Spacer(modifier = Modifier.height(3.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.caption3,
        color = p.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
      )
    }
  }
}

/** Compact relative age like "now", "4m", "2h", "3d" for chat cards. */
fun formatShortAge(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
  val diffSec = ((nowMs - timestampMs) / 1000L).coerceAtLeast(0L)
  return when {
    diffSec < 60 -> "now"
    diffSec < 3600 -> "${diffSec / 60}m"
    diffSec < 86400 -> "${diffSec / 3600}h"
    else -> "${diffSec / 86400}d"
  }
}
