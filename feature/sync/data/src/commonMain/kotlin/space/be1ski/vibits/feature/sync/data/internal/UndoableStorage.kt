package space.be1ski.vibits.feature.sync.data.internal

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching

/**
 * One instance per page: a transaction can only undo what was written through the instance it runs on.
 */
internal class UndoableStorage(
  private val storage: BrowserStorage,
) : BrowserStorage by storage {
  private val _changes = MutableStateFlow(0)

  /** Another value after every write of this page. Those of another tab are not seen here. */
  val changes: StateFlow<Int> = _changes.asStateFlow()

  private var writesOfBlock: MutableList<Write>? = null

  override fun set(
    key: String,
    value: String,
  ) = write(key) { storage.set(key, value) }

  override fun remove(key: String) = write(key) { storage.remove(key) }

  /**
   * Undoes the writes of the [block] when it throws or is cancelled. [changes] tells of all of them at once, afterwards:
   * a subscriber can run at the moment it is told, and would see the middle of the block.
   * Not nested, and the block must not wait for anything outside of it: a write made meanwhile would be undone with it.
   */
  suspend fun <R> allOrNothing(block: suspend () -> R): R {
    val writes = mutableListOf<Write>()
    writesOfBlock = writes
    val result =
      try {
        runSuspendCatching { block() }
      } catch (cancellation: CancellationException) {
        Result.failure(cancellation)
      }
    writesOfBlock = null
    result.onFailure { failure -> undo(writes).forEach(failure::addSuppressed) }
    _changes.value += 1
    return result.getOrThrow()
  }

  private inline fun write(
    key: String,
    change: () -> Unit,
  ) {
    val valueBefore = storage.get(key)
    change()
    val writes = writesOfBlock
    if (writes == null) _changes.value += 1 else writes += Write(key, valueBefore)
  }

  /**
   * The last write first: so every step goes back to a state that had room in the storage.
   * @return the failures: another tab can have taken the room
   */
  private suspend fun undo(writes: List<Write>): List<Throwable> =
    writes.asReversed().mapNotNull { (key, valueBefore) ->
      runSuspendCatching {
        if (valueBefore == null) storage.remove(key) else storage.set(key, valueBefore)
      }.exceptionOrNull()
    }
}

private data class Write(
  val key: String,
  val valueBefore: String?,
)
