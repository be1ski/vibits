package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MemoryDocumentsTest {
  @Test
  fun `when a text is written then it is read until it is deleted`() =
    runTest {
      val documents = MemoryDocuments()
      assertNull(documents.read(DocumentName.QUEUE))

      documents.write(DocumentName.QUEUE, "one")
      assertEquals("one", documents.read(DocumentName.QUEUE))
      assertNull(documents.read(DocumentName.OFFLINE))

      documents.delete(DocumentName.QUEUE)
      assertNull(documents.read(DocumentName.QUEUE))
    }
}
