package space.be1ski.vibits.feature.auth.data.platform

import android.content.Context
import android.content.SharedPreferences
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.feature.auth.data.LocalCredentials
import space.be1ski.vibits.feature.auth.data.internal.CredentialsStoreImpl
import space.be1ski.vibits.feature.auth.data.internal.StoredValue
import java.io.IOException

private const val PREFS_CONNECTION = "vibits_connection"
private const val PREFS_SETTINGS = "vibits_prefs"
private const val KEY_CONNECTION = "connection"

/** In a file of its own, which `data_extraction_rules.xml` excludes from the cloud backup. */
private class AndroidConnectionValue : StoredValue {
  override fun read(): String? = if (AndroidContextHolder.isReady()) preferences(PREFS_CONNECTION).getString(KEY_CONNECTION, null) else null

  override fun write(value: String?) {
    if (!AndroidContextHolder.isReady()) return
    preferences(PREFS_CONNECTION).edit().putString(KEY_CONNECTION, value).commitOrThrow()
  }
}

private class AndroidCredentialsStore(
  private val pair: CredentialsStore,
) : CredentialsStore by pair {
  override fun save(credentials: LocalCredentials) {
    // The account of the online data is in this file, and its removal can still wait in memory after `apply()`.
    // A commit without changes writes what waits: the old account must be off the disk before the new pair is on it.
    if (AndroidContextHolder.isReady()) preferences(PREFS_SETTINGS).edit().commitOrThrow()
    pair.save(credentials)
  }
}

private fun preferences(name: String): SharedPreferences = AndroidContextHolder.context.getSharedPreferences(name, Context.MODE_PRIVATE)

private fun SharedPreferences.Editor.commitOrThrow() {
  if (!commit()) throw IOException("The connection could not be written to the disk")
}

actual fun createCredentialsStore(): CredentialsStore = AndroidCredentialsStore(CredentialsStoreImpl(AndroidConnectionValue()))
