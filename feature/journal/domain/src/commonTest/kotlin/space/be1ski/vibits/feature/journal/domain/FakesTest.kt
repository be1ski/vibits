package space.be1ski.vibits.feature.journal.domain

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.FakeServerCheck
import space.be1ski.vibits.feature.journal.domain.test.moment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class FakesTest {
  @Test
  fun `when a mode is entered then its journal is the current one`() {
    val online = FakeJournalRepository()
    val demos = List(2) { FakeJournalRepository() }
    val unused = mapOf(AppMode.ONLINE to listOf(online).iterator(), AppMode.DEMO to demos.iterator())
    val journals = FakeJournals({ mode -> unused.getValue(mode).next() })
    assertSame(online, journals.current.value)

    demos.forEach { demo ->
      journals.enter(AppMode.DEMO)
      assertSame(demo, journals.current.value)
    }
  }

  @Test
  fun `when a journal shows an account then its commands and its count are kept under it`() =
    runTest {
      val command = DeleteThought("command-1", "thought-1", base = "The river was high today.")
      val unsent = Unsent(command, moment("2027-01-05T08:00:00Z"), error = null)
      val journal = FakeJournalRepository(unreadView.copy(owner = "account-1", unsent = listOf(unsent)))

      journal.replace("command-0", command)

      assertEquals(listOf<Pair<Command, String?>>(command to "account-1"), journal.sent)
      assertEquals(listOf("replace command-0"), journal.calls)
      assertEquals(Kept("account-1", unsent = 1), journal.kept())
    }

  @Test
  fun `when a server is checked then the answer is the one that was set`() =
    runTest {
      val meta = Meta(api = 1, server = "1.0.0", storage = "ok", account = "account-1", memos = "26.11.3")
      val answers =
        listOf(
          Checked.Ready(meta),
          Checked.StorageDown("busy"),
          Checked.UnknownKey,
          Checked.NoServer,
          Checked.HttpsRequired,
        )
      val check = FakeServerCheck()

      assertEquals(
        answers,
        answers.map {
          check.result = it
          check.check("https://vibits.example", "key")
        },
      )
      assertEquals(List(answers.size) { "https://vibits.example" to "key" }, check.asked)
    }
}
