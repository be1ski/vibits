package space.be1ski.vibits.feature.feed.presentation.effect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Command
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_CHANGED
import space.be1ski.vibits.feature.feed.presentation.THOUGHT_DELETED
import space.be1ski.vibits.feature.feed.presentation.TOO_LONG
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.entry
import space.be1ski.vibits.feature.feed.presentation.heldDeletion
import space.be1ski.vibits.feature.feed.presentation.heldEdit
import space.be1ski.vibits.feature.feed.presentation.heldMarks
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.Unsent
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FeedWriteEffectHandlerTest {
  private val milk = thought("Buy milk", "2027-01-05T08:00:00Z", id = "milk")
  private val online = FakeJournalRepository()
  private val offline = FakeJournalRepository()
  private val journals = FakeJournals({ if (it == AppMode.OFFLINE) offline else online })
  private var lastId = 0
  private val newId = NewId { "id ${++lastId}" }
  private val clock =
    object : Clock {
      override fun now() = Instant.parse("2027-01-05T10:00:00.987Z")
    }
  private val handler = FeedWriteEffectHandler(journals, newId, clock)

  @Test
  fun `when a thought is created then it has an id of its own and the whole second of now`() =
    runTest {
      val answers = handler(FeedEffect.CreateThought("Buy bread", "account", 4)).toList()

      val command = PutThought("id 1", thought = "id 2", text = "Buy bread", writtenAt = moment("2027-01-05T10:00:00Z"), base = null)
      assertEquals(listOf<Pair<Command, String?>>(command to "account"), online.sent)
      assertEquals(listOf<FeedAction>(FeedAction.Crud.ThoughtSaved(4)), answers)
    }

  @Test
  fun `when a thought is edited then the command carries its moment and the text it was opened on`() =
    runTest {
      val answers = handler(FeedEffect.UpdateThought(milk, "Oat milk", "account", 4)).toList()

      val command = PutThought("id 1", thought = "milk", text = "Oat milk", writtenAt = milk.writtenAt, base = "Buy milk")
      assertEquals(listOf<Pair<Command, String?>>(command to "account"), online.sent)
      assertEquals(listOf<FeedAction>(FeedAction.Crud.ThoughtSaved(4)), answers)
    }

  @Test
  fun `when a thought is deleted then the command carries the text of the question`() =
    runTest {
      val answers = handler(FeedEffect.DeleteThought(milk, "account")).toList()

      val command = DeleteThought("id 1", thought = "milk", base = "Buy milk")
      assertEquals(listOf<Pair<Command, String?>>(command to "account"), online.sent)
      assertEquals(listOf<FeedAction>(FeedAction.Crud.ThoughtDeleted("milk", "account")), answers)
    }

  @Test
  fun `when a change is not written then the answer says which one failed`() =
    runTest {
      online.isWritten = false
      val failures =
        listOf(
          FeedEffect.CreateThought("Buy bread", "account", 4) to FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 4, "account"),
          FeedEffect.UpdateThought(milk, "Oat milk", "account", 5) to FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 5, "account"),
          FeedEffect.DeleteThought(milk, "account") to FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null, "account"),
        )
      failures.forEach { (effect, failure) -> assertEquals(listOf<FeedAction>(failure), handler(effect).toList()) }
    }

  @Test
  fun `when the first change is held back then the second waits for it`() =
    runTest {
      val background = UnconfinedTestDispatcher(testScheduler)
      val gate = CompletableDeferred<Unit>()
      online.gate = gate
      backgroundScope.launch(background) { handler(FeedEffect.UpdateThought(milk, "Oat milk", "account", 1)).collect {} }
      online.gate = CompletableDeferred(Unit)
      backgroundScope.launch(background) { handler(FeedEffect.DeleteThought(milk, "account")).collect {} }
      assertEquals(emptyList(), online.sent)

      gate.complete(Unit)

      assertEquals(
        listOf(
          PutThought("id 1", thought = "milk", text = "Oat milk", writtenAt = milk.writtenAt, base = "Buy milk"),
          DeleteThought("id 2", thought = "milk", base = "Buy milk"),
        ),
        online.sent.map { it.first },
      )
    }

  @Test
  fun `when the mode has changed before a change starts then it goes to the new journal with the old owner`() =
    runTest {
      journals.enter(AppMode.OFFLINE)

      handler(FeedEffect.DeleteThought(milk, "account")).toList()

      assertEquals(emptyList(), online.sent)
      assertEquals(listOf<String?>("account"), offline.sent.map { it.second })
    }

  // region Held changes

  private fun holds(vararg unsent: Unsent) {
    online.view.value = unreadView.copy(owner = "account", unsent = unsent.toList(), loaded = true)
  }

  @Test
  fun `when mine is kept then the same command with a new id and the text of now takes the place of the entry`() =
    runTest {
      holds(heldEdit.entry(THOUGHT_CHANGED), heldDeletion.entry(THOUGHT_CHANGED))

      val answers = handler(FeedEffect.KeepMine("edit", "account")).toList() + handler(FeedEffect.KeepMine("deletion", "account")).toList()

      assertEquals(emptyList(), answers)
      assertEquals(listOf("replace edit", "replace deletion"), online.calls)
      assertEquals(
        listOf(heldEdit.copy(id = "id 1", base = "Soy milk"), heldDeletion.copy(id = "id 2", base = "Soy milk")),
        online.sent.map { it.first },
      )
    }

  @Test
  fun `when mine cannot be kept then nothing is replaced`() =
    runTest {
      holds(heldEdit.entry(THOUGHT_DELETED), heldMarks.entry(TOO_LONG))

      val answers = listOf("edit", "marks", "gone").flatMap { handler(FeedEffect.KeepMine(it, "account")).toList() }

      assertEquals(emptyList(), answers)
      assertEquals(emptyList(), online.calls)
    }

  @Test
  fun `when the text of a held change is edited then the new one keeps its base and its moment`() =
    runTest {
      holds(heldEdit.entry(TOO_LONG))

      val answers = handler(FeedEffect.UpdateHeldThought("edit", "Milk", "account", 4)).toList()

      assertEquals(listOf("replace edit"), online.calls)
      assertEquals(listOf<Command>(heldEdit.copy(id = "id 1", text = "Milk")), online.sent.map { it.first })
      assertEquals(listOf<FeedAction>(FeedAction.Crud.ThoughtSaved(4)), answers)
    }

  @Test
  fun `when the edited entry has left the queue or is not refused for its text any more then the save fails`() =
    runTest {
      val others = listOf(heldEdit.entry(error = null), heldEdit.entry(THOUGHT_DELETED), heldEdit.entry(THOUGHT_CHANGED))
      (others + heldMarks.entry(TOO_LONG)).forEach { entry ->
        holds(entry)

        val answers = handler(FeedEffect.UpdateHeldThought("edit", "Milk", "account", 4)).toList()

        assertEquals(listOf<FeedAction>(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 4, "account")), answers)
      }
      assertEquals(emptyList(), online.calls)
    }

  @Test
  fun `when a replacement is not written then the answer says so`() =
    runTest {
      online.isWritten = false

      holds(heldEdit.entry(THOUGHT_CHANGED))
      val kept = handler(FeedEffect.KeepMine("edit", "account")).toList()
      holds(heldEdit.entry(TOO_LONG))
      val edited = handler(FeedEffect.UpdateHeldThought("edit", "Milk", "account", 4)).toList()

      assertEquals(listOf<FeedAction>(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, null, "account")), kept)
      assertEquals(listOf<FeedAction>(FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 4, "account")), edited)
    }

  @Test
  fun `when held changes are sent again or discarded then the journal gets each of them`() =
    runTest {
      val answers =
        handler(FeedEffect.SendAgain("edit")).toList() + handler(FeedEffect.Discard(listOf("marks", "deletion"))).toList()

      assertEquals(emptyList(), answers)
      assertEquals(listOf("sendAgain edit", "discard marks", "discard deletion"), online.calls)
    }

  @Test
  fun `when a change is held back then the answer to a held one waits for it`() =
    runTest {
      val background = UnconfinedTestDispatcher(testScheduler)
      online.gate = CompletableDeferred()
      backgroundScope.launch(background) { handler(FeedEffect.DeleteThought(milk, "account")).collect {} }
      backgroundScope.launch(background) { handler(FeedEffect.Discard(listOf("edit"))).collect {} }
      assertEquals(emptyList(), online.calls)

      online.gate.complete(Unit)

      assertEquals(listOf("discard edit"), online.calls)
    }

  // endregion
}
