package space.be1ski.vibits.feature.homescreen.di

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.contract.DeleteEvent
import space.be1ski.vibits.contract.DeleteHabitList
import space.be1ski.vibits.contract.DeleteThought
import space.be1ski.vibits.contract.EventFields
import space.be1ski.vibits.contract.Habit
import space.be1ski.vibits.contract.Mark
import space.be1ski.vibits.contract.PutHabitList
import space.be1ski.vibits.contract.PutThought
import space.be1ski.vibits.contract.SetMarks
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.habits.domain.listedHabits
import space.be1ski.vibits.feature.habits.domain.newHabitId
import space.be1ski.vibits.feature.journal.domain.test.moment
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeStatefulMemosRepository
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant

class MemosJournalTest {
  private val noon = Instant.parse("2027-01-04T12:00:00Z")
  private val now = moment("2027-01-05T08:00:00Z")
  private val date = LocalDate(2027, 1, 5)
  private val gym = Habit("gym", "Gym", "#4CAF50")
  private val read = Habit("read", "Read", "#2196F3")
  private val list = Memo("memos/list", "#habits/config\n\nGym | #habits/gym | #4CAF50\n", createTime = noon)
  private val otherList = Memo("memos/other", "#habits/config\n\nGym | #habits/gym | #4CAF50\n", createTime = noon)
  private val thought = Memo("memos/thought", "Same words", createTime = noon)
  private val twin = Memo("memos/twin", "Same words", createTime = noon)
  private val memos = FakeMemosRepository().apply { cachedMemosResult = listOf(otherList, list, twin, thought) }

  private val marks = SetMarks("c", date, listOf(Mark("gym", done = true)))
  private val newList = PutHabitList("c", "new", since = now, habits = listOf(gym, read), base = listOf(gym))
  private val listEdit = PutHabitList("c", "list", since = null, habits = listOf(gym, read), base = listOf(gym))
  private val listDeletion = DeleteHabitList("c", "list", base = listOf(gym))
  private val newThought = PutThought("c", "new", "Rain", writtenAt = now, base = null)
  private val thoughtEdit = PutThought("c", "thought", "Other words", writtenAt = moment("2027-01-04T12:00:00Z"), base = "Same words")
  private val thoughtDeletion = DeleteThought("c", "thought", base = "Same words")
  private val allCommands = listOf(marks, newList, listEdit, listDeletion, newThought, thoughtEdit, thoughtDeletion)

  // What each command does

  @Test
  fun `when marks are set then the old code writes them under their tags and asks nothing`() =
    runTest {
      val stored = Memo("memos/day", "#habits/daily 2027-01-05\n\n#habits/gym\n", createTime = noon)
      val store = FakeStatefulMemosRepository(stored)
      val journal = journal(store)

      assertTrue(journal.send(SetMarks("c1", date, listOf(Mark("gym", done = false), Mark("read", done = true))), "offline"))
      assertEquals(listOf("#habits/daily 2027-01-05\n\n#habits/read\n"), store.memos.map { it.content })

      assertTrue(journal.send(SetMarks("c2", date, listOf(Mark("read", done = false))), "offline"))
      assertEquals(emptyList(), store.memos)
    }

  @Test
  fun `when the marks stand there already then nothing is written and the change is done`() =
    runTest {
      val store = FakeStatefulMemosRepository(Memo("memos/day", "#habits/daily 2027-01-05\n\n#habits/gym\n", createTime = noon))

      assertTrue(journal(store).send(marks, "offline"))

      assertEquals(0, store.updateMemoCalls + store.createMemoCalls)
    }

  @Test
  fun `when a list is new then its memo is created`() =
    runTest {
      assertTrue(journal().send(newList, "offline"))

      assertEquals("#habits/config\n\nGym | #habits/gym | #4CAF50\nRead | #habits/read | #2196F3\n", memos.lastCreatedContent)
      assertEquals(0, memos.updateMemoCalls)
    }

  @Test
  fun `when a list is edited then the memo with its id changes`() =
    runTest {
      assertTrue(journal().send(listEdit, "offline"))

      assertEquals(list to "#habits/config\n\nGym | #habits/gym | #4CAF50\nRead | #habits/read | #2196F3\n", memos.lastUpdate)
      assertEquals(0, memos.createMemoCalls)
    }

  @Test
  fun `when a list is deleted then the memo with its id goes`() =
    runTest {
      assertTrue(journal().send(listDeletion, "offline"))

      assertEquals(list, memos.lastDelete)
    }

