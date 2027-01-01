package space.be1ski.vibits.core.platform.storage

import kotlinx.browser.localStorage

private const val KEY_PREFIX = "vibits."

actual fun createKeyValueStore(): KeyValueStore = WasmKeyValueStore()

class WasmKeyValueStore : KeyValueStore {
  override fun getString(
    key: String,
    defaultValue: String?,
  ): String? = localStorage.getItem(KEY_PREFIX + key) ?: defaultValue

  override fun putString(
    key: String,
    value: String,
  ) {
    localStorage.setItem(KEY_PREFIX + key, value)
  }

  override fun remove(key: String) {
    localStorage.removeItem(KEY_PREFIX + key)
  }
}
