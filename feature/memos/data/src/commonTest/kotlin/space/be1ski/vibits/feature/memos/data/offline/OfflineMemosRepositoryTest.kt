package space.be1ski.vibits.feature.memos.data.offline

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.data.platform.OfflineMemoStorage
import space.be1ski.vibits.feature.memos.domain.model.Memo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class OfflineMemosRepositoryTest {
  @Test
  fun `when listMemos then returns memos from storage`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(name = "memos/1", content = "Hello"),
                  OfflineMemoDto(name = "memos/2", content = "World"),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      val result = repository.listMemos()

      assertEquals(2, result.size)
      assertEquals("memos/1", result[0].name)
      assertEquals("Hello", result[0].content)
      assertEquals("memos/2", result[1].name)
      assertEquals("World", result[1].content)
    }

  @Test
  fun `when cachedMemos then returns same as listMemos`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos = listOf(OfflineMemoDto(name = "memos/1", content = "Test")),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      val cached = repository.cachedMemos()
      val list = repository.listMemos()

      assertEquals(list, cached)
    }

  @Test
  fun `when listMemos with timestamps then parses instants correctly`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(
                    name = "memos/1",
                    content = "Test",
                    createTime = "2024-01-15T10:30:00Z",
                    updateTime = "2024-01-15T12:00:00Z",
                  ),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      val result = repository.listMemos()

      assertEquals(1, result.size)
      assertNotNull(result[0].createTime)
      assertNotNull(result[0].updateTime)
      assertEquals(Instant.parse("2024-01-15T10:30:00Z"), result[0].createTime)
      assertEquals(Instant.parse("2024-01-15T12:00:00Z"), result[0].updateTime)
    }

  @Test
  fun `when listMemos with null timestamps then returns null instants`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(name = "memos/1", content = "Test", createTime = null, updateTime = null),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      val result = repository.listMemos()

      assertNull(result[0].createTime)
      assertNull(result[0].updateTime)
    }

  @Test
  fun `when listMemos with invalid timestamps then returns null instants`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(name = "memos/1", content = "Test", createTime = "invalid", updateTime = ""),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      val result = repository.listMemos()

      assertNull(result[0].createTime)
      assertNull(result[0].updateTime)
    }

  @Test
  fun `when updateMemo then updates content and saves`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(name = "memos/1", content = "Old content"),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      val result = repository.updateMemo(Memo("memos/1", "Opened text"), "New content")

      assertEquals("memos/1", result.name)
      assertEquals("New content", result.content)
      assertNotNull(result.updateTime)
      assertEquals(
        "New content",
        storage.saved
          ?.memos
          ?.first()
          ?.content,
      )
    }

  @Test
  fun `when updateMemo among multiple memos then preserves others`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(name = "memos/1", content = "First"),
                  OfflineMemoDto(name = "memos/2", content = "Second"),
                  OfflineMemoDto(name = "memos/3", content = "Third"),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      repository.updateMemo(Memo("memos/2", "Opened text"), "Updated second")

      assertEquals(3, storage.saved?.memos?.size)
      assertEquals(
        "First",
        storage.saved
          ?.memos
          ?.get(0)
          ?.content,
      )
      assertEquals(
        "Updated second",
        storage.saved
          ?.memos
          ?.get(1)
          ?.content,
      )
      assertEquals(
        "Third",
        storage.saved
          ?.memos
          ?.get(2)
          ?.content,
      )
    }

  @Test
  fun `when a deleted memo is saved from its open editor then it is stored with the new text and its old date`() =
    runTest {
      val other = OfflineMemoDto(name = "memos/other", content = "Other")
      val repository = OfflineMemosRepository(FakeOfflineMemoStorage(initial = OfflineMemosFileDto(memos = listOf(other))))
      val opened = Memo("memos/deleted", "Opened text", createTime = Instant.parse("2026-02-01T00:00:00Z"))

      val result = repository.updateMemo(opened, "Content")

      assertEquals(opened.copy(content = "Content", updateTime = result.updateTime), result)
      assertNotNull(result.updateTime)
      assertEquals(listOf("memos/other", "memos/deleted"), repository.listMemos().map { it.name })
      assertEquals(result, repository.listMemos().last())
    }

  @Test
  fun `when createMemo then adds memo with generated name`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial = OfflineMemosFileDto(memos = emptyList()),
        )
      val repository = OfflineMemosRepository(storage)

      val result = repository.createMemo("New memo content")

      assertTrue(result.name.startsWith("memos/"))
      assertEquals("New memo content", result.content)
      assertNotNull(result.createTime)
      assertNotNull(result.updateTime)
      assertEquals(1, storage.saved?.memos?.size)
    }

  @Test
  fun `when createMemo then preserves existing memos`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos = listOf(OfflineMemoDto(name = "memos/existing", content = "Existing")),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      repository.createMemo("New memo")

      assertEquals(2, storage.saved?.memos?.size)
      assertEquals(
        "memos/existing",
        storage.saved
          ?.memos
          ?.first()
          ?.name,
      )
    }

  @Test
  fun `when deleteMemo then removes memo from storage`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos =
                listOf(
                  OfflineMemoDto(name = "memos/1", content = "Keep"),
                  OfflineMemoDto(name = "memos/2", content = "Delete"),
                ),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      repository.deleteMemo(Memo("memos/2", "Opened text"))

      assertEquals(1, storage.saved?.memos?.size)
      assertEquals(
        "memos/1",
        storage.saved
          ?.memos
          ?.first()
          ?.name,
      )
    }

  @Test
  fun `when deleteMemo with nonexistent name then does nothing`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial =
            OfflineMemosFileDto(
              memos = listOf(OfflineMemoDto(name = "memos/1", content = "Keep")),
            ),
        )
      val repository = OfflineMemosRepository(storage)

      repository.deleteMemo(Memo("memos/nonexistent", "Opened text"))

      assertEquals(1, storage.saved?.memos?.size)
    }

  @Test
  fun `when createMemo and the save fails then the failure is rethrown`() =
    runTest {
      val repository = OfflineMemosRepository(FakeOfflineMemoStorage(saveFailure = IllegalStateException("disk full")))

      val error = assertFailsWith<IllegalStateException> { repository.createMemo("New memo") }

      assertEquals("disk full", error.message)
    }

  @Test
  fun `when updateMemo and the save fails then the failure is rethrown`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial = OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "Old content"))),
          saveFailure = IllegalStateException("disk full"),
        )
      val repository = OfflineMemosRepository(storage)

      val error = assertFailsWith<IllegalStateException> { repository.updateMemo(Memo("memos/1", "Opened text"), "New content") }

      assertEquals("disk full", error.message)
    }

  @Test
  fun `when deleteMemo and the save fails then the failure is rethrown`() =
    runTest {
      val storage =
        FakeOfflineMemoStorage(
          initial = OfflineMemosFileDto(memos = listOf(OfflineMemoDto(name = "memos/1", content = "Keep"))),
          saveFailure = IllegalStateException("disk full"),
        )
      val repository = OfflineMemosRepository(storage)

      val error = assertFailsWith<IllegalStateException> { repository.deleteMemo(Memo("memos/1", "Opened text")) }

      assertEquals("disk full", error.message)
    }

  @Test
  fun `when createMemo and the load fails then it fails without saving`() =
    runTest {
      val storage = FakeOfflineMemoStorage(loadFailure = IllegalStateException("corrupt file"))
      val repository = OfflineMemosRepository(storage)

      assertFailsWith<IllegalStateException> { repository.createMemo("New memo") }

      assertEquals(0, storage.saveCalls)
    }

  @Test
  fun `when updateMemo and the load fails then it fails without saving`() =
    runTest {
      val storage = FakeOfflineMemoStorage(loadFailure = IllegalStateException("corrupt file"))
      val repository = OfflineMemosRepository(storage)

      assertFailsWith<IllegalStateException> { repository.updateMemo(Memo("memos/1", "Opened text"), "New content") }

      assertEquals(0, storage.saveCalls)
    }

  @Test
  fun `when deleteMemo and the load fails then it fails without saving`() =
    runTest {
      val storage = FakeOfflineMemoStorage(loadFailure = IllegalStateException("corrupt file"))
      val repository = OfflineMemosRepository(storage)

      assertFailsWith<IllegalStateException> { repository.deleteMemo(Memo("memos/1", "Opened text")) }

      assertEquals(0, storage.saveCalls)
    }
}

private class FakeOfflineMemoStorage(
  private val initial: OfflineMemosFileDto = OfflineMemosFileDto(),
  private val loadFailure: Throwable? = null,
  private val saveFailure: Throwable? = null,
) : OfflineMemoStorage {
  var saved: OfflineMemosFileDto? = null
    private set
  var saveCalls: Int = 0
    private set

  override fun load(): OfflineMemosFileDto {
    loadFailure?.let { throw it }
    return saved ?: initial
  }

  override fun save(data: OfflineMemosFileDto) {
    saveCalls += 1
    saveFailure?.let { throw it }
    saved = data
  }
}
