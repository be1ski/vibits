package space.be1ski.vibits.feature.sync.domain.usecase

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType

/**
 * Lays the unsent operations, given in queue order, over the memos: the last operation of a memo decides.
 */
object ApplyUnsentOperationsUseCase {
  operator fun invoke(
    memos: List<Memo>,
    operations: List<SyncOperation>,
  ): List<Memo> {
    val view = memos.associateByTo(LinkedHashMap()) { it.name }
    val createTimes = view.mapValuesTo(HashMap()) { it.value.createTime }

    operations.filter { it.isUnsent }.forEach { operation ->
      val name = operation.memoName ?: return@forEach
      val content = operation.content
      if (operation.type == SyncOperationType.DELETE) {
        view.remove(name)
      } else if (content != null) {
        val createTime = createTimes.getOrPut(name) { operation.createdAt }
        view[name] = Memo(name = name, content = content, createTime = createTime, updateTime = operation.createdAt)
      }
    }
    return view.values.toList()
  }
}
