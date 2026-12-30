package space.be1ski.vibits.feature.sync.domain.usecase

import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.Judgement
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.days
import space.be1ski.vibits.feature.sync.domain.model.isTakenBack
import space.be1ski.vibits.feature.sync.domain.model.markChanges

/**
 * Judges an unsent operation against the memos the server has when its turn comes.
 * An operation that lacks its name, its text or readable marks asks for nothing, so it is done.
 */
object JudgeOperationUseCase {
  /**
   * @param wasTried a request of this sync for the operation got no answer, so it may have arrived
   * @param laterOperations the unsent operations queued after it
   */
  operator fun invoke(
    operation: SyncOperation,
    wasTried: Boolean,
    laterOperations: List<SyncOperation>,
    serverMemos: List<Memo>,
  ): Judgement {
    val name = operation.memoName ?: return Judgement.Done
    val laterChanges = laterOperations.changesOf(name)
    val serverMemo = serverMemos.find { it.name == name }
    return when (operation.type) {
      SyncOperationType.CREATE -> judgeCreate(operation, wasTried, laterOperations, serverMemo)
      SyncOperationType.UPDATE -> judgeUpdate(operation, name, laterChanges, serverMemo)
      SyncOperationType.DELETE -> judgeDelete(operation, name, laterOperations, serverMemo)
      SyncOperationType.MARKS -> operation.markChanges(serverMemos).firstOrNull()?.let { Judgement.Send(it) } ?: Judgement.Done
    }
  }

  private fun judgeCreate(
    create: SyncOperation,
    wasTried: Boolean,
    laterOperations: List<SyncOperation>,
    serverMemo: Memo?,
  ): Judgement {
    val content = create.content
    return when {
      content == null || serverMemo != null -> Judgement.Done
      !wasTried && create.isNeededByNone(laterOperations) -> Judgement.Done
      else -> Judgement.Send(DailyMemoChange.Create(content))
    }
  }

  private fun judgeUpdate(
    update: SyncOperation,
    name: String,
    laterChanges: List<SyncOperation>,
    serverMemo: Memo?,
  ): Judgement {
    val content = update.content
    return when {
      content == null || serverMemo?.content == content -> Judgement.Done
      serverMemo != null && serverMemo.isBaseOf(update) -> Judgement.Send(DailyMemoChange.Update(name, content))
      serverMemo == null && laterChanges.endDeleted() -> Judgement.Done
      else -> Judgement.Conflict
    }
  }

  private fun judgeDelete(
    delete: SyncOperation,
    name: String,
    laterOperations: List<SyncOperation>,
    serverMemo: Memo?,
  ): Judgement =
    when {
      delete.isTakenBack(laterOperations) -> Judgement.Withdrawn
      serverMemo == null -> Judgement.Done
      serverMemo.isBaseOf(delete) -> Judgement.Send(DailyMemoChange.Delete(name))
      else -> Judgement.Conflict
    }

  /** The memo ends deleted, and no marks were set on it before that: without it they would go to another memo of the day. */
  private fun SyncOperation.isNeededByNone(laterOperations: List<SyncOperation>): Boolean {
    val laterChanges = laterOperations.changesOf(memoName)
    val days = (laterChanges + this).flatMap { it.days() }
    val untilDeleted = laterOperations.dropLastWhile { it != laterChanges.lastOrNull() }
    return laterChanges.endDeleted() && untilDeleted.none { it.type == SyncOperationType.MARKS && it.days().any { day -> day in days } }
  }

  private fun List<SyncOperation>.changesOf(name: String?): List<SyncOperation> = filter { it.memoName == name }

  private fun List<SyncOperation>.endDeleted(): Boolean = lastOrNull()?.type == SyncOperationType.DELETE

  /** Older versions of the app did not store the text a change was made on, only its time. */
  private fun Memo.isBaseOf(change: SyncOperation): Boolean {
    val isNewer = updateTime?.let { it > change.createdAt } == true
    return change.baseContent?.let { it == content } ?: !isNewer
  }
}
