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
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

private const val TAG = SyncLogTags.MODE_AWARE_REPO

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class ModeAwareMemosRepository(
  private val appModeRepository: AppModeRepository,
  private val offlineRepository: OfflineMemosRepository,
  private val demoRepository: DemoMemosRepository,
  private val offlineFirstRepository: OfflineFirstMemoOperations,
) : MemosRepository {
  private var lastKnownMode: AppMode? = null

  override suspend fun listMemos(): List<Memo> {
    checkModeChange()
    return when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.getCachedMemos()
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

  private fun checkModeChange() {
    val currentMode = appModeRepository.loadMode()
    if (lastKnownMode != null && lastKnownMode != currentMode) {
      Log.i(TAG, "Mode changed: $lastKnownMode -> $currentMode")
      if (currentMode == AppMode.DEMO) {
        demoRepository.reset()
      }
    }
    lastKnownMode = currentMode
  }
}
