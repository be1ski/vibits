package space.be1ski.vibits.feature.sync.data.platform

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus

actual fun createSyncOperationStore(): SyncOperationStore = WasmSyncOperationStore()

@Suppress("TooManyFunctions")
private class WasmSyncOperationStore : SyncOperationStore {
  override suspend fun getPendingOperations(): List<SyncOperation> = emptyList()

  override suspend fun getAllOperations(): List<SyncOperation> = emptyList()

  override suspend fun upsertOperation(operation: SyncOperation) = Unit

  override suspend fun updateStatus(
    id: String,
    status: SyncOperationStatus,
  ) = Unit

  override suspend fun updateContent(
    id: String,
    content: String,
  ): Boolean = false

  override suspend fun removeOperation(id: String) = Unit

  override suspend fun clearOperations(syncedOnly: Boolean) = Unit

  override suspend fun resetInProgressToPending() = Unit

  override fun observePendingCount(): Flow<Int> = flowOf(0)

  override fun observeFailedCount(): Flow<Int> = flowOf(0)
}
