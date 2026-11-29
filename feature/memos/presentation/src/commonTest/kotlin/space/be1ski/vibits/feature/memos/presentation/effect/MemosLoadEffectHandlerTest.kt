package space.be1ski.vibits.feature.memos.presentation.effect

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock

class MemosLoadEffectHandlerTest {
  private val testMemo =
    Memo(
      name = "memos/1",
      content = "test content",
      createTime = Clock.System.now(),
      updateTime = Clock.System.now(),
    )

  private fun createHandler(
    cachedMemos: List<Memo> = emptyList(),
    listMemosResult: Result<List<Memo>> = Result.success(emptyList()),
    cachedMemosError: Throwable? = null,
  ): MemosLoadEffectHandler {
    val repository = FakeMemosRepository()
    repository.cachedMemosResult = cachedMemos
    repository.cachedMemosError = cachedMemosError
    repository.listMemosResult = listMemosResult

    return MemosLoadEffectHandler(
      loadMemos = LoadMemosUseCase(repository),
      loadCachedMemos = LoadCachedMemosUseCase(repository),
    )
  }

  // ========== LoadCachedMemos Tests ==========

  @Test
  fun `when LoadCachedMemos succeeds then emits CachedMemosLoaded`() =
    runTest {
      val handler = createHandler(cachedMemos = listOf(testMemo))

      val actions = handler(MemosEffect.LoadCachedMemos).toList()

      assertEquals(1, actions.size)
      assertIs<MemosAction.Loading.CachedMemosLoaded>(actions[0])
      val action = actions[0] as MemosAction.Loading.CachedMemosLoaded
      assertEquals(1, action.memos.size)
      assertEquals("memos/1", action.memos.first().name)
    }

  @Test
  fun `when LoadCachedMemos returns empty list then emits CachedMemosLoaded with empty list`() =
    runTest {
      val handler = createHandler(cachedMemos = emptyList())

      val actions = handler(MemosEffect.LoadCachedMemos).toList()

      assertEquals(1, actions.size)
      assertIs<MemosAction.Loading.CachedMemosLoaded>(actions[0])
      val action = actions[0] as MemosAction.Loading.CachedMemosLoaded
      assertEquals(0, action.memos.size)
    }

  @Test
  fun `when LoadCachedMemos returns multiple memos then emits all memos`() =
    runTest {
      val memos =
        listOf(
          Memo(name = "memos/1", content = "content 1"),
          Memo(name = "memos/2", content = "content 2"),
          Memo(name = "memos/3", content = "content 3"),
        )
      val handler = createHandler(cachedMemos = memos)

      val actions = handler(MemosEffect.LoadCachedMemos).toList()

      assertEquals(1, actions.size)
      val action = actions[0] as MemosAction.Loading.CachedMemosLoaded
      assertEquals(3, action.memos.size)
    }

  @Test
  fun `when the cache read fails then CachedMemosFailed is emitted`() =
    runTest {
      val handler = createHandler(cachedMemosError = IllegalStateException("cache read failure"))

      val actions = handler(MemosEffect.LoadCachedMemos).toList()

      assertEquals(listOf<MemosAction>(MemosAction.Loading.CachedMemosFailed), actions)
    }

  // ========== LoadRemoteMemos Tests ==========

  @Test
  fun `when the server load succeeds then RemoteMemosLoaded is emitted`() =
    runTest {
      val handler = createHandler(listMemosResult = Result.success(listOf(testMemo)))

      val actions = handler(MemosEffect.LoadRemoteMemos(3)).toList()

      assertEquals(listOf(MemosAction.Loading.RemoteMemosLoaded(listOf(testMemo), 3)), actions)
    }

  @Test
  fun `when the server load returns no memos then RemoteMemosLoaded carries an empty list`() =
    runTest {
      val handler = createHandler(listMemosResult = Result.success(emptyList()))

      val actions = handler(MemosEffect.LoadRemoteMemos(3)).toList()

      assertEquals(listOf(MemosAction.Loading.RemoteMemosLoaded(emptyList(), 3)), actions)
    }

