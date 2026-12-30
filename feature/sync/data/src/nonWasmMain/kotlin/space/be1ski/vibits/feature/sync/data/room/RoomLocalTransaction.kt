package space.be1ski.vibits.feature.sync.data.room

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection
import space.be1ski.vibits.feature.memos.data.room.MemoDatabase
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction

/**
 * The database is opened by the first call: a failure to open it belongs to the caller, not to the creation of the graph.
 */
internal class RoomLocalTransaction(
  private val database: () -> MemoDatabase,
) : LocalTransaction {
  override suspend fun <R> invoke(block: suspend () -> R): R = database().useWriterConnection { it.immediateTransaction { block() } }
}
