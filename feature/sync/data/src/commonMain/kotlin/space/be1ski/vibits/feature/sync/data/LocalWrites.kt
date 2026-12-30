package space.be1ski.vibits.feature.sync.data

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction

/**
 * One local write at a time, each in one transaction.
 * One instance for the app and the sync: with a lock of its own, each could write over what the other has just read.
 */
@Inject
@SingleIn(AppScope::class)
class LocalWrites(
  private val transaction: LocalTransaction,
) {
  private val mutex = Mutex()

  // Grows each time the online data is cleared: a sync that was asked for before that must not write any more.
  // The credentials cannot tell it: a renewed token of the same account leaves the data and the running sync valid.
  private var generation = 0

  // The screen has the old name of a memo until the sync ends, an open editor even longer.
  private val newNames = mutableMapOf<String, String>()

  suspend operator fun <R> invoke(block: suspend () -> R): R = mutex.withLock { transaction(block) }

  /**
   * For a block that only reads: it waits for a write in progress and needs no transaction.
   */
  suspend fun <R> whileIdle(block: suspend () -> R): R = mutex.withLock { block() }

  suspend fun currentGeneration(): Int = mutex.withLock { generation }

  /**
   * For a block that only reads. Without a transaction it also works when the database can only be read.
   */
  suspend fun <R> withGeneration(
    expected: Int,
    block: () -> R,
  ): R =
    mutex.withLock {
      checkGeneration(expected)
      block()
    }

  suspend fun <R> inGeneration(
    expected: Int,
    block: suspend () -> R,
  ): R =
    mutex.withLock {
      checkGeneration(expected)
      transaction(block)
    }

  /** Called inside a write. If that is rolled back, the memo is still known by its old name. */
  fun rememberNewName(
    oldName: String,
    newName: String,
  ) {
    newNames[oldName] = newName
  }

  /**
   * Called inside a write.
   * @param isKnown whether the cache or the queue has a memo of the name
   * @return the first known one of [name] and the names its memo got later, or the last of them
   */
  fun presentName(
    name: String,
    isKnown: (String) -> Boolean,
  ): String {
    val names = generateSequence(name) { newNames[it] }
    return names.firstOrNull(isKnown) ?: names.last()
  }

  private fun checkGeneration(expected: Int) = check(generation == expected) { "The online data was cleared during the sync" }

  /**
   * @param block returns whether it has cleared the data. If not, the data and a running sync stay valid.
   * @param afterwards changes the credentials that belong to the data. It runs after the commit, a process that dies
   * inside the transaction would leave the new credentials with the old data, and under the lock, so no sync sees one
   * change without the other.
   */
  suspend fun clear(
    block: suspend () -> Boolean,
    afterwards: () -> Unit,
  ): Boolean =
    mutex.withLock {
      val isCleared = transaction(block)
      if (isCleared) {
        generation += 1
        newNames.clear()
        afterwards()
      }
      isCleared
    }
}
