package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.storage.KeyValueStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** As the browser has it: what does not fit is not written, and the old value stays. */
private class PlayedLocalStorage(
  private val quota: Int,
) : KeyValueStore {
  val values = mutableMapOf<String, String>()

  override fun getString(
    key: String,
    defaultValue: String?,
  ): String? = values[key] ?: defaultValue

  override fun putString(
    key: String,
    value: String,
  ) {
    check((values - key).entries.sumOf { it.key.length + it.value.length } + key.length + value.length <= quota) { "QuotaExceededError" }
    values[key] = value
  }

  override fun remove(key: String) {
    values.remove(key)
  }
}

class WebDocumentsTest {
  private val storage = PlayedLocalStorage(quota = 40)
  private val documents = WebDocuments(storage)

  @Test
  fun `when the queue and the document of Offline are written then another instance reads them`() =
    runTest {
      documents.write(DocumentName.QUEUE, "one")
      documents.write(DocumentName.OFFLINE, "two")
      documents.write(DocumentName.QUEUE, "")

      assertEquals(mapOf("queue" to "", "offline" to "two"), storage.values.toMap())
      assertEquals("", WebDocuments(storage).read(DocumentName.QUEUE))
      assertEquals("two", WebDocuments(storage).read(DocumentName.OFFLINE))

      documents.delete(DocumentName.QUEUE)
      assertNull(WebDocuments(storage).read(DocumentName.QUEUE))
      assertEquals(setOf("offline"), storage.values.keys.toSet())
    }

  @Test
  fun `when the cache is written then it lives as long as the page and takes no room in the storage`() =
    runTest {
      listOf(DocumentName.HABITS, DocumentName.THOUGHTS).forEach { name ->
        documents.write(name, "a text that is longer than all the room in the storage")

        assertEquals("a text that is longer than all the room in the storage", documents.read(name))
        assertNull(WebDocuments(storage).read(name))
        documents.delete(name)
        assertNull(documents.read(name))
      }
      assertEquals(emptyMap(), storage.values.toMap())
    }

  @Test
  fun `when a text has half a character then the write throws because the server could not get it as it is`() =
    runTest {
      documents.write(DocumentName.QUEUE, "old")

      assertFailsWith<CharacterCodingException> { documents.write(DocumentName.QUEUE, "half \uD83C") }

      assertEquals("old", documents.read(DocumentName.QUEUE))
    }

  @Test
  fun `when the storage is full then the write throws and the old text stays`() =
    runTest {
      documents.write(DocumentName.OFFLINE, "short")

      assertFailsWith<IllegalStateException> { documents.write(DocumentName.OFFLINE, "long ".repeat(9)) }

      assertEquals("short", documents.read(DocumentName.OFFLINE))
    }
}
