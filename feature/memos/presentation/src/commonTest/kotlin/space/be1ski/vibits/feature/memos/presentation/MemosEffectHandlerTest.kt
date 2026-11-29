package space.be1ski.vibits.feature.memos.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.SaveCredentialsUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.memos.presentation.state.ServerFailure
import space.be1ski.vibits.feature.memos.presentation.effect.MemosCredentialsEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffect
import space.be1ski.vibits.feature.memos.presentation.effect.MemosEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosLoadEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosSyncEffectHandler
import space.be1ski.vibits.feature.memos.presentation.effect.MemosWriteEffectHandler
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MemosEffectHandlerTest {
  @Test
  fun `when LoadCredentials effect then emits CredentialsLoaded`() =
    runTest {
      val credentialsRepo =
        FakeCredentialsRepository(
          initial = Credentials(baseUrl = "https://test.com", token = "test-token"),
        )
      val handler = createHandler(credentialsRepository = credentialsRepo)

      val actions = handler(MemosEffect.LoadCredentials).toList()

      assertEquals(
        listOf(MemosAction.Credentials.CredentialsLoaded(baseUrl = "https://test.com", token = "test-token")),
        actions,
      )
    }

  @Test
  fun `when SaveCredentials effect then saves to repository`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val handler = createHandler(credentialsRepository = credentialsRepo)

      handler(
        MemosEffect.SaveCredentials(baseUrl = "https://new.com", token = "new-token"),
      ).toList()

      assertEquals("https://new.com", credentialsRepo.stored.baseUrl)
      assertEquals("new-token", credentialsRepo.stored.token)
    }

  @Test
  fun `when LoadCachedMemos effect succeeds then emits CachedMemosLoaded`() =
    runTest {
      val expectedMemos = listOf(Memo(name = "memos/1", content = "cached"))
      val memosRepo =
        FakeMemosRepository().apply {
          cachedMemosResult = expectedMemos
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.LoadCachedMemos).toList()

      assertEquals(listOf(MemosAction.Loading.CachedMemosLoaded(expectedMemos)), actions)
    }

  @Test
  fun `when the server load succeeds then RemoteMemosLoaded is emitted`() =
    runTest {
      val expectedMemos = listOf(Memo(name = "memos/1", content = "remote"))
      val memosRepo =
        FakeMemosRepository().apply {
          listMemosResult = Result.success(expectedMemos)
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.LoadRemoteMemos(3)).toList()

      assertEquals(listOf(MemosAction.Loading.RemoteMemosLoaded(expectedMemos, 3)), actions)
    }

  @Test
  fun `when the server load fails then RemoteMemosFailed carries no status`() =
    runTest {
      val memosRepo =
        FakeMemosRepository().apply {
          listMemosResult = Result.failure(IllegalStateException("boom"))
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.LoadRemoteMemos(3)).toList()

      assertEquals(listOf(MemosAction.Loading.RemoteMemosFailed(ServerFailure(null, ServerFailure.Retry.LOAD), 3)), actions)
    }

  @Test
  fun `when CreateMemo effect succeeds then emits MemoCreated`() =
    runTest {
      val expectedMemo = Memo(name = "memos/new", content = "new content")
      val memosRepo =
        FakeMemosRepository().apply {
          createMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.CreateMemo(content = "new content", attemptId = 7)).toList()

      assertEquals(listOf(MemosAction.Crud.MemoCreated(expectedMemo, 7)), actions)
    }

  @Test
  fun `when CreateMemo effect fails then emits OperationFailed`() =
    runTest {
      val memosRepo =
        FakeMemosRepository().apply {
          createMemoResult = Result.failure(Exception("Create failed"))
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.CreateMemo(content = "test", attemptId = null)).toList()

      assertEquals(1, actions.size)
      assertTrue(actions[0] is MemosAction.Crud.OperationFailed)
    }

  @Test
  fun `when UpdateMemo effect succeeds then emits MemoUpdated`() =
    runTest {
      val expectedMemo = Memo(name = "memos/1", content = "updated")
      val memosRepo =
        FakeMemosRepository().apply {
          updateMemoResult = Result.success(expectedMemo)
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions =
        handler(
          MemosEffect.UpdateMemo(name = "memos/1", content = "updated", attemptId = 8),
        ).toList()

      assertEquals(listOf(MemosAction.Crud.MemoUpdated(expectedMemo, 8)), actions)
    }

  @Test
  fun `when UpdateMemo effect fails then emits OperationFailed`() =
    runTest {
      val memosRepo =
        FakeMemosRepository().apply {
          updateMemoResult = Result.failure(Exception("Update failed"))
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions =
        handler(
          MemosEffect.UpdateMemo(name = "memos/1", content = "updated", attemptId = 8),
        ).toList()

      assertTrue(actions[0] is MemosAction.Crud.OperationFailed)
    }

  @Test
  fun `when DeleteMemo effect succeeds then emits MemoDeleted`() =
    runTest {
      val memosRepo =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.success(Unit)
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.DeleteMemo(name = "memos/1")).toList()

      assertEquals(listOf(MemosAction.Crud.MemoDeleted("memos/1")), actions)
    }

  @Test
  fun `when DeleteMemo effect fails then emits OperationFailed`() =
    runTest {
      val memosRepo =
        FakeMemosRepository().apply {
          deleteMemoResult = Result.failure(Exception("Delete failed"))
        }
      val handler = createHandler(memosRepository = memosRepo)

      val actions = handler(MemosEffect.DeleteMemo(name = "memos/1")).toList()

      assertTrue(actions[0] is MemosAction.Crud.OperationFailed)
    }

  private fun createHandler(
    credentialsRepository: FakeCredentialsRepository = FakeCredentialsRepository(),
    memosRepository: FakeMemosRepository = FakeMemosRepository(),
  ): MemosEffectHandler {
    return MemosEffectHandler(
      credentialsHandler =
        MemosCredentialsEffectHandler(
          loadCredentials = LoadCredentialsUseCase(credentialsRepository),
          saveCredentials = SaveCredentialsUseCase(credentialsRepository),
        ),
      loadHandler =
        MemosLoadEffectHandler(
          loadMemos = LoadMemosUseCase(memosRepository),
          loadCachedMemos = LoadCachedMemosUseCase(memosRepository),
        ),
      writeHandler =
        MemosWriteEffectHandler(
          createMemo = CreateMemoUseCase(memosRepository),
          updateMemo = UpdateMemoUseCase(memosRepository),
          deleteMemo = DeleteMemoUseCase(memosRepository),
        ),
      syncHandler =
        MemosSyncEffectHandler(
          syncEngine = FakeSyncEngine(),
          syncQueueRepository = FakeSyncQueueRepository(),
          loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(FakePreferencesRepository()),
          loadCachedMemos = LoadCachedMemosUseCase(memosRepository),
        ),
    )
  }
}
