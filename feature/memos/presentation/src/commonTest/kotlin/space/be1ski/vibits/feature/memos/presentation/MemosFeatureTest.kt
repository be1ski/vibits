package space.be1ski.vibits.feature.memos.presentation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.SaveCredentialsUseCase
import space.be1ski.vibits.feature.memos.di.MemosDependencies
import space.be1ski.vibits.feature.memos.di.createMemosFeature
import space.be1ski.vibits.feature.memos.domain.test.FakeMemosRepository
import space.be1ski.vibits.feature.memos.domain.usecase.CreateMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.DeleteMemoUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadCachedMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.LoadMemosUseCase
import space.be1ski.vibits.feature.memos.domain.usecase.UpdateMemoUseCase
import space.be1ski.vibits.feature.memos.presentation.action.MemosAction
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.LoadSyncDebounceDurationUseCase
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncEngine
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class MemosFeatureTest {
  private val memosRepository = FakeMemosRepository()
  private val syncEngine = FakeSyncEngine()

  @Test
  fun `when debounced syncs are waiting then a memo save starts at once`() =
    runTest {
      val feature = createMemosFeature(createDependencies())
      feature.launchIn(backgroundScope)
      runCurrent()

      repeat(16) { feature.send(MemosAction.Sync.StartSync) }
      feature.send(MemosAction.CreateDialog.ShowCreateDialog)
      feature.send(MemosAction.CreateDialog.UpdateCreateContent("note"))
      feature.send(MemosAction.CreateDialog.ConfirmCreateDialog)
      runCurrent()

      assertEquals(1, memosRepository.createMemoCalls)
      assertEquals(0, syncEngine.performSyncCallCount)
    }

  private fun createDependencies(): MemosDependencies {
    val credentialsRepository = FakeCredentialsRepository(Credentials(baseUrl = "https://memos.example.com", token = "test-token"))
    return MemosDependencies(
      loadMemos = LoadMemosUseCase(memosRepository),
      loadCachedMemos = LoadCachedMemosUseCase(memosRepository),
      loadCredentials = LoadCredentialsUseCase(credentialsRepository),
      saveCredentials = SaveCredentialsUseCase(credentialsRepository),
      createMemo = CreateMemoUseCase(memosRepository),
      updateMemo = UpdateMemoUseCase(memosRepository),
      deleteMemo = DeleteMemoUseCase(memosRepository),
      loadSyncDebounceDuration = LoadSyncDebounceDurationUseCase(FakePreferencesRepository()),
      syncEngine = syncEngine,
      syncQueueRepository = FakeSyncQueueRepository(),
    )
  }
}
