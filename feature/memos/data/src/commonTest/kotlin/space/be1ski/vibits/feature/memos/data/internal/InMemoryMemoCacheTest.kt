package space.be1ski.vibits.feature.memos.data.internal

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

class InMemoryMemoCacheTest {
  private val cache = InMemoryMemoCache()

  // ========== Whether there is a list ==========

  @Test
  fun `when no list was stored then there is none`() =
    runTest {
      assertNull(cache.readMemos())
    }

  @Test
  fun `when an empty list is stored then it is a list`() =
    runTest {
      cache.replaceMemos(emptyList())

      assertEquals(emptyList(), cache.readMemos())
    }

  @Test
  fun `when the cache is cleared then there is no list until the next one is stored`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1")))

      cache.clear()

      assertNull(cache.readMemos())
      cache.replaceMemos(listOf(memo("memos/2")))
      assertEquals(listOf(memo("memos/2")), cache.readMemos())
    }

  @Test
  fun `when one memo is stored or deleted before the first list then there is still no list`() =
    runTest {
      cache.upsertMemo(memo("memos/1"))
      assertNull(cache.readMemos())

      cache.deleteMemo("memos/1")
      assertNull(cache.readMemos())
    }

  // ========== The list, as Room keeps it ==========

  @Test
  fun `when memos are read then the last updated comes first and those without a time come last`() =
    runTest {
      cache.replaceMemos(
        listOf(
          memo("memos/none", updateTime = null),
          memo("memos/old", updateTime = "2026-12-01T00:00:00Z"),
          memo("memos/new", updateTime = "2026-12-03T00:00:00Z"),
        ),
      )
      cache.upsertMemo(memo("memos/between", updateTime = "2026-12-02T00:00:00Z"))

      assertEquals(listOf("memos/new", "memos/between", "memos/old", "memos/none"), cache.readMemos()?.map { it.name })
    }

  @Test
  fun `when memos have the same time then they stay in the order in which they were stored`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/2"), memo("memos/1"), memo("memos/3")))

      cache.upsertMemo(memo("memos/2", content = "Changed"))

      assertEquals(listOf("memos/1", "memos/3", "memos/2"), cache.readMemos()?.map { it.name })
    }

  @Test
  fun `when memos are replaced then only the new ones are left`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2")))

      cache.replaceMemos(listOf(memo("memos/2", content = "Changed"), memo("memos/3")))

      assertEquals(listOf(memo("memos/2", content = "Changed"), memo("memos/3")), cache.readMemos())
    }

  @Test
  fun `when a list has a memo twice then it is stored once in its last place and with its last text`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2"), memo("memos/1", content = "Changed")))

      assertEquals(listOf(memo("memos/2"), memo("memos/1", content = "Changed")), cache.readMemos())
    }

  @Test
  fun `when a memo is deleted then the others stay`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2")))

      cache.deleteMemo("memos/1")

      assertEquals(listOf(memo("memos/2")), cache.readMemos())
    }

  private fun memo(
    name: String,
    content: String = "Text",
    updateTime: String? = "2026-12-01T00:00:00Z",
  ) = Memo(name = name, content = content, updateTime = updateTime?.let(Instant::parse))
}
