package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CompletableDeferred
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository

/** addOperation waits for the gate, so a local write holds the lock. */
internal class GatedQueue(
  private val queue: SyncQueueRepository,
  private val gate: CompletableDeferred<Unit>,
) : SyncQueueRepository by queue {
  override suspend fun addOperation(operation: SyncOperation) {
    gate.await()
    queue.addOperation(operation)
  }
}
