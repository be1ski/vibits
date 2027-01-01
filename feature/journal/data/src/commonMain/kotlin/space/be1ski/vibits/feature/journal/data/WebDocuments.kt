package space.be1ski.vibits.feature.journal.data

import space.be1ski.vibits.core.platform.storage.KeyValueStore

/** The cache lives as long as the page: the thoughts of some years do not fit into [storage], and the server has them. */
internal class WebDocuments(
  private val storage: KeyValueStore,
) : Documents {
  private val cache = MemoryDocuments()

  override suspend fun read(name: DocumentName): String? = if (name.isCache) cache.read(name) else storage.getString(name.storedName)

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) = if (name.isCache) cache.write(name, text) else storage.putString(name.storedName, text.whole())

  override suspend fun delete(name: DocumentName) = if (name.isCache) cache.delete(name) else storage.remove(name.storedName)

  /** The browser would keep half a character, the files of the other systems and the server do not take one. */
  private fun String.whole(): String = encodeToByteArray(throwOnInvalidSequence = true).decodeToString()

  private val DocumentName.isCache: Boolean get() = this == DocumentName.HABITS || this == DocumentName.THOUGHTS
}
