package space.be1ski.vibits.feature.sync.data

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.days

/**
 * What one sync leaves in the queue until the user answers: the conflicts, the refused changes and the later changes of the
 * same memos and of their days.
 */
internal class HeldOperations {
  private val ids = mutableSetOf<String>()

  fun add(id: String) {
    ids += id
  }

  /**
   * A change of a day can have been made on top of its held marks. Sent before them it would not fit its base, or they would undo it.
   * Marks hold nothing but their day: the name in them is only a reserve, and the other device can have moved the memo made with it.
   * @param continued the refused operations that [operation] goes in place of: they do not hold it, but what holds their days does
   * @param unsent the queue as it is now: an operation that has left it holds nothing any more
   * @param serverMemos the list as it is now: the other device can move a memo to another day during a sync
   */
  fun holds(
    operation: SyncOperation,
    continued: List<SyncOperation>,
    unsent: List<SyncOperation>,
    serverMemos: List<Memo>,
  ): Boolean {
    val days = (continued + operation).flatMap { it.days() }.toSet()
    return (unsent - continued.toSet()).filter { it.id in ids }.any { holder ->
      val holdsMemo = holder.type != SyncOperationType.MARKS && holder.memoName == operation.memoName
      holdsMemo || holder.daysToHold(serverMemos).any { it in days }
    }
  }

  private fun SyncOperation.daysToHold(serverMemos: List<Memo>): Set<LocalDate> {
    val serverMemo = if (type == SyncOperationType.MARKS) null else serverMemos.find { it.name == memoName }
    return days() + setOfNotNull(serverMemo?.let { parseDailyDateFromContent(it.content) })
  }
}
