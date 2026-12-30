package space.be1ski.vibits.feature.sync.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.datetime.LocalDate
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.dailyMemoChanges
import space.be1ski.vibits.feature.habits.domain.model.HabitTag
import space.be1ski.vibits.feature.habits.domain.model.IsSelected
import space.be1ski.vibits.feature.habits.domain.model.SaveDailyMemoResult
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.DayMarks
import space.be1ski.vibits.feature.sync.domain.model.OperationId
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.dayMarks
import space.be1ski.vibits.feature.sync.domain.model.days
import space.be1ski.vibits.feature.sync.domain.model.unsentInEffect
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.ApplyUnsentOperationsUseCase
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS

/**
 * The cache holds what the server is known to have, the queue what this device has not sent yet.
 * The view, which the app shows and builds on, is computed on every read: the unsent operations laid over the cache.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class OfflineFirstMemosRepository(
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
  private val write: LocalWrites,
) : OfflineFirstMemoOperations {
  override suspend fun createMemoLocally(content: String): Memo =
    write {
      val now = Clock.System.now()
      val memo = Memo(name = newMemoName(), content = content, createTime = now, updateTime = now)
      syncQueue.addOperation(newOperation(SyncOperationType.CREATE, memo.name, content, baseContent = null, now))
      Log.d(TAG, "Queued CREATE: ${memo.name}")
      memo
    }

  override suspend fun updateMemoLocally(
    memo: Memo,
    content: String,
  ): Memo =
    write {
      val cachedMemos = memoCache.readMemos().orEmpty()
      val queued = syncQueue.getAllOperations()
      val name = write.presentName(memo, cachedMemos, queued)
      val update = newOperation(SyncOperationType.UPDATE, name, content, baseContent = memo.content, Clock.System.now())
      // Without the deletes that this update takes back: the memo has its date from the operation that made it.
      val dated = cachedMemos + ApplyUnsentOperationsUseCase(cachedMemos, (queued + update).unsentInEffect() - update)
      // A load has removed the memo under its open editor: the view and the question of the sync need its date.
      val removedMemo = if (dated.any { it.name == name }) null else memo.copy(name = name).also { memoCache.upsertMemo(it) }
      syncQueue.addOperation(update)
      Log.d(TAG, "Queued UPDATE: $name")
      ApplyUnsentOperationsUseCase(cachedMemos + listOfNotNull(removedMemo), queued + update).first { it.name == name }
    }

  override suspend fun deleteMemoLocally(memo: Memo): String =
    write {
      val name = write.presentName(memo, memoCache.readMemos().orEmpty(), syncQueue.getAllOperations())
      syncQueue.addOperation(newOperation(SyncOperationType.DELETE, name, content = null, baseContent = memo.content, Clock.System.now()))
      Log.d(TAG, "Queued DELETE: $name")
      name
    }

  override suspend fun queueMarks(
    date: LocalDate,
    marks: Map<HabitTag, IsSelected>,
    isDeleteConfirmed: Boolean,
  ): List<SaveDailyMemoResult> =
    write {
      val storedList = memoCache.readMemos()
      val cachedMemos = storedList.orEmpty()
      val queued = syncQueue.getAllOperations()
      val shown = ApplyUnsentOperationsUseCase(cachedMemos, queued)
      // The view can have what the click asks for by now. Queued all the same, it would undo a later change of another device.
      // Without a list the view knows nothing of the day, while the screen can still show the old one.
      val newMarks =
        marks.filter { (tag, isSelected) ->
          storedList == null || dailyMemoChanges(shown, date, mapOf(tag to isSelected)).isNotEmpty()
        }
      val operation = queued.marksOperation(cachedMemos, date, newMarks)
      val changes = changesBetween(shown, ApplyUnsentOperationsUseCase(cachedMemos, queued.with(operation)))
      when {
        newMarks.isEmpty() -> emptyList()
        !isDeleteConfirmed && changes.any { it is SaveDailyMemoResult.Deleted } -> listOf(SaveDailyMemoResult.DeleteNotConfirmed)
        else -> {
          syncQueue.addOperation(operation)
          Log.d(TAG, "Queued MARKS of $date: ${operation.id}")
          changes
        }
      }
    }

  override suspend fun getCachedMemos(): List<Memo> =
    write.whileIdle {
      val cachedMemos = memoCache.readMemos()
      // Waiting marks alone would make a view without the habit settings, which invites the user to set them up again.
      if (cachedMemos == null) emptyList() else ApplyUnsentOperationsUseCase(cachedMemos, syncQueue.getAllOperations())
    }

  override suspend fun hasUnsentChanges(): Boolean = write.whileIdle { hasUnsentOperations() }

  override suspend fun clearOnlineData(afterwards: () -> Unit) {
    clearIf(isAllowed = { true }, afterwards)
  }

  override suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean = clearIf(isAllowed = { !hasUnsentOperations() }, afterwards)

  private suspend fun clearIf(
    isAllowed: suspend () -> Boolean,
    afterwards: () -> Unit,
  ): Boolean =
    write.clear(
      block = {
        isAllowed().also {
          if (it) {
            memoCache.clear()
            syncQueue.clearOperations(syncedOnly = false)
          }
        }
      },
      afterwards = {
        // Not inside the transaction: until the commit the clearing can still be rolled back.
        Log.i(TAG, "Cleared online data (cache and pending operations)")
        afterwards()
      },
    )

  private suspend fun hasUnsentOperations(): Boolean = syncQueue.getAllOperations().any { it.status != SyncOperationStatus.SYNCED }
}

private fun LocalWrites.presentName(
  memo: Memo,
  cachedMemos: List<Memo>,
  queued: List<SyncOperation>,
): String = presentName(memo.name) { name -> cachedMemos.any { it.name == name } || queued.any { it.isUnsent && it.memoName == name } }

private fun List<SyncOperation>.marksOperation(
  cachedMemos: List<Memo>,
  date: LocalDate,
  marks: Map<HabitTag, IsSelected>,
): SyncOperation =
  waitingMarksWith(date, marks)
    // A load can move a memo to this day under an open editor: its change names the old day, but would hide the marks.
    ?.takeIf { dailyMemoChanges(ApplyUnsentOperationsUseCase(cachedMemos, with(it)), date, marks).isEmpty() }
    ?: newOperation(SyncOperationType.MARKS, newMemoName(), DayMarks(date, marks).toContent(), baseContent = null, Clock.System.now())

/** Marks behind a change of the day's text must stay behind it, so only the last operation of the day can take them in. */
private fun List<SyncOperation>.waitingMarksWith(
  date: LocalDate,
  marks: Map<HabitTag, IsSelected>,
): SyncOperation? {
  val last = lastOrNull { it.isUnsent && date in it.days() }?.takeIf { it.status == SyncOperationStatus.PENDING }
  return last?.dayMarks()?.let { last.copy(content = DayMarks(date, it.marks + marks).toContent()) }
}

