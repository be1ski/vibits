package space.be1ski.vibits.feature.sync.data.room

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.feature.memos.data.room.sync.SyncOperationDao
import space.be1ski.vibits.feature.sync.data.platform.SyncOperationStore
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus

internal class RoomSyncOperationStore(
  private val syncOperationDao: () -> SyncOperationDao,
) : SyncOperationStore {
  override suspend fun getPendingOperations(): List<SyncOperation> =
    syncOperationDao().getPending().map(SyncOperationEntityMapper::toDomain)

  override suspend fun getAllOperations(): List<SyncOperation> = syncOperationDao().getAll().map(SyncOperationEntityMapper::toDomain)

  override suspend fun upsertOperation(operation: SyncOperation) {
    syncOperationDao().upsert(SyncOperationEntityMapper.toEntity(operation))
  }

  override suspend fun updateStatus(
    id: String,
    status: SyncOperationStatus,
  ) {
    syncOperationDao().updateStatus(id, status.name)
  }

  override suspend fun updateMemoName(
    id: String,
    memoName: String,
  ) {
    syncOperationDao().updateMemoName(id, memoName)
  }

  override suspend fun updateContent(
    id: String,
    content: String,
  ): Boolean = syncOperationDao().updateContent(id, content) > 0

  override suspend fun removeOperation(id: String) {
    syncOperationDao().deleteById(id)
  }

  override suspend fun clearOperations(syncedOnly: Boolean) {
    if (syncedOnly) {
      syncOperationDao().clearSynced()
    } else {
      syncOperationDao().clearAll()
    }
  }

  override suspend fun resetInProgressToPending() {
    syncOperationDao().resetInProgressToPending()
  }

  override fun observePendingCount(): Flow<Int> = syncOperationDao().observePendingCount()

  override fun observeFailedCount(): Flow<Int> = syncOperationDao().observeFailedCount()

  override suspend fun getPendingCount(): Int = syncOperationDao().getPendingCount()

  override suspend fun getFailedCount(): Int = syncOperationDao().getFailedCount()
}
