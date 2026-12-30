package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.WriteFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Clock

class MemosWriteEffectHandlerTest {
  private val testMemo =
    Memo(
      name = "memos/1",
      content = "test content",
      createTime = Clock.System.now(),
      updateTime = Clock.System.now(),
    )

  private fun createHandler(
    createMemoResult: Result<Memo> = Result.success(testMemo),
    updateMemoResult: Result<Memo> = Result.success(testMemo),
    deleteMemoResult: Result<String>? = null,
  ): MemosWriteEffectHandler {
    val repository = FakeMemosRepository()
    repository.createMemoResult = createMemoResult
    repository.updateMemoResult = updateMemoResult
    repository.deleteMemoResult = deleteMemoResult

    return MemosWriteEffectHandler(
      createMemo = CreateMemoUseCase(repository),
      updateMemo = UpdateMemoUseCase(repository),
      deleteMemo = DeleteMemoUseCase(repository),
    )
  }

  // ========== CreateMemo Tests ==========

  @Test
  fun `when CreateMemo succeeds then emits MemoCreated`() =
    runTest {
      val createdMemo = Memo(name = "memos/new", content = "new content")
      val handler = createHandler(createMemoResult = Result.success(createdMemo))

      val actions = handler(MemosEffect.CreateMemo("new content", 7)).toList()

      assertEquals(1, actions.size)
      assertIs<MemosAction.Crud.MemoCreated>(actions[0])
      val action = actions[0] as MemosAction.Crud.MemoCreated
      assertEquals("memos/new", action.memo.name)
      assertEquals("new content", action.memo.content)
      assertEquals(7, action.attemptId)
    }

  @Test
  fun `when CreateMemo fails then emits OperationFailed without the text of the exception`() =
    runTest {
      val handler = createHandler(createMemoResult = Result.failure(RuntimeException("No space left on device")))

      val actions = handler(MemosEffect.CreateMemo("content", 7)).toList()

      assertEquals(listOf<MemosAction>(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 7)), actions)
    }

  // ========== UpdateMemo Tests ==========

  @Test
  fun `when UpdateMemo succeeds then MemoUpdated has the updated memo and the name on the screen`() =
    runTest {
      val renamed = Memo(name = "memos/renamed", content = "updated content")
      val handler = createHandler(updateMemoResult = Result.success(renamed))

      val actions = handler(MemosEffect.UpdateMemo(Memo("memos/1", "test content"), "updated content", 8)).toList()

      assertEquals(listOf<MemosAction>(MemosAction.Crud.MemoUpdated(renamed, "memos/1", 8)), actions)
    }

  @Test
  fun `when UpdateMemo fails then emits OperationFailed without the text of the exception`() =
    runTest {
      val handler = createHandler(updateMemoResult = Result.failure(RuntimeException("No space left on device")))

      val actions = handler(MemosEffect.UpdateMemo(Memo("memos/1", "test content"), "content", 8)).toList()

      assertEquals(listOf<MemosAction>(MemosAction.Crud.OperationFailed(WriteFailure.SAVE, 8)), actions)
    }

  // ========== DeleteMemo Tests ==========

  @Test
  fun `when DeleteMemo succeeds then MemoDeleted has the name of the deleted memo and the name on the screen`() =
    runTest {
      val handler = createHandler(deleteMemoResult = Result.success("memos/renamed"))

      val actions = handler(MemosEffect.DeleteMemo(Memo("memos/1", "test content"))).toList()

      assertEquals(listOf<MemosAction>(MemosAction.Crud.MemoDeleted("memos/renamed", shownName = "memos/1")), actions)
    }

  @Test
  fun `when DeleteMemo fails then emits OperationFailed without the text of the exception`() =
    runTest {
      val handler = createHandler(deleteMemoResult = Result.failure(RuntimeException("No space left on device")))

      val actions = handler(MemosEffect.DeleteMemo(Memo("memos/1", "test content"))).toList()

      assertEquals(listOf<MemosAction>(MemosAction.Crud.OperationFailed(WriteFailure.DELETE, null)), actions)
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when CreateMemo cancelled then CancellationException propagates`() =
    runTest {
      val handler = createHandler(createMemoResult = Result.failure(CancellationException("cancelled")))

      assertFailsWith<CancellationException> {
        handler(MemosEffect.CreateMemo("content", null)).toList()
      }
    }

  @Test
  fun `when UpdateMemo cancelled then CancellationException propagates`() =
    runTest {
      val handler = createHandler(updateMemoResult = Result.failure(CancellationException("cancelled")))

      assertFailsWith<CancellationException> {
        handler(MemosEffect.UpdateMemo(Memo("memos/1", "test content"), "content", null)).toList()
      }
    }

  @Test
  fun `when DeleteMemo cancelled then CancellationException propagates`() =
    runTest {
      val handler = createHandler(deleteMemoResult = Result.failure(CancellationException("cancelled")))

      assertFailsWith<CancellationException> {
        handler(MemosEffect.DeleteMemo(Memo("memos/1", "test content"))).toList()
      }
    }

  // ========== Effect Routing Tests ==========

  @Test
  fun `when different effects are invoked then correct handlers are called`() =
    runTest {
      val handler =
        createHandler(
          createMemoResult = Result.success(testMemo),
          updateMemoResult = Result.success(testMemo),
        )

      val createActions = handler(MemosEffect.CreateMemo("content", null)).toList()
      val updateActions = handler(MemosEffect.UpdateMemo(Memo("memos/1", "test content"), "content", null)).toList()
      val deleteActions = handler(MemosEffect.DeleteMemo(Memo("memos/1", "test content"))).toList()

      assertIs<MemosAction.Crud.MemoCreated>(createActions[0])
      assertIs<MemosAction.Crud.MemoUpdated>(updateActions[0])
      assertIs<MemosAction.Crud.MemoDeleted>(deleteActions[0])
    }
}
