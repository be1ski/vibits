package space.be1ski.vibits.feature.journal.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.journal.domain.JournalView
import space.be1ski.vibits.feature.journal.domain.OFFLINE_OWNER
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.unreadView
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertSame

@OptIn(ExperimentalCoroutinesApi::class)
class JournalsImplTest {
  private val online = FakeJournalRepository(unreadView.copy(owner = "account-1"))
  private val offline = FakeJournalRepository(unreadView.copy(owner = "offline"))
  private val demos = mutableListOf<FakeJournalRepository>()

  private fun TestScope.journals(mode: AppMode) =
    JournalsImpl(
      online,
      offline,
      demo = { FakeJournalRepository(unreadView.copy(owner = "demo ${demos.size + 1}")).also { demos += it } },
      scope = backgroundScope,
      initialMode = mode,
    )

  @Test
  fun `when the app starts then the journal of its mode is there and nothing is read before it is entered`() =
    runTest {
      assertSame(online, journals(AppMode.NOT_SELECTED).current.value)
      assertSame(online, journals(AppMode.ONLINE).current.value)
      assertSame(offline, journals(AppMode.OFFLINE).current.value)
      assertSame(journals(AppMode.DEMO).current.value, demos.single())
      runCurrent()

      assertEquals(emptyList(), (demos + online + offline).flatMap { it.calls })
    }

  @Test
  fun `when a mode is entered then its journal is there at once and is read once`() =
    runTest {
      val journals = journals(AppMode.NOT_SELECTED)

      journals.enter(AppMode.OFFLINE)
      assertSame(offline, journals.current.value)
      runCurrent()

      assertEquals(listOf("synchronize"), offline.calls)
      assertEquals(emptyList(), online.calls)
    }

  @Test
  fun `when Online is entered from Online then it is read once more`() =
    runTest {
      val journals = journals(AppMode.ONLINE)
      journals.enter(AppMode.ONLINE)
      runCurrent()
      journals.enter(AppMode.ONLINE)
      runCurrent()

      assertSame(online, journals.current.value)
      assertEquals(listOf("synchronize", "synchronize"), online.calls)
    }

  @Test
  fun `when Demo is entered twice then it is two journals`() =
    runTest {
      val journals = journals(AppMode.NOT_SELECTED)
      journals.enter(AppMode.DEMO)
      val first = journals.current.value
      journals.enter(AppMode.DEMO)
      runCurrent()

      assertNotSame(first, journals.current.value)
      assertEquals(listOf(listOf("synchronize"), listOf("synchronize")), demos.map { it.calls })
    }

  @Test
  fun `when the document is deleted right after Offline was entered then it stays gone`() =
    runTest {
      val documents = FakeDocuments()
      val offline = LocalJournal(documents, OFFLINE_OWNER, asksConflicts = true)
      offline.synchronize()
      val journals = JournalsImpl(online, offline, demo = { error("no Demo here") }, backgroundScope, AppMode.NOT_SELECTED)

      journals.enter(AppMode.OFFLINE)
      offline.delete()
      runCurrent()

      assertFalse(offline.send(DeleteThought("c", "t", base = "text"), "offline"))
      assertFalse(offline.view.value.loaded)
      assertEquals(emptyMap(), documents.texts)
    }

  @Test
  fun `when a journal that was left shows something then it does not reach who reads the current one`() =
    runTest {
      val journals = journals(AppMode.ONLINE)
      val seen = mutableListOf<JournalView>()
      backgroundScope.launch { journals.current.flatMapLatest { it.view }.toList(seen) }
      runCurrent()

      journals.enter(AppMode.OFFLINE)
      online.view.value = unreadView.copy(owner = "account-1", loaded = true)
      runCurrent()
      online.view.value = unreadView.copy(owner = "account-2", loaded = true)
      runCurrent()

      assertEquals(listOf("account-1", "offline"), seen.map { it.owner })
      assertEquals(listOf(false, false), seen.map { it.loaded })
    }
}
