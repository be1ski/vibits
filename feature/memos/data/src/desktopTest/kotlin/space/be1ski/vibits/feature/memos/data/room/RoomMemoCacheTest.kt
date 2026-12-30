package space.be1ski.vibits.feature.memos.data.room

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.domain.model.Memo
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RoomMemoCacheTest {
  private val directory = createTempDirectory("vibits-memo-cache").toFile()
  private var database = openMemoDatabase(File(directory, "memos.db"))
  private val cache = RoomMemoCache { database.memoDao() }

  @AfterTest
  fun tearDown() {
    database.close()
    directory.deleteRecursively()
  }

  @Test
  fun `when the database is reopened then every field of a memo is read back`() =
    runTest {
      val memo =
        Memo(
          name = "memos/1",
          content = "Привет, #habits",
          createTime = Instant.parse("2026-12-01T08:00:00.123Z"),
          updateTime = Instant.parse("2026-12-02T09:30:00.456Z"),
        )
      cache.upsertMemo(memo)

      reopen()

      assertEquals(listOf(memo), cache.readMemos())
    }

  @Test
  fun `when a memo has no times then they are read back as null`() =
    runTest {
      val memo = Memo(name = "memos/1", content = "No times", createTime = null, updateTime = null)
      cache.upsertMemo(memo)

      reopen()

      assertEquals(listOf(memo), cache.readMemos())
    }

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

      assertEquals(listOf("memos/new", "memos/old", "memos/none"), cache.readMemos().map { it.name })
    }

  @Test
  fun `when memos are replaced then only the new ones are left`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2")))

      cache.replaceMemos(listOf(memo("memos/2", content = "Changed"), memo("memos/3")))

      assertEquals(
        mapOf("memos/2" to "Changed", "memos/3" to "Text"),
        cache.readMemos().associate { it.name to it.content },
      )
    }

  @Test
  fun `when memos are replaced with an empty list then none are left`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1")))

      cache.replaceMemos(emptyList())

      assertEquals(emptyList(), cache.readMemos())
    }

  @Test
  fun `when a stored memo is upserted then it is changed and the others stay`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2")))

      cache.upsertMemo(memo("memos/1", content = "Changed"))

      assertEquals(
        mapOf("memos/1" to "Changed", "memos/2" to "Text"),
        cache.readMemos().associate { it.name to it.content },
      )
    }

  @Test
  fun `when a memo is deleted then the others stay`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2")))

      cache.deleteMemo("memos/1")

      assertEquals(listOf("memos/2"), cache.readMemos().map { it.name })
    }

  @Test
  fun `when the cache is cleared then it stays empty after reopening`() =
    runTest {
      cache.replaceMemos(listOf(memo("memos/1"), memo("memos/2")))

      cache.clear()
      reopen()

      assertEquals(emptyList(), cache.readMemos())
    }

  private fun reopen() {
    database.close()
    database = openMemoDatabase(File(directory, "memos.db"))
  }

  private fun memo(
    name: String,
    content: String = "Text",
    updateTime: String? = "2026-12-01T00:00:00Z",
  ) = Memo(name = name, content = content, updateTime = updateTime?.let(Instant::parse))
}