  @Test
  fun `when a list changed after the opening or is gone then it is not touched`() =
    runTest {
      val changed = list.copy(content = "#habits/config\n\nGym | #habits/gym | #4CAF50\nRun | #habits/run | #4CAF50\n")
      listOf(listOf(otherList, changed), listOf(otherList)).forEach { stored ->
        memos.cachedMemosResult = stored

        assertFalse(journal().send(listEdit, "offline"))
        assertFalse(journal().send(listDeletion, "offline"))
      }
      assertEquals(0, writes())
    }

  @Test
  fun `when an old id with a bar would be read back as another one then the list is not written`() =
    runTest {
      val old = listOf(Habit("Gym_|_|_#2196F3", "Gym", "#4CAF50"))
      memos.cachedMemosResult = listOf(list.copy(content = "#habits/config\n\n"))

      assertFalse(journal().send(newList.copy(habits = old), "offline"))
      assertFalse(journal().send(listEdit.copy(habits = old, base = emptyList()), "offline"))

      assertEquals(0, writes())
    }

  @Test
  fun `when names have bars and hashes or an old id is empty then the list is written and its ids are read back`() =
    runTest {
      val names = listOf("Gym | evening", "| Gym", "Gym |", "|", "#", "#habits/gym", "a # b", "#2196F3", "Gym | #2196F3")
      val habits =
        names.fold(listOf(Habit("", "Reading", "#2196F3"))) { all, name ->
          all +
            Habit(newHabitId(name, all.map { it.id }.toSet()), name, "#4CAF50")
        }

      habits.forEach { habit -> assertTrue(journal().send(newList.copy(habits = listOf(habit)), "offline"), "$habit") }
      assertTrue(journal().send(newList.copy(habits = habits), "offline"))
      assertEquals(habits.map { it.id }, listedHabits(Memo(content = memos.lastCreatedContent)).map { it.id })
    }

  @Test
  fun `when an empty list became another record after the opening then it is not touched`() =
    runTest {
      listOf("Same words", "#habits/daily 2027-01-05\n\n#habits/gym\n").forEach { content ->
        memos.cachedMemosResult = listOf(list.copy(content = content))

        assertFalse(journal().send(listEdit.copy(base = emptyList()), "offline"))
        assertFalse(journal().send(listDeletion.copy(base = emptyList()), "offline"))
      }
      assertEquals(0, writes())
    }

  @Test
  fun `when a thought is new then it is created`() =
    runTest {
      assertTrue(journal().send(newThought, "offline"))

      assertEquals("Rain", memos.lastCreatedContent)
    }

  @Test
  fun `when a thought is edited or deleted then the one with its id goes on with the text it was opened on`() =
    runTest {
      memos.cachedMemosResult = listOf(twin, thought.copy(content = "Words of another device"))

      assertTrue(journal().send(thoughtEdit, "offline"))
      assertEquals(thought to "Other words", memos.lastUpdate)

      assertTrue(journal().send(thoughtDeletion, "offline"))
      assertEquals(thought, memos.lastDelete)
    }

  @Test
  fun `when the thought is gone then its change is not kept`() =
    runTest {
      memos.cachedMemosResult = listOf(twin)

      assertFalse(journal().send(thoughtEdit, "offline"))
      assertFalse(journal().send(thoughtDeletion, "offline"))
      assertEquals(0, writes())
    }

  @Test
  fun `when a command is about an elapsed habit then nothing is kept`() =
    runTest {
      assertFalse(journal().send(DeleteEvent("c", "haircut", at = now, base = EventFields(note = null)), "offline"))

      assertEquals(0, writes())
    }

  // Whose journal

  @Test
  fun `when the change was made on another journal then nothing is written`() =
    runTest {
      val owners = listOf("demo", "online", "https://memos.example users/alice", null)
      owners.forEach { owner ->
        allCommands.forEach { assertFalse(journal().send(it, owner), "$owner: $it") }
      }
      assertEquals(0, memos.cachedMemosCalls + writes())
    }

  @Test
  fun `when no mode is chosen then the journal has no owner and takes no change`() =
    runTest {
      val journal = journal(mode = AppMode.NOT_SELECTED)

      assertEquals(null, journal.ownerIn(AppMode.NOT_SELECTED))
      listOf(null, "online").forEach { assertFalse(journal.send(newList, it)) }
    }

