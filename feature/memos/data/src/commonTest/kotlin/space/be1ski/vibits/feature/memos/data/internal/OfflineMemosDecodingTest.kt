package space.be1ski.vibits.feature.memos.data.internal

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemoDto
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class OfflineMemosDecodingTest {
  @OptIn(ExperimentalSerializationApi::class)
  private val json =
    Json {
      ignoreUnknownKeys = true
      exceptionsWithDebugInfo = false
    }

  @Test
  fun `when a memo text is an unquoted token then the error keeps only the offset`() {
    val error = assertFailsWith<SerializationException> { json.decodeOfflineMemos("""{"memos":[{"content":X}]}""") }

    assertEquals("Offline storage cannot be decoded at offset 21", error.message)
    assertNull(error.cause)
  }

  @Test
  fun `when the stored text is empty then the error has no offset`() {
    val error = assertFailsWith<SerializationException> { json.decodeOfflineMemos("") }

    assertEquals("Offline storage cannot be decoded", error.message)
    assertNull(error.cause)
  }

  @Test
  fun `when the stored text is an empty object then there are no memos`() {
    listOf("{}", "{\n}\n", "\t{\r\n\t}\r\n").forEach { stored ->
      assertEquals(OfflineMemosFileDto(memos = emptyList()), json.decodeOfflineMemos(stored), stored)
    }
  }

  @Test
  fun `when an empty object holds whitespace that JSON does not allow then it cannot be decoded`() {
    listOf("{\u00A0}", "\u001E{}").forEach { stored ->
      assertFailsWith<SerializationException>(stored) { json.decodeOfflineMemos(stored) }
    }
  }

  @Test
  fun `when an object has other keys but no memos then the error tells nothing of the content`() {
    val error =
      assertFailsWith<SerializationException> { json.decodeOfflineMemos("""{"version":2,"items":[{"text":"two years of notes"}]}""") }

    assertEquals("Offline storage cannot be decoded", error.message)
    assertNull(error.cause)
  }

  @Test
  fun `when an object has other keys beside memos then its memos are read`() {
    val decoded = json.decodeOfflineMemos("""{"version":2,"memos":[{"name":"memos/1","content":"Hello"}]}""")

    assertEquals(OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "Hello"))), decoded)
  }

  @Test
  fun `when only the message has an offset then the rewritten error keeps that offset`() {
    val error = SerializationException("Unexpected JSON token at offset 7: Expected quotation mark, but had 'X' instead").withoutInput()

    assertEquals("Offline storage cannot be decoded at offset 7", error.message)
    assertNull(error.cause)
  }
}
