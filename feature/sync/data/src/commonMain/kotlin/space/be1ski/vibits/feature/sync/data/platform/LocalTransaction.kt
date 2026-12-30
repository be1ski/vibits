package space.be1ski.vibits.feature.sync.data.platform

/**
 * Runs a block that writes to the memo cache and the sync queue: all of its writes are stored or none.
 */
interface LocalTransaction {
  suspend operator fun <R> invoke(block: suspend () -> R): R
}

expect fun createLocalTransaction(): LocalTransaction
