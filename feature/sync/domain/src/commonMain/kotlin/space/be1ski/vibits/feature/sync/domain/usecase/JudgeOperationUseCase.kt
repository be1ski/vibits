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
 * The refused text changes that [change] was made on, oldest first: [change] goes in place of them.
 * There are none if another operation of the memo, or one that concerns a day of theirs, stands between the first of them
 * and [change]: it was made on that operation too and has to wait for it.
 * There are none either if [change] is not in the queue any more: what is refused there now can have been made after it.
 * @param unsent the unsent operations in queue order
 */
fun continuedRefusals(
  change: SyncOperation,
  unsent: List<SyncOperation>,
): List<SyncOperation> {
  if (unsent.none { it.id == change.id }) return emptyList()
  val earlier = unsent.takeWhile { it.id != change.id }
  val chain = ArrayDeque<SyncOperation>()
  var base = change.baseContent
  earlier.filter { it.isRefused && it.memoName == change.memoName }.asReversed().forEach {
    if (base != null && it.content == base) {
      chain.addFirst(it)
      base = it.baseContent
    }
  }
  val days = chain.flatMap { it.days() }.toSet()
  val inBetween = earlier.dropWhile { it.id != chain.firstOrNull()?.id } - chain.toSet()
  val isInterrupted = inBetween.any { it.memoName == change.memoName || it.days().any { day -> day in days } }
  return if (isInterrupted) emptyList() else chain
}

/**
 * Judges an unsent operation against the memos the server has when its turn comes.
 * An operation that lacks its name, its text or readable marks asks for nothing, so it is done.
 */
object JudgeOperationUseCase {
  /**
   * @param wasTried a request of this sync for the operation got no answer, so it may have arrived
   * @param laterOperations the unsent operations queued after it
   * @param continued the [continuedRefusals] of the operation: the server can have the text of each of them
   */
  operator fun invoke(
    operation: SyncOperation,
    wasTried: Boolean,
    laterOperations: List<SyncOperation>,
    serverMemos: List<Memo>,
    continued: List<SyncOperation>,
  ): Judgement {
    val name = operation.memoName ?: return Judgement.Done
    val laterChanges = laterOperations.changesOf(name)
    val serverMemo = serverMemos.find { it.name == name }
    return when (operation.type) {
      SyncOperationType.CREATE -> judgeCreate(operation, wasTried, laterOperations, serverMemo)
      SyncOperationType.UPDATE ->
        if (serverMemo == null && continued.firstOrNull()?.type == SyncOperationType.CREATE) {
          judgeCreate(operation, wasTried, laterOperations, serverMemo)
        } else {
          judgeUpdate(operation, name, laterChanges, serverMemo, continued)
        }
      SyncOperationType.DELETE -> judgeDelete(operation, name, laterOperations, serverMemo, continued)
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
    continued: List<SyncOperation>,
  ): Judgement {
    val content = update.content
    return when {
      content == null || serverMemo?.content == content -> Judgement.Done
      serverMemo != null && serverMemo.isBaseOf(update, continued) -> Judgement.Send(DailyMemoChange.Update(name, content))
      serverMemo == null && laterChanges.endDeleted() -> Judgement.Done
      else -> Judgement.Conflict
    }
  }

  private fun judgeDelete(
    delete: SyncOperation,
    name: String,
    laterOperations: List<SyncOperation>,
    serverMemo: Memo?,
    continued: List<SyncOperation>,
  ): Judgement =
    when {
      delete.isTakenBack(laterOperations) -> Judgement.Withdrawn
      serverMemo == null -> Judgement.Done
      serverMemo.isBaseOf(delete, continued) -> Judgement.Send(DailyMemoChange.Delete(name))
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

  /** A refused change can have arrived all the same, when only the answer to its first try was lost. */
  private fun Memo.isBaseOf(
    change: SyncOperation,
    continued: List<SyncOperation>,
  ): Boolean = isBaseOf(change) || continued.any { content == it.baseContent || content == it.content }

  /** Older versions of the app did not store the text a change was made on, only its time. */
  private fun Memo.isBaseOf(change: SyncOperation): Boolean {
    val isNewer = updateTime?.let { it > change.createdAt } == true
    return change.baseContent?.let { it == content } ?: !isNewer
  }
}
