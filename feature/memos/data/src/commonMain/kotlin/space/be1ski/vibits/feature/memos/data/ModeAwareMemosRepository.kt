package space.be1ski.vibits.feature.memos.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.data.demo.DemoMemosRepository
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosRepository
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

private const val TAG = SyncLogTags.MODE_AWARE_REPO

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class ModeAwareMemosRepository(
  private val appModeRepository: AppModeRepository,
  private val offlineRepository: OfflineMemosRepository,
  private val demoRepository: DemoMemosRepository,
  private val memoCache: MemoCache,
  private val offlineFirstRepository: OfflineFirstMemoOperations,
  private val syncEngine: SyncEngine,
) : MemosRepository {
  private var lastKnownMode: AppMode? = null

  override suspend fun listMemos(): List<Memo> {
    checkModeChange()
    return when (appModeRepository.loadMode()) {
      AppMode.ONLINE -> syncEngine.performSync().memosOrThrow()
      AppMode.NOT_SELECTED -> offlineFirstRepository.getCachedMemos()
      AppMode.OFFLINE -> offlineRepository.listMemos()
      AppMode.DEMO -> demoRepository.listMemos()
    }
  }

  override suspend fun cachedMemos(): List<Memo> {
    checkModeChange()
    return when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.getCachedMemos()
      AppMode.OFFLINE -> offlineRepository.cachedMemos()
      AppMode.DEMO -> demoRepository.cachedMemos()
    }
  }

  override suspend fun updateMemo(
    name: String,
    content: String,
  ): Memo =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.updateMemoLocally(name, content)
      AppMode.OFFLINE -> offlineRepository.updateMemo(name, content)
      AppMode.DEMO -> demoRepository.updateMemo(name, content)
    }

  override suspend fun createMemo(content: String): Memo =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.createMemoLocally(content)
      AppMode.OFFLINE -> offlineRepository.createMemo(content)
      AppMode.DEMO -> demoRepository.createMemo(content)
    }

  override suspend fun deleteMemo(name: String) =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.deleteMemoLocally(name)
      AppMode.OFFLINE -> offlineRepository.deleteMemo(name)
      AppMode.DEMO -> demoRepository.deleteMemo(name)
    }

  private suspend fun checkModeChange() {
    val currentMode = appModeRepository.loadMode()
    if (lastKnownMode != null && lastKnownMode != currentMode) {
      Log.i(TAG, "Mode changed: $lastKnownMode -> $currentMode")

      // When switching FROM ONLINE mode, clear the entire online data
      // (cache + pending operations) to prevent data leakage
      if (lastKnownMode == AppMode.ONLINE) {
        Log.i(TAG, "Clearing online data on mode switch")
        offlineFirstRepository.clearOnlineData(afterwards = {})
      } else {
        memoCache.clear()
      }

      if (currentMode == AppMode.DEMO) {
        demoRepository.reset()
      }
    }
    lastKnownMode = currentMode
  }
}

private fun SyncResult.memosOrThrow(): List<Memo> =
  when (this) {
    is SyncResult.Success -> syncedMemos
    is SyncResult.Conflict -> memos
    is SyncResult.Error -> throw exception ?: IllegalStateException(message)
    is SyncResult.NoCredentials -> error("Base URL and token are required.")
  }
