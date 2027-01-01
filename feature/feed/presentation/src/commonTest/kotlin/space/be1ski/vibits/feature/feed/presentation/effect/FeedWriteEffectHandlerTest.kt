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
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.feed.presentation.state.WriteFailure
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.journal.domain.test.thought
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
      assertEquals(listOf<FeedAction>(FeedAction.Crud.ThoughtDeleted("milk")), answers)
    }

  @Test
  fun `when a change is not written then the answer says which one failed`() =
    runTest {
      online.isWritten = false
      val failures =
        listOf(
          FeedEffect.CreateThought("Buy bread", "account", 4) to FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 4),
          FeedEffect.UpdateThought(milk, "Oat milk", "account", 5) to FeedAction.Crud.OperationFailed(WriteFailure.SAVE, 5),
          FeedEffect.DeleteThought(milk, "account") to FeedAction.Crud.OperationFailed(WriteFailure.DELETE, null),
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
}
