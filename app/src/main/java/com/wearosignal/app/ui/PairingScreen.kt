package com.wearosignal.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Text
import com.wearosignal.app.BuildConfig
import com.wearosignal.app.R
import com.wearosignal.app.link.LinkingViewModel

/**
 * Liquid Glass provisioning screen showing the QR code for Signal's mobile app
 * along with clear on-watch linking instructions (Signal -> Settings -> Linked devices -> Link).
 */
@Composable
fun PairingScreen(viewModel: LinkingViewModel, onLinked: () -> Unit) {
  val state by viewModel.state.collectAsState()
  val palette = LocalExpressivePalette.current

  Box(
    modifier = Modifier.fillMaxSize().background(Color.Black),
    contentAlignment = Alignment.Center
  ) {
    when (val s = state) {
      is LinkingViewModel.LinkState.LoadingQr -> {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
          CircularProgressIndicator(indicatorColor = GlassColors.AccentCyan)
          Spacer(modifier = Modifier.height(8.dp))
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.caption1,
            fontWeight = FontWeight.Bold,
            color = Color.White
          )
        }
      }

      is LinkingViewModel.LinkState.ShowingQr -> {
        val qrSizeDp = 128.dp
        val sizePx = with(LocalDensity.current) { qrSizeDp.roundToPx() }
        val qrBitmap = remember(s.url, sizePx) { QrCode.bitmap(s.url, sizePx) }
        val qrCardShape = RoundedCornerShape(18.dp)
        val scrollState = rememberScrollState()

        androidx.wear.compose.material.Scaffold(
          positionIndicator = {
            androidx.wear.compose.material.PositionIndicator(scrollState = scrollState)
          }
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(scrollState)
              .padding(horizontal = 18.dp, vertical = 14.dp)
          ) {
          Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.caption1,
            fontWeight = FontWeight.Bold,
            color = palette.onSurface
          )
          Spacer(modifier = Modifier.height(6.dp))

          // High-contrast crisp QR card framed with Material 3 Expressive border
          Box(
            modifier = Modifier
              .size(qrSizeDp + 14.dp)
              .clip(qrCardShape)
              .background(Color.White)
              .border(2.dp, palette.primary.copy(alpha = 0.7f), qrCardShape),
            contentAlignment = Alignment.Center
          ) {
            Image(
              bitmap = qrBitmap.asImageBitmap(),
              contentDescription = stringResource(R.string.pairing_qr_description),
              modifier = Modifier.size(qrSizeDp)
            )
          }

          Spacer(modifier = Modifier.height(8.dp))

          // Material 3 Expressive instruction card so the user knows where to scan in Signal
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
              .fillMaxWidth()
              .liquidGlassSurface(RoundedCornerShape(22.dp), pinned = true)
              .padding(horizontal = 10.dp, vertical = 8.dp)
          ) {
            Text(
              text = stringResource(R.string.pairing_instructions_title),
              style = MaterialTheme.typography.caption3,
              fontWeight = FontWeight.Bold,
              color = palette.primary,
              textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
              text = stringResource(R.string.pairing_instructions_steps),
              style = MaterialTheme.typography.caption3.copy(lineHeight = 13.sp),
              color = palette.onSurface,
              textAlign = TextAlign.Center
            )
          }

          Spacer(modifier = Modifier.height(8.dp))

          // Refresh QR button
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .size(34.dp)
              .liquidGlassSurface(RoundedCornerShape(50))
              .clickable { viewModel.restart() }
          ) {
            Text("⟳", style = MaterialTheme.typography.body2, color = palette.primary)
          }

          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = "v${BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.caption3,
            color = palette.onSurfaceVariant
          )
          }
        }
      }

      is LinkingViewModel.LinkState.Registering -> {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .padding(horizontal = 20.dp)
            .liquidGlassSurface(RoundedCornerShape(20.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp)
        ) {
          CircularProgressIndicator(indicatorColor = GlassColors.AccentCyan)
          Spacer(modifier = Modifier.height(10.dp))
          Text(
            text = stringResource(R.string.pairing_linking),
            style = MaterialTheme.typography.caption1,
            color = Color.White,
            textAlign = TextAlign.Center
          )
        }
      }

      is LinkingViewModel.LinkState.Done -> {
        onLinked()
      }

      is LinkingViewModel.LinkState.Error -> {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier
            .padding(horizontal = 18.dp)
            .liquidGlassSurface(RoundedCornerShape(20.dp))
            .padding(horizontal = 14.dp, vertical = 14.dp)
        ) {
          Text(
            text = s.message,
            style = MaterialTheme.typography.caption2,
            textAlign = TextAlign.Center,
            color = Color(0xFFFCA5A5)
          )
          Spacer(modifier = Modifier.height(10.dp))
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .liquidBlueGlowCircle()
              .clickable { viewModel.restart() }
              .padding(horizontal = 16.dp, vertical = 8.dp)
          ) {
            Text(
              text = stringResource(R.string.pairing_retry),
              style = MaterialTheme.typography.caption2,
              fontWeight = FontWeight.Bold,
              color = Color.White
            )
          }
        }
      }
    }
  }
}
