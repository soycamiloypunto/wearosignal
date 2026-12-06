package com.wearosignal.app.location

import android.annotation.SuppressLint
import android.content.Context
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.tasks.await
import java.util.Locale

/**
 * Foreground-only on-demand GPS/fused location fetcher for sharing the watch's current
 * coordinates inside a Signal chat. Never runs in the background.
 */
object LocationHelper {

  @SuppressLint("MissingPermission")
  suspend fun fetchCurrentCoordinates(context: Context): Pair<Double, Double>? {
    val client = LocationServices.getFusedLocationProviderClient(context.applicationContext)
    val cts = CancellationTokenSource()
    val current = runCatching {
      client.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token).await()
    }.getOrNull()
    val loc = current ?: runCatching { client.lastLocation.await() }.getOrNull()
    return loc?.let { it.latitude to it.longitude }
  }

  fun formatLocationMessage(lat: Double, lng: Double): String {
    val coords = String.format(Locale.US, "%.6f,%.6f", lat, lng)
    return "📍 https://maps.google.com/?q=$coords"
  }
}
