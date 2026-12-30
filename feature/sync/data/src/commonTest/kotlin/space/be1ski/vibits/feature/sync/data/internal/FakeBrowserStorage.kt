package space.be1ski.vibits.feature.sync.data.internal

internal class StorageFullException : RuntimeException("The storage is full")

/**
 * @property limit how many characters the keys and values can have together
 * @property entries what the tabs share: a second storage over the same map is another tab, or the page after a reload
 */
internal class FakeBrowserStorage(
  var limit: Int = Int.MAX_VALUE,
  val entries: MutableMap<String, String> = mutableMapOf(),
) : BrowserStorage {
  /** A browser promises no order. */
  var listsKeysBackwards = false

  val size: Int get() = entries.entries.sumOf { it.key.length + it.value.length }

  private var writesUntilBlock = 0
  private var block: () -> Unit = {}

  /** Runs [block] once, in the moment before the write with this [number], counted from now on. */
  fun beforeWrite(
    number: Int,
    block: () -> Unit,
  ) {
    writesUntilBlock = number
    this.block = block
  }

  override fun keys(): List<String> = entries.keys.toList().let { if (listsKeysBackwards) it.asReversed() else it }

  override fun get(key: String): String? = entries[key]

  override fun set(
    key: String,
    value: String,
  ) {
    countWrite()
    val sizeBefore = entries[key]?.let { key.length + it.length } ?: 0
    if (size - sizeBefore + key.length + value.length > limit) throw StorageFullException()
    entries[key] = value
  }

  override fun remove(key: String) {
    countWrite()
    entries.remove(key)
  }

  private fun countWrite() {
    writesUntilBlock -= 1
    if (writesUntilBlock == 0) block()
  }
}
