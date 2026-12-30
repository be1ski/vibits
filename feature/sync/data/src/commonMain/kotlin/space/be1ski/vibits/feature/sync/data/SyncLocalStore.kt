package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.Judgement
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.dayMarks
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.usecase.ApplyUnsentOperationsUseCase
import space.be1ski.vibits.feature.sync.domain.usecase.JudgeOperationUseCase

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS

/**
 * @property memos the stored server list with the unsent operations laid over it
 */
internal data class LocalMemos(
  val memos: List<Memo>,
  val pendingOperations: List<SyncOperation>,
)

/**
 * What the sync does next with an operation.
 */
internal sealed interface Claim {
  data class Send(
    val operation: SyncOperation,
    val change: DailyMemoChange,
  ) : Claim {
    /** Of the memo that a [DailyMemoChange.Create] makes. */
    val newName: String get() = checkNotNull(operation.memoName) { "An operation without a name was judged as one to send" }

    fun newMemo(content: String) =
      Memo(name = newName, content = content, createTime = operation.createdAt, updateTime = operation.createdAt)
  }

  data class Held(
    val operation: SyncOperation,
  ) : Claim

  data class Conflict(
    val conflict: SyncConflict,
  ) : Claim

  /** Done, taken back by the user or gone from the queue. */
  data object Finished : Claim
}

/**
 * What one sync does with the cache and the queue. The app's side of them is [OfflineFirstMemosRepository].
 * Every function throws when the online data has been cleared since the sync read [generation].
 */
internal class SyncLocalStore(
  private val memoCache: MemoCache,
  private val syncQueue: SyncQueueRepository,
  private val localWrites: LocalWrites,
  private val generation: Int,
) {
  /**
   * For a list request and a read of the memos, which no other function of this class guards.
   */
  suspend fun ensureNotCleared() = localWrites.withGeneration(generation) {}

  /**
   * Called before the server is asked: the answer stays when the request fails, and a change made during the request
   * builds on the version the user chose.
   */
  suspend fun resolveConflicts(
    conflicts: List<SyncConflict>,
    choice: ConflictChoice,
  ) = write { ConflictAnswers(memoCache, syncQueue, localWrites).store(conflicts, choice) }

  suspend fun storeServerMemos(serverMemos: List<Memo>): LocalMemos =
    write {
      val cachedMemos = memoCache.readMemos()
      val serverNames = serverMemos.map { it.name }.toSet()
      // A rejected new note that the server has did arrive: the answer was lost, and a retry was refused.
      val (arrived, operations) = syncQueue.getAllOperations().partition { it.isRejectedCreate && it.memoName in serverNames }
      arrived.forEach { syncQueue.removeOperation(it.id) }

      // The name in marks is only a reserve. A rejected operation is not laid over the cache, so only its row shows a rejected new note.
      val keptNames = operations.filter { it.isUnsentTextChange || it.isRejectedCreate }.memoNames() - serverNames
      val memos = serverMemos + cachedMemos.filter { it.name in keptNames }
      memoCache.replaceMemos(memos)
      Log.d(TAG, "Stored ${serverMemos.size} server memos, kept ${memos.size - serverMemos.size}")

      LocalMemos(
        memos = ApplyUnsentOperationsUseCase(memos, operations),
        pendingOperations = operations.filter { it.status == SyncOperationStatus.PENDING },
      )
    }

  /**
   * Judges an operation on the queue as it is now, which can have changed since the sync read it,
   * and carries out what needs no request.
   */
  suspend fun claimOperation(
    id: String,
    wasTried: Boolean,
    serverMemos: List<Memo>,
    held: HeldOperations,
  ): Claim =
    write {
      val unsent = syncQueue.getAllOperations().filter { it.isUnsent }
      val index = unsent.indexOfFirst { it.id == id }
      val operation = unsent.getOrNull(index) ?: return@write Claim.Finished
      val judgement = JudgeOperationUseCase(operation, wasTried, unsent.drop(index + 1), serverMemos)
      // A DELETE that is taken back does not wait: it would hold its memo and the day of a text that the user has left.
      if (judgement != Judgement.Withdrawn && held.holds(operation)) return@write Claim.Held(operation)
      when (judgement) {
        is Judgement.Send -> {
          syncQueue.updateStatus(id, SyncOperationStatus.IN_PROGRESS)
          Claim.Send(operation.copy(status = SyncOperationStatus.IN_PROGRESS), judgement.change)
        }
        Judgement.Done -> finish(operation, memoCache, syncQueue)
        Judgement.Withdrawn -> {
          syncQueue.removeOperation(id)
          Claim.Finished
        }
        Judgement.Conflict -> {
          val view = ApplyUnsentOperationsUseCase(memoCache.readMemos(), unsent.take(index + 1))
          Claim.Conflict(conflictOf(operation, unsent, view, serverMemos))
        }
      }
    }

  /**
   * Stores what the server accepted. A text change is sent with that, marks stay claimed until they are judged as done.
   * @param serverMemo the memo as the server has it now, null after a delete
   */
  suspend fun completeRequest(
    request: Claim.Send,
    serverMemo: Memo?,
  ) = write {
    val change = request.change
    when {
      serverMemo != null -> memoCache.upsertMemo(serverMemo)
      change is DailyMemoChange.Delete -> removeDeletedMemo(change.name, request.operation, memoCache, syncQueue)
    }
    if (request.operation.type != SyncOperationType.MARKS) {
      syncQueue.updateStatus(request.operation.id, SyncOperationStatus.SYNCED)
    }
  }

  /**
   * For a CREATE whose name the server has, but not in its list: the memo can be archived, with a newer text.
   */
  suspend fun completeUnlistedCreate(
    create: Claim.Send,
    content: String,
  ) = write {
    val name = create.newName
    syncQueue.updateStatus(create.operation.id, SyncOperationStatus.SYNCED)
    val isChangeWaiting = memoCache.deleteUnlessChangeWaits(name, syncQueue.getAllOperations())
    if (isChangeWaiting && memoCache.readMemos().none { it.name == name }) memoCache.upsertMemo(create.newMemo(content))
  }

  /**
   * For marks whose name the server has already, but not as the memo of the day: it was archived or moved to another date.
   * An archived memo is out of reach, so the changes made on top of the marks go to the new memo as well.
   */
  suspend fun renameMarks(
    marks: Claim.Send,
    serverMemos: List<Memo>,
  ): Claim.Send =
    write {
      val oldName = marks.newName
      val newName = newMemoName()
      val renamed = marks.operation.copy(memoName = newName)
      if (serverMemos.any { it.name == oldName }) {
        syncQueue.addOperation(renamed)
      } else {
        renameMemo(oldName, newName, memoCache, syncQueue, localWrites)
      }
      marks.copy(operation = renamed)
    }

  /** The request failed, the next sync tries again. */
  suspend fun releaseOperation(id: String) = write { syncQueue.updateStatus(id, SyncOperationStatus.PENDING) }

  /**
   * Keeps the memos as the user sees them, because a FAILED operation no longer counts as unsent.
   */
  suspend fun rejectOperation(id: String) =
    write {
      val cachedMemos = memoCache.readMemos()
      val queued = syncQueue.getAllOperations()
      val shown = ApplyUnsentOperationsUseCase(cachedMemos, queued)
      val shownWithout = ApplyUnsentOperationsUseCase(cachedMemos, queued.filterNot { it.id == id })
      (shown - shownWithout.toSet()).forEach { memoCache.upsertMemo(it) }
      (shownWithout.map { it.name } - shown.map { it.name }.toSet()).forEach { memoCache.deleteMemo(it) }
      syncQueue.updateStatus(id, SyncOperationStatus.FAILED)
    }

  private suspend fun <R> write(block: suspend () -> R): R = localWrites.inGeneration(generation, block)
}

