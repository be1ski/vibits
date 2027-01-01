package space.be1ski.vibits.core.platform.storage

import platform.Foundation.NSUserDefaults

private const val KEY_PREFIX = "vibits."

actual fun createKeyValueStore(): KeyValueStore = IosKeyValueStore()

class IosKeyValueStore : KeyValueStore {
  private val defaults = NSUserDefaults.standardUserDefaults

  override fun getString(
    key: String,
    defaultValue: String?,
  ): String? = defaults.stringForKey(KEY_PREFIX + key) ?: defaultValue

  override fun putString(
    key: String,
    value: String,
  ) {
    defaults.setObject(value, forKey = KEY_PREFIX + key)
  }

  override fun remove(key: String) {
    defaults.removeObjectForKey(KEY_PREFIX + key)
  }
}
