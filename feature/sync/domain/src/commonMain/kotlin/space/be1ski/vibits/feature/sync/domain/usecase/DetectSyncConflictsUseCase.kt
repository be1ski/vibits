package space.be1ski.vibits.feature.sync.domain.usecase

import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.time.Instant

private const val TAG = SyncLogTags.SYNC_ENGINE

/**
 * Checks the last operation of each memo, because it decides what the memo becomes.
 * Its text goes back to the first of them, so a change on the server is newer if it came after that one:
 * after the CREATE, whose time the server stores, or after the earliest one, because the clock can have been set back.
 */
object DetectSyncConflictsUseCase {
  operator fun invoke(
    pendingOperations: List<SyncOperation>,
    localMemos: List<Memo>,
    serverMemos: List<Memo>,
  ): List<SyncConflict> {
    val serverMemosByName = serverMemos.associateBy { it.name }
    val localMemosByName = localMemos.associateBy { it.name }

    return pendingOperations.groupBy { it.memoName }.values.mapNotNull { operations ->
      val operation = operations.last()
      val memoName = operation.memoName ?: return@mapNotNull null
      val create = operations.find { it.type == SyncOperationType.CREATE }
      val changedAt = create?.createdAt ?: operations.minOf { it.createdAt }
      val serverMemo = serverMemosByName[memoName]
      when (operation.type) {
        SyncOperationType.CREATE -> null
        SyncOperationType.UPDATE ->
          if (serverMemo == null && create != null) {
            null
          } else {
            detectUpdateConflict(operation, changedAt, serverMemo, localMemosByName[memoName])
          }
        SyncOperationType.DELETE -> detectDeleteConflict(operation, changedAt, serverMemo)
      }
    }
  }

  private fun detectUpdateConflict(
    operation: SyncOperation,
    changedAt: Instant,
    serverMemo: Memo?,
    localMemo: Memo?,
  ): SyncConflict? =
    when {
      serverMemo == null -> {
        Log.d(TAG, "UPDATE conflict: '${operation.memoName}' deleted on server but modified locally")
        SyncConflict(
          operation = operation,
          localMemo = localMemo,
          serverMemo = null,
          conflictType = ConflictType.DELETED_ON_SERVER,
        )
      }
      serverMemo.content == operation.content -> null
      localMemo != null && serverMemo.isNewerThan(changedAt) -> {
        Log.d(
          TAG,
          "UPDATE conflict: '${operation.memoName}' server newer (server=${serverMemo.updateTime}, op=$changedAt)",
        )
        SyncConflict(
          operation = operation,
          localMemo = localMemo,
          serverMemo = serverMemo,
          conflictType = ConflictType.SERVER_NEWER,
        )
      }
      else -> null
    }

  private fun detectDeleteConflict(
    operation: SyncOperation,
    changedAt: Instant,
    serverMemo: Memo?,
  ): SyncConflict? =
    serverMemo
      ?.takeIf { it.isNewerThan(changedAt) }
      ?.let {
        Log.d(
          TAG,
          "DELETE conflict: '${operation.memoName}' modified on server after delete (server=${serverMemo.updateTime}, op=$changedAt)",
        )
        SyncConflict(
          operation = operation,
          localMemo = null,
          serverMemo = serverMemo,
          conflictType = ConflictType.SERVER_NEWER,
        )
      }

  private fun Memo.isNewerThan(time: Instant): Boolean = updateTime?.let { it > time } == true
}
