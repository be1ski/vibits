package space.be1ski.vibits.feature.sync.domain.repository

import kotlinx.coroutines.flow.Flow
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus

interface SyncQueueRepository {
  fun observeSyncStatus(): Flow<SyncStatus>

  suspend fun addOperation(operation: SyncOperation)

  suspend fun getAllOperations(): List<SyncOperation>

  suspend fun updateStatus(
    id: String,
    status: SyncOperationStatus,
  )

  suspend fun removeOperation(id: String)

  /**
   * @param syncedOnly If true, only clears synced operations. If false, clears all.
   */
  suspend fun clearOperations(syncedOnly: Boolean)

  /** Resets IN_PROGRESS operations back to PENDING to recover from crashes during sync. */
  suspend fun resetInProgressToPending()
}
