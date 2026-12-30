package space.be1ski.vibits.feature.homescreen.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.di.HabitsDependencies
import space.be1ski.vibits.feature.habits.di.createHabitsFeature
import space.be1ski.vibits.feature.habits.domain.model.HabitConfig
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.HabitsConfigEntry
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.usecase.BuildActivityDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.BuildDayDataUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.habits.domain.usecase.SaveHabitsConfigMemoUseCase
import space.be1ski.vibits.feature.habits.presentation.action.HabitsAction
import space.be1ski.vibits.feature.habits.presentation.action.openDayAction
import space.be1ski.vibits.feature.habits.presentation.state.DeleteConfirmation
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
  private val habitSet =
    listOf(HabitsConfigEntry(date, listOf("gym", "read").map { HabitConfig("#habits/$it", it) }, Memo(name = "memos/config")))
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
  fun `when a mark is set again during the write that clears it then the clicks are ignored and it can be set after the answer`() =
    editorTest("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n") {
      clickAndSave(isSelected = false)
      clickAndSave(isSelected = true)
      assertEquals(emptyList(), savedMarks.toList())
      firstWrite.complete(Unit)
      runCurrent()

      assertEquals("#habits/daily 2026-12-30\n\n#habits/read\n", repository.getCachedMemos().single().content)
      assertEquals(listOf<Map<HabitTag, IsSelected>?>(mapOf("#habits/gym" to false)), savedMarks.toList())
      assertNull(editor.state.value.editorDay)

      open()
      clickAndSave(isSelected = true)

      assertEquals("#habits/daily 2026-12-30\n\n#habits/gym\n#habits/read\n", repository.getCachedMemos().single().content)
      assertEquals(listOf(mapOf("#habits/gym" to true)), fakeQueue.operations.map { it.dayMarks()?.marks })
      assertNull(editor.state.value.editorDay)
    }

  @Test
  fun `when the only mark is cleared and saved, then the question is cancelled and the mark set again then nothing is queued`() {
    val dayText = "#habits/daily 2026-12-30\n\n#habits/gym\n"
    editorTest(dayText) {
      clickAndSave(isSelected = false)
      firstWrite.complete(Unit)
      runCurrent()
      assertEquals(DeleteConfirmation.NOTHING_LEFT, editor.state.value.deleteConfirmation)

      editor.send(HabitsAction.Editor.CancelDelete)
      clickAndSave(isSelected = true)

      assertEquals(dayText, repository.getCachedMemos().single().content)
      assertEquals(emptyList(), savedMarks.toList())
      assertNull(editor.state.value.editorDay)
      assertNull(editor.state.value.deleteConfirmation)
    }
  }

  private fun editorTest(
    dayText: String,
    block: suspend EditorScope.() -> Unit,
  ) = runTest { EditorScope(this, dayText).block() }

  private inner class EditorScope(
    private val scope: TestScope,
    dayText: String,
  ) {
    val firstWrite = CompletableDeferred<Unit>()
    private val transaction =
      object : LocalTransaction {
        override suspend fun <R> invoke(block: suspend () -> R): R {
          firstWrite.await()
          return block()
        }
      }
    private val stored = Memo(name = "memos/day", content = dayText, createTime = december, updateTime = december)
    val repository = OfflineFirstMemosRepository(FakeMemoCache(listOf(stored)), queue, LocalWrites(transaction))
    private val otherMemos = FakeMemosRepository()
    val editor =
      createHabitsFeature(
        HabitsDependencies(
          memosRepository = otherMemos,
          buildActivityDataUseCase = BuildActivityDataUseCase(BuildDayDataUseCase()),
          saveDailyHabitMemo = SaveDailyHabitMemoUseCase(otherMemos, repository::queueMarks),
          saveHabitsConfigMemo = SaveHabitsConfigMemoUseCase(otherMemos),
        ),
        onRefresh = {},
      ).also { it.launchIn(scope.backgroundScope) }

    init {
      open(listOf(stored))
    }

    suspend fun open() = open(repository.getCachedMemos())

    private fun open(memos: List<Memo>) = editor.send(assertNotNull(openDayAction(habitSet, date, memos, clickedMemo = null)))

    fun clickAndSave(isSelected: Boolean) {
      editor.send(HabitsAction.Editor.ToggleHabit("#habits/gym", isSelected))
      editor.send(HabitsAction.Editor.ConfirmEditor)
      runCurrent()
    }

    fun runCurrent() = scope.runCurrent()
  }
}
