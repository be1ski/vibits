package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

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

  @Test
  fun `when there are unsent changes then clearOnlineDataIfSent leaves the generation alone`() =
    runTest {
      val localWrites = LocalWrites(FakeLocalTransaction)
      val repository = OfflineFirstMemosRepository(FakeMemoCache(), FakeSyncQueueRepository(), localWrites)
      repository.createMemoLocally("unsent")
      val generation = localWrites.currentGeneration()

      assertFalse(repository.clearOnlineDataIfSent(afterwards = { steps += "afterwards" }))

      assertEquals(generation, localWrites.currentGeneration())
      assertEquals(emptyList(), steps)
    }

  @Test
  fun `when clearOnlineDataIfSent clears then the generation grows once, before the step afterwards`() =
    runTest {
      val localWrites = LocalWrites(FakeLocalTransaction)
      val repository = OfflineFirstMemosRepository(FakeMemoCache(), FakeSyncQueueRepository(), localWrites)
      val generation = localWrites.currentGeneration()

      assertTrue(repository.clearOnlineDataIfSent(afterwards = {}))
      assertEquals(generation + 1, localWrites.currentGeneration())

      assertFailsWith<IllegalStateException> { repository.clearOnlineDataIfSent(afterwards = { error("keychain locked") }) }
      assertEquals(generation + 2, localWrites.currentGeneration())
    }

  @Test
  fun `when the clearing of clearOnlineDataIfSent cannot be committed then neither the generation nor the step afterwards follows`() =
    runTest {
      val transaction =
        object : LocalTransaction {
          override suspend fun <R> invoke(block: suspend () -> R): R = error("disk I/O error, not committed: ${block()}")
        }
      val localWrites = LocalWrites(transaction)
      val repository = OfflineFirstMemosRepository(FakeMemoCache(), FakeSyncQueueRepository(), localWrites)
      val generation = localWrites.currentGeneration()

      assertFailsWith<IllegalStateException> { repository.clearOnlineDataIfSent(afterwards = { steps += "afterwards" }) }

      assertEquals(generation, localWrites.currentGeneration())
      assertEquals(emptyList(), steps)
    }

  @Test
  fun `when a memo got new names then the first known one counts, or the last when none is known`() {
    val localWrites = LocalWrites(FakeLocalTransaction)
    localWrites.rememberNewName("memos/1", "memos/2")
    localWrites.rememberNewName("memos/2", "memos/3")

    fun presentName(vararg known: String) = localWrites.presentName("memos/1") { it in known }

    assertEquals("memos/3", presentName())
    assertEquals("memos/3", presentName("memos/3"))
    // The second write was rolled back.
    assertEquals("memos/2", presentName("memos/2"))
    assertEquals("memos/1", presentName("memos/1", "memos/2", "memos/3"))
    assertEquals("memos/other", localWrites.presentName("memos/other") { false })
  }

  @Test
  fun `when the online data is cleared then the new names are forgotten, and not when it stays`() =
    runTest {
      val localWrites = LocalWrites(FakeLocalTransaction)
      localWrites.rememberNewName("memos/1", "memos/2")

      localWrites.clear(block = { false }, afterwards = {})
      assertEquals("memos/2", localWrites.presentName("memos/1") { false })

      localWrites.clear(block = { true }, afterwards = {})
      assertEquals("memos/1", localWrites.presentName("memos/1") { false })
    }

  private fun repository(transaction: LocalTransaction) =
    OfflineFirstMemosRepository(FakeMemoCache(), FakeSyncQueueRepository(), LocalWrites(transaction))
}
