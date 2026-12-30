package space.be1ski.vibits.feature.sync.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.feature.sync.data.platform.SyncOperationStore
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncStatus
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository

/**
 * Every suspend function is one call of the store and takes no lock: a lock taken by one caller inside a transaction
 * and by another outside of it would deadlock.
 */
@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class SyncQueueRepositoryImpl(
  private val store: SyncOperationStore,
) : SyncQueueRepository {
  override suspend fun addOperation(operation: SyncOperation) = store.upsertOperation(operation)

  override suspend fun getPendingOperations(): List<SyncOperation> = store.getPendingOperations()

  override suspend fun getAllOperations(): List<SyncOperation> = store.getAllOperations()

  override suspend fun updateStatus(
    id: String,
    status: SyncOperationStatus,
  ) = store.updateStatus(id, status)

  override suspend fun updateContent(
    id: String,
    content: String,
  ): Boolean = store.updateContent(id, content)

  override suspend fun removeOperation(id: String) = store.removeOperation(id)

  override suspend fun clearOperations(syncedOnly: Boolean) = store.clearOperations(syncedOnly)

  override suspend fun resetInProgressToPending() = store.resetInProgressToPending()

  override fun observeSyncStatus(): Flow<SyncStatus> =
    combine(
      store.observePendingCount(),
      store.observeFailedCount(),
    ) { pending, failed ->
      SyncStatus(
        pendingCount = pending,
        failedCount = failed,
      )
    }

  override suspend fun getSyncStatus(): SyncStatus {
    val operations = store.getAllOperations()
    return SyncStatus(
      pendingCount = operations.count { it.status == SyncOperationStatus.PENDING },
      failedCount = operations.count { it.status == SyncOperationStatus.FAILED },
    )
  }
}
