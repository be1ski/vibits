package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.OfflineFirstMemosRepository
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.dayMarks
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Instant

/** The editor of a day over the repository and the queue of Online mode. */
@OptIn(ExperimentalCoroutinesApi::class)
class DayEditorSavesTest {
  private val date = LocalDate(2026, 12, 30)
  private val december = Instant.parse("2026-12-30T08:00:00Z")
  private val savedMarks = mutableListOf<Map<HabitTag, IsSelected>?>()
  private val fakeQueue = FakeSyncQueueRepository()
  private val queue =
    object : SyncQueueRepository by fakeQueue {
      override suspend fun addOperation(operation: SyncOperation) {
        savedMarks += operation.dayMarks()?.marks
        fakeQueue.addOperation(operation)
      }
    }

  @Test
  fun `when a mark is cleared and saved, then set and saved before the first write is done then it is on`() {
    val cleared = mapOf("#habits/gym" to false)
    val set = mapOf("#habits/gym" to true)
    assertGymStaysOn("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n", expectedSaves = listOf(cleared, set))
  }

  @Test
  fun `when the only mark is cleared and saved, then set and saved before the first write is done then nothing is asked or queued`() =
    assertGymStaysOn("#habits/daily 2026-12-30\n\n#habits/gym\n", expectedSaves = emptyList())

  private fun assertGymStaysOn(
    dayText: String,
    expectedSaves: List<Map<HabitTag, IsSelected>>,
  ) = runTest {
    val stored = Memo(name = "memos/day", content = dayText, createTime = december, updateTime = december)
    val firstWrite = CompletableDeferred<Unit>()
    val transaction =
      object : LocalTransaction {
        override suspend fun <R> invoke(block: suspend () -> R): R {
          firstWrite.await()
          return block()
        }
      }
    val repository = OfflineFirstMemosRepository(FakeMemoCache(listOf(stored)), queue, LocalWrites(transaction))
    val otherMemos = FakeMemosRepository()
    val dependencies =
      HabitsDependencies(
        memosRepository = otherMemos,
        buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
        saveDailyHabitMemo = SaveDailyHabitMemoUseCase(otherMemos, repository::queueMarks),
        saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(otherMemos),
      )
    val editor = createHabitsFeature(dependencies, onRefresh = {})
    editor.launchIn(backgroundScope)

    editor.send(assertNotNull(openDayAction(emptyList(), date, listOf(stored), clickedMemo = null)))
    listOf(false, true).forEach { isSelected ->
      editor.send(HabitsAction.Editor.ToggleHabit("#habits/gym", isSelected))
      editor.send(HabitsAction.Editor.ConfirmEditor)
      runCurrent()
    }
    assertEquals(emptyList(), savedMarks.toList())
    firstWrite.complete(Unit)
    runCurrent()

    assertEquals(dayText, repository.getCachedMemos().single().content)
    assertEquals(expectedSaves, savedMarks.toList())
    assertEquals(expectedSaves.takeLast(1), fakeQueue.operations.map { it.dayMarks()?.marks })
    assertNull(editor.state.value.editorDay)
    assertNull(editor.state.value.deleteConfirmation)
  }
}
