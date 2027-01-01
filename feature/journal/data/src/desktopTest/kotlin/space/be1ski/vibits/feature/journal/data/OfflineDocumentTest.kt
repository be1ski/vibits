package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.Day
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.HabitList
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.Thought
import space.be1ski.vibits.feature.journal.domain.Journal
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.test.moment
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class OfflineDocumentTest {
  /**
   * The files are never edited, only new ones are added: such a document is the only copy of what somebody wrote, and every
   * later version has to read it. Should this fail after a change of the contract, the change needs a default value.
   */
  @Test
  fun `when the document was written by the first release then it is read whole`() =
    runTest {
      val reading = Habit("reading", "Reading", "#4CAF50")
      val water = Habit("water", "Вода 💧", "#2196F3")
      val expected =
        Journal(
          lists =
            listOf(
              HabitList("c5a0f6d2-3b1e-4e57-b0f4-2a9d7c6e1835", moment("2027-01-04T06:30:00Z"), listOf(reading)),
              HabitList("97b4e2f8-0d6c-4a31-9f5e-c8a1d7b3602e", moment("2027-01-05T09:00:00+07:00"), listOf(reading, water)),
            ),
          days =
            listOf(
              Day(LocalDate(2027, 1, 4), listOf(Mark("reading", done = true), Mark("water", done = false))),
              Day(LocalDate(2027, 1, 5), listOf(Mark("water", done = true))),
            ),
          thoughts =
            listOf(
              Thought("41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94", "Снег.\n\"Snow\"\t🌨", moment("2027-01-05T17:20:00Z"), hiddenContent = false),
            ),
        )
      val text = File("src/desktopTest/resources/offline-document-1.json").readText()
      val journal = LocalJournal(FakeDocuments(mutableMapOf(DocumentName.OFFLINE to text)), OFFLINE_OWNER, asksConflicts = true)

      journal.synchronize()

      assertEquals(expected, journal.view.value.journal)
    }
}
