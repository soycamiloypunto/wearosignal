package com.wearosignal.app.db

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.wearosignal.app.crypto.KeystoreSecretBox
import net.zetetic.database.sqlcipher.SQLiteDatabase
import net.zetetic.database.sqlcipher.SQLiteOpenHelper
import java.io.File
import java.io.FileInputStream
import java.security.SecureRandom

/**
 * Single SQLCipher-encrypted SQLite database holding the Signal protocol stores
 * (per account identity: "aci"/"pni"), received messages, and the contact-name cache.
 *
 * The 256-bit database passphrase is generated once via [SecureRandom] and stored encrypted
 * at rest with Android Keystore AES-256-GCM ([KeystoreSecretBox]). Existing plaintext
 * databases from versions <= 0.0.9 are transparently migrated in-place without losing chats.
 */
class WatchDatabase(context: Context) : SQLiteOpenHelper(
  context.applicationContext,
  DB_NAME,
  prepareAndGetPassphrase(context.applicationContext),
  null,
  DB_VERSION,
  0,
  null,
  null,
  false
) {

  companion object {
    private const val TAG = "WatchDatabase"
    private const val DB_NAME = "wearsignal.db"
    private const val DB_VERSION = 9
    private const val PREFS_NAME = "wearsignal_db_crypto"
    private const val KEY_PASSPHRASE = "db_passphrase_v1"
    private val SQLITE_PLAINTEXT_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

    @Volatile
    private var nativeLoaded = false

    @Synchronized
    private fun ensureNativeLoaded() {
      if (!nativeLoaded) {
        System.loadLibrary("sqlcipher")
        nativeLoaded = true
      }
    }

    @Synchronized
    private fun getOrCreatePassphrase(context: Context): String {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      prefs.getString(KEY_PASSPHRASE, null)?.let { stored ->
        return KeystoreSecretBox.decrypt(stored)
      }
      val raw = ByteArray(32)
      SecureRandom().nextBytes(raw)
      val hex = raw.joinToString("") { "%02x".format(it) }
      prefs.edit { putString(KEY_PASSPHRASE, KeystoreSecretBox.encrypt(hex)) }
      return hex
    }

    @Synchronized
    private fun prepareAndGetPassphrase(context: Context): String {
      ensureNativeLoaded()
      val passphrase = getOrCreatePassphrase(context)
      migratePlaintextIfNeeded(context, passphrase)
      return passphrase
    }

    private fun isPlaintextSqlite(file: File): Boolean {
      if (!file.exists() || file.length() < SQLITE_PLAINTEXT_HEADER.size) return false
      val header = ByteArray(SQLITE_PLAINTEXT_HEADER.size)
      FileInputStream(file).use { input ->
        if (input.read(header) != header.size) return false
      }
      return header.contentEquals(SQLITE_PLAINTEXT_HEADER)
    }

    /**
     * Safely migrates a legacy unencrypted wearsignal.db to SQLCipher without losing any
     * messages, sessions, or identity keys. Preserves PRAGMA user_version so onUpgrade()
     * does not re-run. If anything fails, the original DB is left untouched.
     */
    private fun migratePlaintextIfNeeded(context: Context, passphrase: String) {
      val dbFile = context.getDatabasePath(DB_NAME)
      if (!isPlaintextSqlite(dbFile)) return

      val parent = dbFile.parentFile ?: return
      val encryptedTmp = File(parent, "$DB_NAME.enc.tmp")
      val backupFile = File(parent, "$DB_NAME.plain.bak")
      if (encryptedTmp.exists()) encryptedTmp.delete()

      Log.i(TAG, "Migrating legacy plaintext wearsignal.db to SQLCipher...")
      try {
        var userVersion = DB_VERSION
        val plainDb = SQLiteDatabase.openDatabase(
          dbFile.absolutePath,
          "",
          null,
          SQLiteDatabase.OPEN_READWRITE,
          null
        )
        try {
          plainDb.rawQuery("PRAGMA user_version", null).use { c ->
            if (c.moveToFirst()) userVersion = c.getInt(0)
          }
          val escapedPath = encryptedTmp.absolutePath.replace("'", "''")
          plainDb.rawExecSQL("ATTACH DATABASE '$escapedPath' AS encrypted KEY '$passphrase'")
          plainDb.rawExecSQL("SELECT sqlcipher_export('encrypted')")
          plainDb.rawExecSQL("DETACH DATABASE encrypted")
        } finally {
          plainDb.close()
        }

        // Preserve PRAGMA user_version and verify the new encrypted DB opens cleanly
        val verifyDb = SQLiteDatabase.openDatabase(
          encryptedTmp.absolutePath,
          passphrase,
          null,
          SQLiteDatabase.OPEN_READWRITE,
          null
        )
        try {
          verifyDb.rawExecSQL("PRAGMA user_version = $userVersion")
        } finally {
          verifyDb.close()
        }

        // Atomically swap in the encrypted database and clean up stale journal/WAL files
        listOf("-wal", "-shm", "-journal").forEach { suffix ->
          File(parent, "$DB_NAME$suffix").delete()
        }
        if (backupFile.exists()) backupFile.delete()
        check(dbFile.renameTo(backupFile)) { "Failed to stage plaintext backup" }
        if (!encryptedTmp.renameTo(dbFile)) {
          backupFile.renameTo(dbFile)
          error("Failed to swap encrypted DB into place")
        }
        backupFile.delete()
        Log.i(TAG, "Successfully migrated wearsignal.db to SQLCipher (user_version=$userVersion)")
      } catch (e: Exception) {
        Log.e(TAG, "SQLCipher migration failed; rolling back safely", e)
        encryptedTmp.delete()
        if (!dbFile.exists() && backupFile.exists()) {
          backupFile.renameTo(dbFile)
        }
        throw e
      }
    }
  }

  override fun onCreate(db: SQLiteDatabase) {
    createDirectoryTable(db)
    createGroupsTable(db)
    createReactionsTable(db)
    createPeerTimersTable(db)
    db.execSQL(
      """
      CREATE TABLE identities (
        account TEXT NOT NULL,
        address TEXT NOT NULL,
        identity_key BLOB NOT NULL,
        added_at INTEGER NOT NULL,
        PRIMARY KEY (account, address)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE sessions (
        account TEXT NOT NULL,
        address TEXT NOT NULL,
        device INTEGER NOT NULL,
        record BLOB NOT NULL,
        PRIMARY KEY (account, address, device)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE one_time_prekeys (
        account TEXT NOT NULL,
        key_id INTEGER NOT NULL,
        record BLOB NOT NULL,
        stale_at INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (account, key_id)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE signed_prekeys (
        account TEXT NOT NULL,
        key_id INTEGER NOT NULL,
        record BLOB NOT NULL,
        PRIMARY KEY (account, key_id)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE kyber_prekeys (
        account TEXT NOT NULL,
        key_id INTEGER NOT NULL,
        record BLOB NOT NULL,
        is_last_resort INTEGER NOT NULL DEFAULT 0,
        stale_at INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (account, key_id)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE used_kyber_tuples (
        account TEXT NOT NULL,
        kyber_key_id INTEGER NOT NULL,
        signed_key_id INTEGER NOT NULL,
        base_key BLOB NOT NULL,
        UNIQUE (account, kyber_key_id, signed_key_id, base_key)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE sender_keys (
        account TEXT NOT NULL,
        address TEXT NOT NULL,
        device INTEGER NOT NULL,
        distribution_id TEXT NOT NULL,
        record BLOB NOT NULL,
        created_at INTEGER NOT NULL,
        PRIMARY KEY (account, address, device, distribution_id)
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE messages (
        _id INTEGER PRIMARY KEY AUTOINCREMENT,
        peer TEXT NOT NULL,
        sender_aci TEXT NOT NULL,
        group_id TEXT,
        body TEXT NOT NULL,
        sent_at INTEGER NOT NULL,
        server_at INTEGER NOT NULL,
        from_self INTEGER NOT NULL DEFAULT 0,
        delivered_at INTEGER NOT NULL DEFAULT 0,
        read_at INTEGER NOT NULL DEFAULT 0,
        attachment_type TEXT,
        attachment_pointer BLOB,
        attachment_path TEXT,
        seen_at INTEGER NOT NULL DEFAULT 0,
        expire_timer INTEGER NOT NULL DEFAULT 0,
        expires_at INTEGER NOT NULL DEFAULT 0
      )
      """
    )
    db.execSQL(
      """
      CREATE TABLE contacts (
        aci TEXT PRIMARY KEY,
        profile_key BLOB,
        name TEXT,
        fetched_at INTEGER NOT NULL DEFAULT 0,
        avatar_fetched_at INTEGER NOT NULL DEFAULT 0
      )
      """
    )
  }

  override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
    if (oldVersion < 2) {
      createDirectoryTable(db)
    }
    if (oldVersion < 3) {
      createGroupsTable(db)
      // Conversation key: group id for groups, the other party's ACI for 1:1. Legacy rows
      // stored the recipient in sender_aci for watch-sent messages, so COALESCE covers both
      // directions; phone-synced self messages (sender_aci = own ACI) end up in a stale
      // self-keyed conversation that prunes out naturally.
      db.execSQL("ALTER TABLE messages ADD COLUMN peer TEXT NOT NULL DEFAULT ''")
      db.execSQL("UPDATE messages SET peer = COALESCE(group_id, sender_aci)")
    }
    if (oldVersion < 4) {
      // Avatar fetches are tracked separately from name/state fetches so contacts and
      // groups that are already "fresh" still get their photo backfilled once.
      db.execSQL("ALTER TABLE contacts ADD COLUMN avatar_fetched_at INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE groups ADD COLUMN avatar_fetched_at INTEGER NOT NULL DEFAULT 0")
    }
    if (oldVersion < 5) {
      // Delivery/read receipt status for our own sent messages (matched by sent_at).
      db.execSQL("ALTER TABLE messages ADD COLUMN delivered_at INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE messages ADD COLUMN read_at INTEGER NOT NULL DEFAULT 0")
    }
    if (oldVersion < 6) {
      // First attachment of a message: content type, the serialized AttachmentPointer
      // (kept until the download succeeds or expires), and the local downscaled file.
      db.execSQL("ALTER TABLE messages ADD COLUMN attachment_type TEXT")
      db.execSQL("ALTER TABLE messages ADD COLUMN attachment_pointer BLOB")
      db.execSQL("ALTER TABLE messages ADD COLUMN attachment_path TEXT")
    }
    if (oldVersion < 7) {
      // When an incoming message stopped being unread: read on the phone (synced via
      // SyncMessage.read/viewed) or its thread viewed here. Existing rows start seen
      // so the upgrade doesn't declare the whole history unread.
      db.execSQL("ALTER TABLE messages ADD COLUMN seen_at INTEGER NOT NULL DEFAULT 0")
      db.execSQL("UPDATE messages SET seen_at = ${System.currentTimeMillis()} WHERE from_self = 0")
    }
    if (oldVersion < 8) {
      createReactionsTable(db)
    }
    if (oldVersion < 9) {
      db.execSQL("ALTER TABLE messages ADD COLUMN expire_timer INTEGER NOT NULL DEFAULT 0")
      db.execSQL("ALTER TABLE messages ADD COLUMN expires_at INTEGER NOT NULL DEFAULT 0")
      createPeerTimersTable(db)
    }
  }

  /** Active disappearing-message timer (in seconds, 0 = off) per conversation peer. */
  private fun createPeerTimersTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE IF NOT EXISTS peer_timers (
        peer TEXT PRIMARY KEY,
        expire_timer INTEGER NOT NULL DEFAULT 0
      )
      """
    )
  }

  /**
   * Emoji reactions, keyed the way Signal identifies a message everywhere: target author + sent
   * timestamp. One row per reacter per message — a person's new reaction replaces their old one.
   */
  private fun createReactionsTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE reactions (
        peer TEXT NOT NULL,
        target_sent_at INTEGER NOT NULL,
        target_author_aci TEXT NOT NULL,
        reacter_aci TEXT NOT NULL,
        emoji TEXT NOT NULL,
        at INTEGER NOT NULL DEFAULT 0,
        PRIMARY KEY (target_sent_at, target_author_aci, reacter_aci)
      )
      """
    )
  }

  /** GroupsV2 state cache: master key harvested from message contexts, title/members fetched from the group server. */
  private fun createGroupsTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE groups (
        group_id TEXT PRIMARY KEY,
        master_key BLOB NOT NULL,
        revision INTEGER NOT NULL DEFAULT 0,
        title TEXT,
        members TEXT,
        fetched_at INTEGER NOT NULL DEFAULT 0,
        avatar_fetched_at INTEGER NOT NULL DEFAULT 0
      )
      """
    )
  }

  /** Discovered Signal contacts (phone number → ACI), cached from a CDSI lookup of the watch's contacts. */
  private fun createDirectoryTable(db: SQLiteDatabase) {
    db.execSQL(
      """
      CREATE TABLE directory (
        e164 TEXT PRIMARY KEY,
        aci TEXT NOT NULL,
        name TEXT
      )
      """
    )
  }
}
