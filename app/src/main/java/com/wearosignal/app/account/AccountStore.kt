package com.wearosignal.app.account

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.wearosignal.app.crypto.KeystoreSecretBox
import org.signal.core.util.Base64
import org.signal.libsignal.protocol.IdentityKeyPair
import org.signal.libsignal.zkgroup.profiles.ProfileKey
import org.signal.core.models.ServiceId.ACI
import org.signal.core.models.ServiceId.PNI

/**
 * Persistent storage for the linked account: identity, credentials, and app settings.
 * Sensitive credentials and identity keys are encrypted at rest with Android Keystore AES-GCM.
 */
class AccountStore(context: Context) {

  private val prefs: SharedPreferences = context.getSharedPreferences("account", Context.MODE_PRIVATE)

  private fun getSecret(key: String): String? =
    prefs.getString(key, null)?.let { KeystoreSecretBox.decrypt(it) }

  private fun putSecret(key: String, value: String?) = prefs.edit {
    if (value == null) remove(key) else putString(key, KeystoreSecretBox.encrypt(value))
  }

  val isLinked: Boolean
    get() = prefs.getString("aci", null) != null && deviceId > 0

  var aci: ACI?
    get() = prefs.getString("aci", null)?.let { ACI.parseOrNull(it) }
    set(value) = prefs.edit { putString("aci", value?.toString()) }

  var pni: PNI?
    get() = prefs.getString("pni", null)?.let { PNI.parseOrNull(it) }
    set(value) = prefs.edit { putString("pni", value?.toString()) }

  var e164: String?
    get() = prefs.getString("e164", null)
    set(value) = prefs.edit { putString("e164", value) }

  var deviceId: Int
    get() = prefs.getInt("device_id", -1)
    set(value) = prefs.edit { putInt("device_id", value) }

  var password: String?
    get() = getSecret("password")
    set(value) = putSecret("password", value)

  var aciIdentityKeyPair: IdentityKeyPair?
    get() = getSecret("aci_identity")?.let { IdentityKeyPair(Base64.decode(it)) }
    set(value) = putSecret("aci_identity", value?.let { Base64.encodeWithPadding(it.serialize()) })

  var pniIdentityKeyPair: IdentityKeyPair?
    get() = getSecret("pni_identity")?.let { IdentityKeyPair(Base64.decode(it)) }
    set(value) = putSecret("pni_identity", value?.let { Base64.encodeWithPadding(it.serialize()) })

  var profileKey: ProfileKey?
    get() = getSecret("profile_key")?.let { ProfileKey(Base64.decode(it)) }
    set(value) = putSecret("profile_key", value?.let { Base64.encodeWithPadding(it.serialize()) })

  var aciRegistrationId: Int
    get() = prefs.getInt("aci_registration_id", 0)
    set(value) = prefs.edit { putInt("aci_registration_id", value) }

  var pniRegistrationId: Int
    get() = prefs.getInt("pni_registration_id", 0)
    set(value) = prefs.edit { putInt("pni_registration_id", value) }

  var lastPollAt: Long
    get() = prefs.getLong("last_poll_at", 0L)
    set(value) = prefs.edit { putLong("last_poll_at", value) }

  var lastSilentDrainAt: Long
    get() = prefs.getLong("last_silent_drain_at", 0L)
    set(value) = prefs.edit { putLong("last_silent_drain_at", value) }

  var lastPreKeyCheckAt: Long
    get() = prefs.getLong("last_prekey_check_at", 0L)
    set(value) = prefs.edit { putLong("last_prekey_check_at", value) }

  var pollIntervalMinutes: Int
    get() = prefs.getInt("poll_interval_minutes", 15).coerceAtLeast(5)
    set(value) = prefs.edit { putInt("poll_interval_minutes", value.coerceAtLeast(5)) }

  /**
   * Whether to keep polling in the background on a recurring alarm. Off by default: in normal use
   * the phone bridges Signal's notifications to the watch, so background polling is pure battery
   * cost. Flip on (e.g. when the phone is dead) to use the watch as a standalone fallback.
   */
  var backgroundPollingEnabled: Boolean
    get() = prefs.getBoolean("background_polling_enabled", false)
    set(value) = prefs.edit { putBoolean("background_polling_enabled", value) }

  /**
   * Whether reading a thread on the watch sends READ receipts to the senders. Off by default:
   * the watch can't see the account's read-receipts privacy setting, so it stays silent until
   * the user opts in here. Read syncs to our own devices are always sent regardless.
   */
  var sendReadReceipts: Boolean
    get() = prefs.getBoolean("send_read_receipts", false)
    set(value) = prefs.edit { putBoolean("send_read_receipts", value) }

  /** Debug override: pretend the phone is connected/disconnected. null = use real NodeClient state. */
  var phoneConnectedOverride: Boolean?
    get() = if (prefs.contains("phone_connected_override")) prefs.getBoolean("phone_connected_override", false) else null
    set(value) = prefs.edit { if (value == null) remove("phone_connected_override") else putBoolean("phone_connected_override", value) }

  /** Whether to redact sender name and message content on the lock screen / off-wrist. */
  var lockscreenPrivacyEnabled: Boolean
    get() = prefs.getBoolean("lockscreen_privacy_enabled", true)
    set(value) = prefs.edit { putBoolean("lockscreen_privacy_enabled", value) }

  /** User-customizable 9 favorite emojis for the quick emoji bar. */
  var favoriteEmojis: List<String>
    get() {
      val saved = prefs.getString("favorite_emojis", null)
        ?.split("\n")
        ?.filter { it.isNotBlank() }
        ?.take(9)
      return if (saved != null && saved.size == 9) saved else DEFAULT_FAVORITE_EMOJIS
    }
    set(value) = prefs.edit {
      putString("favorite_emojis", value.take(9).joinToString("\n"))
    }

