package space.be1ski.vibits.feature.auth.data.platform

import android.content.Context
import android.content.SharedPreferences
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.feature.auth.data.internal.CredentialsStoreImpl
import space.be1ski.vibits.feature.auth.data.internal.StoredValue
import java.io.IOException

private const val PREFS_CONNECTION = "vibits_connection"
private const val KEY_CONNECTION = "connection"

/** In a file of its own, which `data_extraction_rules.xml` excludes from the cloud backup. */
private class AndroidConnectionValue : StoredValue {
  override fun read(): String? = if (AndroidContextHolder.isReady()) preferences().getString(KEY_CONNECTION, null) else null

  override fun write(value: String?) {
    if (!AndroidContextHolder.isReady()) return
    val written = preferences().edit().putString(KEY_CONNECTION, value).commit()
    if (!written) throw IOException("The connection could not be written to the disk")
  }
}

private fun preferences(): SharedPreferences = AndroidContextHolder.context.getSharedPreferences(PREFS_CONNECTION, Context.MODE_PRIVATE)

actual fun createCredentialsStore(): CredentialsStore = CredentialsStoreImpl(AndroidConnectionValue())
