package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CompletableDeferred
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository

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

/** The Web build has neither a cache nor a queue. */
internal object CacheWithoutStorage : MemoCache by FakeMemoCache() {
  override suspend fun replaceMemos(memos: List<Memo>) = Unit

  override suspend fun upsertMemo(memo: Memo) = Unit
}

internal object QueueWithoutStorage : SyncQueueRepository by FakeSyncQueueRepository() {
  override suspend fun addOperation(operation: SyncOperation) = Unit
}
