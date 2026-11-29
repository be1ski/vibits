package space.be1ski.vibits.feature.memos.data.internal

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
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
  fun `when only the message has an offset then the rewritten error keeps that offset`() {
    val error = SerializationException("Unexpected JSON token at offset 7: Expected quotation mark, but had 'X' instead").withoutInput()

    assertEquals("Offline storage cannot be decoded at offset 7", error.message)
    assertNull(error.cause)
  }
}
