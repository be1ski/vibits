package space.be1ski.vibits.feature.sync.domain.usecase

import space.be1ski.vibits.feature.habits.domain.model.DailyMemoChange
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.markChanges
import space.be1ski.vibits.feature.sync.domain.model.unsentInEffect

/**
 * Lays the unsent operations, given in queue order, over the memos: the last text of a memo decides,
 * marks change the text they find at their place in the queue.
 */
object ApplyUnsentOperationsUseCase {
  operator fun invoke(
    memos: List<Memo>,
    operations: List<SyncOperation>,
  ): List<Memo> {
    val view = memos.associateByTo(LinkedHashMap()) { it.name }
    val createTimes = view.mapValuesTo(HashMap()) { it.value.createTime }

    operations.unsentInEffect().forEach { operation ->
      val operationName = operation.memoName ?: return@forEach

      fun setText(
        name: String,
        content: String,
      ) {
        // A known memo can lack its create time. It must not get one here: the first created memo of a day takes the new marks.
        if (name !in createTimes) createTimes[name] = operation.createdAt
        view[name] = Memo(name = name, content = content, createTime = createTimes[name], updateTime = operation.createdAt)
      }

      changesOf(operation, operationName, view.values.toList()).forEach { change ->
        when (change) {
          is DailyMemoChange.Create -> setText(operationName, change.content)
          is DailyMemoChange.Update -> setText(change.name, change.content)
          is DailyMemoChange.Delete -> view.remove(change.name)
        }
      }
    }
    return view.values.toList()
  }

  private fun changesOf(
    operation: SyncOperation,
    name: String,
    memos: List<Memo>,
  ): List<DailyMemoChange> =
    when (operation.type) {
      SyncOperationType.CREATE -> listOfNotNull(operation.content?.let { DailyMemoChange.Create(it) })
      SyncOperationType.UPDATE -> listOfNotNull(operation.content?.let { DailyMemoChange.Update(name, it) })
      SyncOperationType.DELETE -> listOf(DailyMemoChange.Delete(name))
      SyncOperationType.MARKS -> operation.markChanges(memos)
    }
}
