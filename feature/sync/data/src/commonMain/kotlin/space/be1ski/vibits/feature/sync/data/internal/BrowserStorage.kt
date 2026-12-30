package space.be1ski.vibits.feature.sync.data.internal

/**
 * What the queue needs of the `localStorage` of the browser. All tabs share it.
 */
internal interface BrowserStorage {
  fun keys(): List<String>

  fun get(key: String): String?

  /**
   * Throws when the storage is full. The value before stays then.
   */
  fun set(
    key: String,
    value: String,
  )

  fun remove(key: String)
}
