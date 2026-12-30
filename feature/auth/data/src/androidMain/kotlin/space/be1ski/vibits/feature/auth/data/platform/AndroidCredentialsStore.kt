package space.be1ski.vibits.feature.auth.data.platform

import android.content.Context
import android.content.SharedPreferences
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.data.LocalCredentials
import java.io.IOException

private const val TAG = "CredentialsStore"
private const val KEY_BASE_URL = "base_url"
private const val KEY_TOKEN = "token"

/**
 * Keeps the address and the token in `memos_credentials`, which `data_extraction_rules.xml` excludes from the cloud backup.
 * `memos_prefs` is backed up and has a copy of the address only.
 */
internal class AndroidCredentialsStore : CredentialsStore {
  private val credentialsPrefsName = "memos_credentials"
  private val backedUpPrefsName = "memos_prefs"

  // Synchronized with save: load can write back the pair it has read, which must not replace a newer one.
  @Synchronized
  override fun load(): LocalCredentials {
    if (!AndroidContextHolder.isReady()) {
      return LocalCredentials(baseUrl = "", token = "")
    }
    val credentialsPrefs = preferences(credentialsPrefsName)
    val backedUpPrefs = preferences(backedUpPrefsName)
    val backedUp = read(backedUpPrefs)
    val stored = if (credentialsPrefs.contains(KEY_TOKEN)) read(credentialsPrefs) else backedUp
    if (backedUpPrefs.contains(KEY_TOKEN) || backedUp.baseUrl != stored.baseUrl) {
      write(stored)
    }
    return stored
  }

  @Synchronized
  override fun save(credentials: LocalCredentials) {
    if (!AndroidContextHolder.isReady()) {
      return
    }
    if (!write(credentials)) throw IOException("The credentials could not be written to the disk")
  }

  private fun read(prefs: SharedPreferences): LocalCredentials =
    LocalCredentials(
      baseUrl = prefs.getString(KEY_BASE_URL, "")?.trim().orEmpty(),
      token = prefs.getString(KEY_TOKEN, "")?.trim().orEmpty(),
    )

  /** Returns whether the pair is on the disk. */
  private fun write(credentials: LocalCredentials): Boolean {
    val backedUpPrefs = preferences(backedUpPrefsName)
    // The account of the online data is in this file too, and its removal can still wait in memory after `apply()`.
    // A commit without changes writes what waits: the old account must be off the disk before the new pair is on it.
    if (!backedUpPrefs.edit().commit()) return false

    // After a failed commit the pair is in memory only. Committing the same pair again writes it to the disk.
    val isStored =
      preferences(credentialsPrefsName)
        .edit()
        .putString(KEY_BASE_URL, credentials.baseUrl)
        .putString(KEY_TOKEN, credentials.token)
        .commit()
    if (isStored) {
      val isTokenRemoved =
        backedUpPrefs
          .edit()
          .putString(KEY_BASE_URL, credentials.baseUrl)
          .remove(KEY_TOKEN)
          .commit()
      if (!isTokenRemoved) Log.w(TAG, "Updating the backed up file failed, it can still hold an old token")
    }
    return isStored
  }

  private fun preferences(name: String): SharedPreferences = AndroidContextHolder.context.getSharedPreferences(name, Context.MODE_PRIVATE)
}

actual fun createCredentialsStore(): CredentialsStore = AndroidCredentialsStore()