  @Test
  fun `when the mode or the account is another one then so is the owner`() {
    val accounts = FakeOnlineAccountStore()
    val journal = journal(accounts = accounts)

    assertEquals("offline", journal.ownerIn(AppMode.OFFLINE))
    assertEquals("demo", journal.ownerIn(AppMode.DEMO))
    assertEquals("online", journal.ownerIn(AppMode.ONLINE))
    val signedIn = listOf("https://a.example" to "users/alice", "https://a.example" to "users/bob", "https://b.example" to "users/alice")
    val owners =
      signedIn.map { (url, user) ->
        accounts.save(OnlineAccount(url, ServerUser(user, createTime = null)))
        journal.ownerIn(AppMode.ONLINE)
      }
    assertEquals(listOf("https://a.example users/alice", "https://a.example users/bob", "https://b.example users/alice"), owners)
  }

  @Test
  fun `when a user of the same name was made anew then the owner is another one`() {
    val accounts = FakeOnlineAccountStore()
    val journal = journal(accounts = accounts)
    val owners =
      listOf("2026-01-01T00:00:00Z", "2027-01-01T00:00:00Z").map { created ->
        accounts.save(OnlineAccount("https://a.example", ServerUser("users/alice", createTime = Instant.parse(created))))
        journal.ownerIn(AppMode.ONLINE)
      }

    assertEquals(2, owners.distinct().size, "$owners")
  }

  @Test
  fun `when the account changed between the opening and the save then the change is not kept`() =
    runTest {
      val accounts = FakeOnlineAccountStore(OnlineAccount("https://a.example", ServerUser("users/alice", createTime = null)))
      val journal = journal(mode = AppMode.ONLINE, accounts = accounts)
      val owner = journal.ownerIn(AppMode.ONLINE)
      assertTrue(journal.send(newList, owner))

      accounts.save(OnlineAccount("https://a.example", ServerUser("users/bob", createTime = null)))

      assertFalse(journal.send(newList, owner))
      assertEquals(1, memos.createMemoCalls)
    }

  // Failures

  @Test
  fun `when the old code fails then the change is not kept and the log says so without what was written`() =
    runTest {
      val failure = Result.failure<Memo>(IllegalStateException("quoted #habits/gym"))
      memos.createMemoResult = failure
      memos.updateMemoResult = failure
      memos.deleteMemoResult = Result.failure(IllegalStateException("quoted #habits/gym"))

      allCommands.forEach { command ->
        Log.clear()

        assertFalse(journal().send(command, "offline"), "$command")

        assertTrue(Log.logs.any { it.level == LogLevel.ERROR && it.message.endsWith("IllegalStateException") }, "$command: ${Log.logs}")
        assertFalse("gym" in Log.export(), Log.export())
      }
    }

  @Test
  fun `when the second of two records of a date fails then the change is not kept although the first is written`() =
    runTest {
      val first = Memo("memos/first", "#habits/daily 2027-01-05\n\n#habits/gym\n", createTime = noon, updateTime = noon)
      val second = Memo("memos/second", "#habits/daily 2027-01-05\n\n#habits/gym\n#habits/read\n", createTime = noon)
      val store = FakeStatefulMemosRepository(first, second).apply { failingUpdate = "memos/second" }
      Log.clear()

      assertFalse(journal(store).send(SetMarks("c", date, listOf(Mark("gym", done = false))), "offline"))

      assertEquals("#habits/daily 2027-01-05\n\n", store.memos.single { it.name == "memos/first" }.content)
      assertTrue(Log.logs.any { it.level == LogLevel.ERROR })
    }

  @Test
  fun `when the caller is cancelled then that is no failed write`() =
    runTest {
      memos.createMemoResult = Result.failure(CancellationException("Closed"))

      assertFailsWith<CancellationException> { journal().send(newList, "offline") }
    }

  // Journals

  @Test
  fun `when a mode is entered then the journal stays the bridge`() {
    val bridge = journal()
    val journals = BridgeJournals(bridge)

    AppMode.entries.forEach { mode ->
      journals.enter(mode)
      assertSame(bridge, journals.current.value)
    }
  }

  private fun writes() = memos.createMemoCalls + memos.updateMemoCalls + memos.deleteMemoCalls

  private fun journal(
    repository: MemosRepository = memos,
    mode: AppMode = AppMode.OFFLINE,
    accounts: FakeOnlineAccountStore = FakeOnlineAccountStore(),
  ) = bridgeTo(repository, modes = FakeAppModeRepository(mode), accounts = accounts)
}
