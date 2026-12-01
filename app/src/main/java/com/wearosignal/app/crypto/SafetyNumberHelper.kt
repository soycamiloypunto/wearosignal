package com.wearosignal.app.crypto

import com.wearosignal.app.AppDeps
import org.signal.core.models.ServiceId
import org.signal.libsignal.protocol.SignalProtocolAddress
import org.signal.libsignal.protocol.fingerprint.NumericFingerprintGenerator

/**
 * Computes Signal's standard 60-digit Safety Number (v2, UUID/ACI-based, 5200 iterations)
 * for a 1:1 conversation so users can visually verify end-to-end encryption keys on their watch.
 */
object SafetyNumberHelper {

  /**
   * Returns 12 groups of 5 digits (60 digits total) formatted as 4 lines of 3 groups,
   * or null if the peer is a group or we haven't exchanged keys with them yet.
   */
  fun computeFormattedSafetyNumber(peer: String): List<String>? {
    val account = AppDeps.account
    val localAci = account.aci ?: return null
    val localIdentity = account.aciIdentityKeyPair?.publicKey ?: return null
    val remoteServiceId = ServiceId.parseOrNull(peer) ?: return null
    val remoteIdentity = AppDeps.aciProtocolStore.getIdentity(
      SignalProtocolAddress(remoteServiceId.toString(), 1)
    ) ?: return null

    val generator = NumericFingerprintGenerator(5200)
    val fingerprint = generator.createFor(
      2,
      localAci.toByteArray(),
      localIdentity,
      remoteServiceId.toByteArray(),
      remoteIdentity
    )
    val raw = fingerprint.displayableFingerprint.displayText
    if (raw.length < 60) return null
    // Format 60 digits into 4 rows of 3 five-digit groups (standard Signal layout)
    return raw.chunked(5).chunked(3).map { row -> row.joinToString(" ") }
  }
}
