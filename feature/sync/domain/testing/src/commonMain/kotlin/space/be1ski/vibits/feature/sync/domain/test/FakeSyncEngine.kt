package space.be1ski.vibits.feature.sync.domain.test

import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncResult

class FakeSyncEngine : SyncEngine {
  var performSyncResult: SyncResult = SyncResult.Success(emptyList(), emptyList())
  var resolveConflictsResult: SyncResult = SyncResult.Success(emptyList(), emptyList())
  var answerRefusedResult: SyncResult = SyncResult.Success(emptyList(), emptyList())
  var performSyncCallCount: Int = 0
  val answers = mutableListOf<Pair<List<SyncConflict>, ConflictChoice>>()
  val refusalAnswers = mutableListOf<Pair<List<SyncOperation>, RefusalChoice>>()
  override var isSyncing: Boolean = false

  override suspend fun performSync(): SyncResult {
    performSyncCallCount += 1
    return performSyncResult
  }

  override suspend fun resolveConflicts(
    conflicts: List<SyncConflict>,
    choice: ConflictChoice,
  ): SyncResult {
    answers += conflicts to choice
    return resolveConflictsResult
  }

  override suspend fun answerRefused(
    shown: List<SyncOperation>,
    choice: RefusalChoice,
  ): SyncResult {
    refusalAnswers += shown to choice
    return answerRefusedResult
  }
}
