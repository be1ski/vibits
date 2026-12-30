package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class LocalWritesTest {
  private val steps = mutableListOf<String>()

  @Test
  fun `when the online data is cleared then the step afterwards runs outside of the transaction`() =
    runTest {
      val transaction =
        object : LocalTransaction {
          override suspend fun <R> invoke(block: suspend () -> R): R {
            steps += "begin"
            return block().also { steps += "commit" }
          }
        }

      repository(transaction).clearOnlineData(afterwards = { steps += "afterwards" })

      assertEquals(listOf("begin", "commit", "afterwards"), steps)
    }

  @Test
  fun `when the clearing cannot be committed then the step afterwards does not run`() =
    runTest {
      val transaction =
        object : LocalTransaction {
          override suspend fun <R> invoke(block: suspend () -> R): R = error("disk I/O error, not committed: ${block()}")
        }

      assertFailsWith<IllegalStateException> { repository(transaction).clearOnlineData(afterwards = { steps += "afterwards" }) }

      assertEquals(emptyList(), steps)
    }

  private fun repository(transaction: LocalTransaction) =
    OfflineFirstMemosRepository(FakeMemoCache(), FakeSyncQueueRepository(), LocalWrites(transaction))
}