  /** User-customizable 5 quick replies shown below the composer bar in every chat. */
  var quickReplies: List<String>
    get() {
      val saved = prefs.getString("quick_replies", null)
        ?.split("\n")
        ?.filter { it.isNotBlank() }
        ?.take(5)
      return if (saved != null && saved.size == 5) saved else DEFAULT_QUICK_REPLIES
    }
    set(value) = prefs.edit {
      putString("quick_replies", value.take(5).joinToString("\n"))
    }

  /** Up to 3 pinned conversation peer IDs kept at the top of the home chat list. */
  var pinnedPeers: List<String>
    get() = prefs.getString("pinned_peers", null)
      ?.split("\n")
      ?.filter { it.isNotBlank() }
      ?.distinct()
      ?.take(MAX_PINNED_CHATS)
      ?: emptyList()
    set(value) = prefs.edit {
      putString("pinned_peers", value.distinct().take(MAX_PINNED_CHATS).joinToString("\n"))
    }

  /** Toggles pin state for [peer]. Returns false only if trying to pin when 3 chats are already pinned. */
  fun togglePin(peer: String): Boolean {
    val current = pinnedPeers.toMutableList()
    if (peer in current) {
      current.remove(peer)
      pinnedPeers = current
      return true
    }
    if (current.size >= MAX_PINNED_CHATS) return false
    current.add(0, peer)
    pinnedPeers = current
    return true
  }

  fun unpin(peer: String) {
    val current = pinnedPeers
    if (peer in current) {
      pinnedPeers = current.filterNot { it == peer }
    }
  }

  /** Per-chat notification mute (overrides global notifications for this chat). */
  fun isChatMuted(peer: String): Boolean = prefs.getBoolean("chat_muted_$peer", false)
  fun setChatMuted(peer: String, muted: Boolean) = prefs.edit { putBoolean("chat_muted_$peer", muted) }

  /** Per-chat notification privacy: whether to show sender name in notifications. */
  fun showSenderForChat(peer: String): Boolean = prefs.getBoolean("chat_show_sender_$peer", true)
  fun setShowSenderForChat(peer: String, show: Boolean) = prefs.edit { putBoolean("chat_show_sender_$peer", show) }

  /** Per-chat notification privacy: whether to show message preview in notifications. */
  fun showMessageForChat(peer: String): Boolean = prefs.getBoolean("chat_show_msg_$peer", true)
  fun setShowMessageForChat(peer: String, show: Boolean) = prefs.edit { putBoolean("chat_show_msg_$peer", show) }

  private val _themeModeFlow = kotlinx.coroutines.flow.MutableStateFlow(
    prefs.getString("theme_mode", THEME_AUTO) ?: THEME_AUTO
  )
  val themeModeFlow: kotlinx.coroutines.flow.StateFlow<String> = _themeModeFlow

  /** App appearance: "auto" (follow system), "dark" (Material 3 Expressive OLED), or "light". */
  var themeMode: String
    get() = prefs.getString("theme_mode", THEME_AUTO) ?: THEME_AUTO
    set(value) {
      val normalized = if (value in listOf(THEME_AUTO, THEME_DARK, THEME_LIGHT)) value else THEME_AUTO
      prefs.edit { putString("theme_mode", normalized) }
      _themeModeFlow.value = normalized
    }

  /** Records usage of [emoji] on the watch so top emojis & reactions auto-sort by frequency. */
  fun recordEmojiUsage(emoji: String) {
    val trimmed = emoji.trim()
    if (trimmed.isEmpty()) return
    val counts = loadEmojiCounts().toMutableMap()
    counts[trimmed] = (counts[trimmed] ?: 0) + 1
    val serialized = counts.entries
      .sortedByDescending { it.value }
      .take(32)
      .joinToString("\n") { "${it.key}\t${it.value}" }
    prefs.edit { putString("emoji_usage_counts", serialized) }
  }

  /** Returns up to [limit] most-used emojis on this watch, padded with Signal defaults. */
  fun topUsedEmojis(limit: Int = 9): List<String> {
    val used = loadEmojiCounts().entries
      .sortedByDescending { it.value }
      .map { it.key }
    val result = LinkedHashSet<String>(limit)
    used.forEach { if (result.size < limit) result.add(it) }
    DEFAULT_FAVORITE_EMOJIS.forEach { if (result.size < limit) result.add(it) }
    return result.toList().take(limit)
  }

  private fun loadEmojiCounts(): Map<String, Int> {
    val raw = prefs.getString("emoji_usage_counts", null) ?: return emptyMap()
    val map = LinkedHashMap<String, Int>()
    raw.split("\n").forEach { line ->
      val parts = line.split("\t")
      if (parts.size == 2) {
        val count = parts[1].toIntOrNull()
        if (parts[0].isNotBlank() && count != null && count > 0) {
          map[parts[0]] = count
        }
      }
    }
    return map
  }

  fun clear() {
    prefs.edit { clear() }
    _themeModeFlow.value = THEME_AUTO
  }

  companion object {
    const val MAX_PINNED_CHATS = 3
    const val THEME_AUTO = "auto"
    const val THEME_DARK = "dark"
    const val THEME_LIGHT = "light"
    val DEFAULT_FAVORITE_EMOJIS = listOf("👍", "❤️", "😂", "😊", "🙏", "👌", "🔥", "😢", "🎉")
    val DEFAULT_QUICK_REPLIES = listOf("Ok 👍", "Ya voy", "En un momento", "Gracias", "Te llamo luego")
  }
}
