package space.be1ski.vibits.feature.memos.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.repository.DailyMarksQueue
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
@ContributesBinding(AppScope::class, binding = binding<MemosRepository>())
@ContributesBinding(AppScope::class, binding = binding<DailyMarksQueue>())
internal class ModeAwareMemosRepository(
  private val appModeRepository: AppModeRepository,
  private val offlineRepository: OfflineMemosRepository,
  private val demoRepository: DemoMemosRepository,
  private val offlineFirstRepository: OfflineFirstMemoOperations,
) : MemosRepository,
  DailyMarksQueue {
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
    memo: Memo,
    content: String,
  ): Memo =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.updateMemoLocally(memo, content)
      AppMode.OFFLINE -> offlineRepository.updateMemo(memo, content)
      AppMode.DEMO -> demoRepository.updateMemo(memo, content)
    }

  override suspend fun createMemo(content: String): Memo =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.createMemoLocally(content)
      AppMode.OFFLINE -> offlineRepository.createMemo(content)
      AppMode.DEMO -> demoRepository.createMemo(content)
    }

  override suspend fun deleteMemo(memo: Memo): String =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.deleteMemoLocally(memo)
      AppMode.OFFLINE -> offlineRepository.deleteMemo(memo)
      AppMode.DEMO -> demoRepository.deleteMemo(memo)
    }

  override suspend fun queueMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult>? =
    when (appModeRepository.loadMode()) {
      AppMode.ONLINE, AppMode.NOT_SELECTED -> offlineFirstRepository.queueMarks(date, marks, isDeleteConfirmed)
      AppMode.OFFLINE, AppMode.DEMO -> null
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