  @Test
  fun `when the server answers with an http error then RemoteMemosFailed carries the status`() =
    runTest {
      val handler = createHandler(listMemosResult = Result.failure(MemosHttpException(503)))

      val actions = handler(MemosEffect.LoadRemoteMemos(3)).toList()

      assertEquals(listOf(MemosAction.Loading.RemoteMemosFailed(ServerFailure(503, ServerFailure.Retry.LOAD), 3)), actions)
    }

  @Test
  fun `when the connection drops then RemoteMemosFailed carries no status`() =
    runTest {
      val handler = createHandler(listMemosResult = Result.failure(IllegalStateException("boom")))

      val actions = handler(MemosEffect.LoadRemoteMemos(3)).toList()

      assertEquals(listOf(MemosAction.Loading.RemoteMemosFailed(ServerFailure(null, ServerFailure.Retry.LOAD), 3)), actions)
    }

  // ========== RefreshMemos Tests ==========

  @Test
  fun `when RefreshMemos succeeds then emits MemosLoaded`() =
    runTest {
      val handler = createHandler(cachedMemos = listOf(testMemo))

      val actions = handler(MemosEffect.RefreshMemos).toList()

      assertEquals(1, actions.size)
      assertIs<MemosAction.Loading.MemosLoaded>(actions[0])
      val action = actions[0] as MemosAction.Loading.MemosLoaded
      assertEquals(1, action.memos.size)
      assertEquals("memos/1", action.memos.first().name)
    }

  @Test
  fun `when RefreshMemos returns empty list then emits MemosLoaded with empty list`() =
    runTest {
      val handler = createHandler(cachedMemos = emptyList())

      val actions = handler(MemosEffect.RefreshMemos).toList()

      assertEquals(1, actions.size)
      assertIs<MemosAction.Loading.MemosLoaded>(actions[0])
      val action = actions[0] as MemosAction.Loading.MemosLoaded
      assertEquals(0, action.memos.size)
    }

  @Test
  fun `when RefreshMemos returns multiple memos then emits all memos`() =
    runTest {
      val memos =
        listOf(
          Memo(name = "memos/1", content = "content 1"),
          Memo(name = "memos/2", content = "content 2"),
        )
      val handler = createHandler(cachedMemos = memos)

      val actions = handler(MemosEffect.RefreshMemos).toList()

      assertEquals(1, actions.size)
      val action = actions[0] as MemosAction.Loading.MemosLoaded
      assertEquals(2, action.memos.size)
    }

  @Test
  fun `when RefreshMemos cannot read the cache then it logs an error and emits nothing`() =
    runTest {
      val handler = createHandler(cachedMemosError = IllegalStateException("refresh-test cache read failure"))

      val actions = handler(MemosEffect.RefreshMemos).toList()

      assertEquals(emptyList(), actions)
      assertTrue(
        Log.logs.any {
          it.level == LogLevel.ERROR && it.tag == "MemosLoadEffect" && "refresh-test cache read failure" in it.message
        },
      )
    }

  // ========== Cancellation Tests ==========

  @Test
  fun `when LoadRemoteMemos cancelled then CancellationException propagates`() =
    runTest {
      val handler = createHandler(listMemosResult = Result.failure(CancellationException("cancelled")))

      assertFailsWith<CancellationException> {
        handler(MemosEffect.LoadRemoteMemos(3)).toList()
      }
    }

  // ========== Effect Routing Tests ==========

  @Test
  fun `when different effects are invoked then correct handlers are called`() =
    runTest {
      val memos = listOf(testMemo)
      val handler = createHandler(cachedMemos = memos, listMemosResult = Result.success(memos))

      val cachedActions = handler(MemosEffect.LoadCachedMemos).toList()
      val remoteActions = handler(MemosEffect.LoadRemoteMemos(3)).toList()
      val refreshActions = handler(MemosEffect.RefreshMemos).toList()

      assertIs<MemosAction.Loading.CachedMemosLoaded>(cachedActions[0])
      assertIs<MemosAction.Loading.RemoteMemosLoaded>(remoteActions[0])
      assertIs<MemosAction.Loading.MemosLoaded>(refreshActions[0])
    }
}
