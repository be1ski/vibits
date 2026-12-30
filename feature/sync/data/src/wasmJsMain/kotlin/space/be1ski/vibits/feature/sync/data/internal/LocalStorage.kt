package space.be1ski.vibits.feature.sync.data.internal

import kotlinx.browser.localStorage

internal val pageStorage = UndoableStorage(LocalStorage)

internal object LocalStorage : BrowserStorage {
  override fun keys(): List<String> = (0 until localStorage.length).mapNotNull { localStorage.key(it) }

  override fun get(key: String): String? = localStorage.getItem(key)

  override fun set(
    key: String,
    value: String,
  ) = localStorage.setItem(key, value)

  override fun remove(key: String) = localStorage.removeItem(key)
}
