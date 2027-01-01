package space.be1ski.vibits.feature.auth.data.platform

import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.feature.auth.data.internal.CredentialsStoreImpl
import space.be1ski.vibits.feature.auth.data.internal.StoredValue
import java.util.prefs.Preferences

private const val KEY_CONNECTION = "connection"

private class DesktopConnectionValue : StoredValue {
  private val prefs = Preferences.userRoot().node(DesktopStoragePaths.preferencesNode())

  override fun read(): String? = prefs.get(KEY_CONNECTION, null)

  override fun write(value: String?) {
    if (value == null) prefs.remove(KEY_CONNECTION) else prefs.put(KEY_CONNECTION, value)
    prefs.flush()
  }
}

actual fun createCredentialsStore(): CredentialsStore = CredentialsStoreImpl(DesktopConnectionValue())
