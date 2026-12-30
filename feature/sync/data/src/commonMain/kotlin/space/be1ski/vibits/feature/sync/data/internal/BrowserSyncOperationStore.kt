package space.be1ski.vibits.feature.sync.data.internal

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.sync.data.platform.SyncOperationStore
import space.be1ski.vibits.feature.sync.domain.SyncLogTags
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.time.Instant

private const val TAG = SyncLogTags.OFFLINE_FIRST_MEMOS
private const val KEY_PREFIX = "vibits_sync_operation_"

/**
 * One entry per operation, and nothing in memory: another tab can change the queue at any time.
 */
internal class BrowserSyncOperationStore(
  private val storage: UndoableStorage,
) : SyncOperationStore {
  private val loggedIds = mutableSetOf<String>()

  override suspend fun getAllOperations(): List<SyncOperation> = readEntries().map { it.toOperation() }

  override suspend fun upsertOperation(operation: SyncOperation) {
    val entries = readEntries()
    val existing = entries.find { it.id == operation.id }
    val place =
      if (existing == null) {
        (entries.mapNotNull { it.stored?.place }.maxOrNull() ?: 0) + 1
      } else {
        checkNotNull(existing.stored) { "The stored operation ${operation.id} cannot be read and is not written over" }.place
      }
    storage.set(KEY_PREFIX + operation.id, StoredOperation(operation, place).toValue())
  }

  override suspend fun updateStatus(
    id: String,
    status: SyncOperationStatus,
  ) {
    val key = KEY_PREFIX + id
    val stored = storage.get(key)?.let(::readStoredOperation) ?: return
    storage.set(key, stored.copy(status = status).toValue())
  }

  override suspend fun removeOperation(id: String) = storage.remove(KEY_PREFIX + id)

  override suspend fun clearOperations(syncedOnly: Boolean) =
    readEntries()
      .filter { !syncedOnly || it.stored?.status == SyncOperationStatus.SYNCED }
      .forEach { removeOperation(it.id) }

  override suspend fun resetInProgressToPending() =
    readEntries()
      .filter { it.stored?.status == SyncOperationStatus.IN_PROGRESS }
      .forEach { updateStatus(it.id, SyncOperationStatus.PENDING) }

  override fun observePendingCount(): Flow<Int> =
    storage.changes.map { getAllOperations().count { it.status == SyncOperationStatus.PENDING } }.distinctUntilChanged()

  override fun observeRefused(): Flow<List<SyncOperation>> =
    storage.changes.map { getAllOperations().filter { it.isRefused } }.distinctUntilChanged()

  /** In the order of the queue. Only two tabs can give the same place, and what cannot be read has none. */
  private fun readEntries(): List<Entry> =
    storage
      .keys()
      .filter { it.startsWith(KEY_PREFIX) }
      .mapNotNull { key -> storage.get(key)?.let { Entry(key.removePrefix(KEY_PREFIX), it, readStoredOperation(it)) } }
      .onEach { if (it.stored == null && loggedIds.add(it.id)) Log.w(TAG, "A stored operation cannot be read: $KEY_PREFIX${it.id}") }
      .sortedWith(compareBy<Entry, Long?>(nullsLast()) { it.stored?.place }.thenBy { it.id })
}

private class Entry(
  val id: String,
  val value: String,
  val stored: StoredOperation?,
) {
  /** What cannot be read is a leftover: nothing sends it, and the user sees its text and can discard it. */
  fun toOperation(): SyncOperation =
    stored?.toOperation(id)
      ?: SyncOperation(
        id = id,
        type = SyncOperationType.UPDATE,
        content = value,
        createdAt = Instant.fromEpochMilliseconds(0),
        status = SyncOperationStatus.FAILED,
      )
}
