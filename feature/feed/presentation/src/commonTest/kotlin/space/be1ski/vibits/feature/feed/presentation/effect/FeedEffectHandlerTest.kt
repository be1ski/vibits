package space.be1ski.vibits.feature.feed.presentation.effect

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.feed.presentation.action.FeedAction
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.NewId
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.SyncState
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeJournals
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class FeedEffectHandlerTest {
  private val now = Instant.parse("2027-01-05T10:00:00Z")
  private val clock =
    object : Clock {
      override fun now() = this@FeedEffectHandlerTest.now
    }
  private val idle = unreadView.copy(state = SyncState.Idle, owner = "account", loaded = true)
  private val online = FakeJournalRepository(idle)
  private val offline = FakeJournalRepository(idle.copy(owner = OFFLINE_OWNER))
  private val journals = FakeJournals({ if (it == AppMode.OFFLINE) offline else online })
  private val handler = FeedEffectHandler(journals, clock, FeedWriteEffectHandler(journals, NewId { "id" }, clock))

  private fun TestScope.observedViews(): List<JournalView> {
    val views = mutableListOf<JournalView>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      handler(FeedEffect.ObserveJournal).collect { views += (it as FeedAction.Loading.ViewChanged).view }
    }
    return views
  }

  @Test
  fun `when the view changes then it is reported`() =
    runTest {
      val views = observedViews()
      val running = idle.copy(state = SyncState.Running)
      online.view.value = running

      assertEquals(listOf(idle, running), views)
    }

  @Test
  fun `when the app enters another mode then only the journal of that mode is reported`() =
    runTest {
      val views = observedViews()
      journals.enter(AppMode.OFFLINE)
      online.view.value = idle.copy(state = SyncState.NoConnection)
      val changed = offline.view.value.copy(loaded = false)
      offline.view.value = changed

      assertEquals(listOf(idle, idle.copy(owner = OFFLINE_OWNER), changed), views)
    }

  @Test
  fun `when a pass is asked for then it starts in the journal of the mode`() =
    runTest {
      journals.enter(AppMode.OFFLINE)

      assertTrue(handler(FeedEffect.Synchronize).toList().isEmpty())
      assertEquals(listOf("synchronize"), offline.calls)
      assertEquals(emptyList(), online.calls)
    }

  @Test
  fun `when the app resumes then a pass starts only without a running one and 60 seconds after the last`() =
    runTest {
      val cases =
        listOf(
          idle.copy(passEndedAt = null) to true,
          idle.copy(passEndedAt = now - 60.seconds) to true,
          idle.copy(passEndedAt = now - 59.seconds) to false,
          idle.copy(passEndedAt = now) to false,
          // The clock was set back: without a pass now it could take hours until the next one
          idle.copy(passEndedAt = now + 1.seconds) to true,
          idle.copy(passEndedAt = now - 60.seconds, state = SyncState.Running) to false,
          idle.copy(passEndedAt = now - 59.seconds, state = SyncState.NoConnection) to false,
          idle.copy(passEndedAt = now - 60.seconds, state = SyncState.NoConnection, loaded = false) to true,
        )
      cases.forEach { (view, isStarted) ->
        online.calls.clear()
        online.view.value = view

        handler(FeedEffect.SynchronizeAfterResume).toList()

        assertEquals(if (isStarted) listOf("synchronize") else emptyList(), online.calls, "$view")
      }
    }

  @Test
  fun `when a pass runs for long then a write does not wait for it`() =
    runTest {
      online.gate = CompletableDeferred()
      backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { handler(FeedEffect.Synchronize).collect {} }
      journals.enter(AppMode.OFFLINE)

      handler(FeedEffect.CreateThought("Buy milk", OFFLINE_OWNER, 1)).toList()

      assertEquals(1, offline.sent.size)
    }
}
