package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction

/** Only runs the block; the rollback is tested on a real database in RoomTransactionTest. */
internal object FakeLocalTransaction : LocalTransaction {
  override suspend fun <R> invoke(block: suspend () -> R): R = block()
}