/** An operation of a known ID keeps its place, as in the queue. */
private fun List<SyncOperation>.with(operation: SyncOperation): List<SyncOperation> =
  if (any { it.id == operation.id }) map { if (it.id == operation.id) operation else it } else this + operation

private fun changesBetween(
  before: List<Memo>,
  after: List<Memo>,
): List<SaveDailyMemoResult> {
  val oldTexts = before.associate { it.name to it.content }
  val written = after.filter { it.content != oldTexts[it.name] }
  val deletedNames = oldTexts.keys - after.map { it.name }.toSet()
  return written.map { if (it.name in oldTexts) SaveDailyMemoResult.Updated(it) else SaveDailyMemoResult.Created(it) } +
    deletedNames.map { SaveDailyMemoResult.Deleted(it) }
}

/** The server takes the part after "memos/" as the ID of the memo, so the name never changes. */
@OptIn(ExperimentalUuidApi::class)
internal fun newMemoName(): String = "memos/${Uuid.random()}"

private fun newOperation(
  type: SyncOperationType,
  name: String,
  content: String?,
  baseContent: String?,
  createdAt: Instant,
) = SyncOperation(
  id = OperationId.generate(),
  type = type,
  memoName = name,
  content = content,
  baseContent = baseContent,
  createdAt = createdAt,
)
