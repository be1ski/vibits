package space.be1ski.vibits.feature.sync.data

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.habits.domain.usecase.parseDailyDateFromContent
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.days

/**
 * What one sync leaves in the queue until its conflicts are answered: the later changes of the same memos and of their days.
 */
internal class HeldOperations {
  private val names = mutableSetOf<String>()
  private val dates = mutableSetOf<LocalDate>()

  /** A change of a day can have been made on top of its held marks. Sent before them it would not fit its base, or they would undo it. */
  fun holds(operation: SyncOperation): Boolean = operation.memoName in names || operation.days().any { it in dates }

  fun add(
    textChange: SyncOperation,
    serverMemo: Memo?,
  ) {
    textChange.memoName?.let { names += it }
    dates += textChange.days()
    serverMemo?.let { parseDailyDateFromContent(it.content) }?.let { dates += it }
  }
}
