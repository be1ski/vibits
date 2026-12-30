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

  suspend operator fun <R> invoke(block: suspend () -> R): R = mutex.withLock { transaction(block) }

  /**
   * For a block that only reads: it waits for a write in progress and needs no transaction.
   */
  suspend fun <R> whileIdle(block: suspend () -> R): R = mutex.withLock { block() }
}
