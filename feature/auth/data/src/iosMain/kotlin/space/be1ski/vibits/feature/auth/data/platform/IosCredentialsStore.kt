package space.be1ski.vibits.feature.auth.data.platform

import platform.Foundation.NSUserDefaults
import space.be1ski.vibits.feature.auth.data.internal.CredentialsStoreImpl
import space.be1ski.vibits.feature.auth.data.internal.StoredValue

private const val KEY_CONNECTION = "vibits.connection"

private class IosConnectionValue : StoredValue {
  private val defaults = NSUserDefaults.standardUserDefaults

  override fun read(): String? = defaults.stringForKey(KEY_CONNECTION)

  override fun write(value: String?) {
    if (value == null) defaults.removeObjectForKey(KEY_CONNECTION) else defaults.setObject(value, forKey = KEY_CONNECTION)
    check(defaults.synchronize()) { "The connection could not be written to the disk" }
  }
}

actual fun createCredentialsStore(): CredentialsStore = CredentialsStoreImpl(IosConnectionValue())
