package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.feature.journal.domain.DEMO_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DemoDocumentsTest {
  private val today = LocalDate(2027, 1, 5)

  private fun demo() = LocalJournal(demoDocuments(today, TimeZone.UTC), DEMO_OWNER, asksConflicts = false)

  @Test
  fun `when Demo is entered then it shows the generated journal and every visit starts afresh`() =
    runTest {
      val first = demo()
      first.synchronize()
      assertEquals(SyncState.Idle, first.view.value.state)
      assertEquals(demoJournal(today, TimeZone.UTC), first.view.value.journal)

      assertTrue(first.send(DeleteThought("c", "demo_note_1", base = ""), "demo"))
      assertTrue(
        first.view.value.journal.thoughts
          .none { it.id == "demo_note_1" },
      )

      val second = demo()
      second.synchronize()
      assertTrue(
        second.view.value.journal.thoughts
          .any { it.id == "demo_note_1" },
      )
    }
}