private suspend fun finish(
  operation: SyncOperation,
  memoCache: MemoCache,
  syncQueue: SyncQueueRepository,
): Claim {
  val name = operation.memoName
  if (operation.type == SyncOperationType.DELETE && name != null) removeDeletedMemo(name, operation, memoCache, syncQueue)
  if (operation.type == SyncOperationType.MARKS && operation.dayMarks() == null) {
    Log.w(TAG, "Dropped marks that cannot be read: ${operation.id}")
  }
  syncQueue.updateStatus(operation.id, SyncOperationStatus.SYNCED)
  return Claim.Finished
}

private suspend fun removeDeletedMemo(
  name: String,
  deletedBy: SyncOperation,
  memoCache: MemoCache,
  syncQueue: SyncQueueRepository,
) {
  val laterOperations = syncQueue.getAllOperations().dropWhile { it.id != deletedBy.id }.drop(1)
  if (memoCache.deleteUnlessChangeWaits(name, laterOperations)) {
    // Marks that wait in front of that change go to another memo of the day, so the view must not find the deleted text here.
    memoCache.readMemos().find { it.name == name }?.let { memoCache.upsertMemo(it.copy(content = "")) }
  }
  syncQueue.removeRejected(name)
}

private fun conflictOf(
  operation: SyncOperation,
  unsent: List<SyncOperation>,
  view: List<Memo>,
  serverMemos: List<Memo>,
) = SyncConflict(
  operation = operation,
  operationIds = unsent.filter { it.isUnsentTextChange && it.memoName == operation.memoName }.map { it.id }.toSet(),
  localMemo = view.find { it.name == operation.memoName },
  serverMemo = serverMemos.find { it.name == operation.memoName },
)

private fun List<SyncOperation>.memoNames(): Set<String> = mapNotNull { it.memoName }.toSet()

private val SyncOperation.isRejectedCreate: Boolean
  get() = status == SyncOperationStatus.FAILED && type == SyncOperationType.CREATE

internal val SyncOperation.isUnsentTextChange: Boolean get() = isUnsent && type != SyncOperationType.MARKS

/**
 * For a memo that the server lacks: its row stays only for an unsent text change of it, which asks and needs the date.
 * @return whether such a change waits
 */
internal suspend fun MemoCache.deleteUnlessChangeWaits(
  name: String,
  operations: List<SyncOperation>,
): Boolean {
  val isChangeWaiting = operations.any { it.isUnsentTextChange && it.memoName == name }
  if (!isChangeWaiting) deleteMemo(name)
  return isChangeWaiting
}

/** Gives the memo of this device a new name, inside a write. */
internal suspend fun renameMemo(
  oldName: String,
  newName: String,
  memoCache: MemoCache,
  syncQueue: SyncQueueRepository,
  localWrites: LocalWrites,
) {
  val operations = syncQueue.getAllOperations().filter { it.isUnsent && it.memoName == oldName }
  operations.forEach { syncQueue.addOperation(it.copy(memoName = newName)) }
  memoCache.deleteMemo(oldName)
  localWrites.rememberNewName(oldName, newName)
}

/** Nothing else clears the rejected operations of a memo that is settled. */
internal suspend fun SyncQueueRepository.removeRejected(memoName: String) =
  getAllOperations()
    .filter { it.status == SyncOperationStatus.FAILED && it.memoName == memoName }
    .forEach { removeOperation(it.id) }
