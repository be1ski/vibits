package space.be1ski.vibits.feature.memos.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.habits.domain.repository.DailyMarksQueue
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

/** The memos of Online in every mode: a change that was begun there can still be written after the mode is another one. */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class, binding = binding<MemosRepository>())
@ContributesBinding(AppScope::class, binding = binding<DailyMarksQueue>())
internal class OnlineMemosRepository(
  private val memos: OfflineFirstMemoOperations,
) : MemosRepository,
  DailyMarksQueue {
  override suspend fun listMemos(): List<Memo> = memos.getCachedMemos()

  override suspend fun cachedMemos(): List<Memo> = memos.getCachedMemos()

  override suspend fun updateMemo(
    memo: Memo,
    content: String,
  ): Memo = memos.updateMemoLocally(memo, content)

  override suspend fun createMemo(content: String): Memo = memos.createMemoLocally(content)

  override suspend fun deleteMemo(memo: Memo): String = memos.deleteMemoLocally(memo)

  override suspend fun queueMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult>? = memos.queueMarks(date, marks, isDeleteConfirmed)
}
