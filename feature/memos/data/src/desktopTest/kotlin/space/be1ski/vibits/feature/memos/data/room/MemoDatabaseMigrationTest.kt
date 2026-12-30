package space.be1ski.vibits.feature.memos.data.room

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.feature.memos.data.room.sync.SyncOperationEntity
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MemoDatabaseMigrationTest {
  private val directory = createTempDirectory("vibits-migration").toFile()
  private val file = File(directory, "memos.db")

  @AfterTest
  fun tearDown() {
    directory.deleteRecursively()
  }

  @Test
  fun `when a version 1 file is opened then its memo is still there and the queue works`() =
    runTest {
      createVersion1File()
      val operation =
        SyncOperationEntity(
          id = "op1",
          type = "UPDATE",
          memoName = "memos/1",
          content = "Changed",
          createdAtMillis = 1_800_000_000_000,
          status = "PENDING",
          baseContent = "Old memo",
        )

      val database = openMemoDatabase(file)
      try {
        assertEquals(
          listOf(MemoEntity(name = "memos/1", content = "Old memo", createTimeMillis = 1_700_000_000_000, updateTimeMillis = null)),
          database.memoDao().loadAll(),
        )
        database.syncOperationDao().upsert(operation)
        assertEquals(listOf(operation), database.syncOperationDao().getPending())
      } finally {
        database.close()
      }
    }

  private fun createVersion1File() {
    val connection = BundledSQLiteDriver().open(file.path)
    connection.execSQL(
      """
      CREATE TABLE memos (
        name TEXT NOT NULL,
        content TEXT NOT NULL,
        createTimeMillis INTEGER,
        updateTimeMillis INTEGER,
        PRIMARY KEY(name)
      )
      """.trimIndent(),
    )
    connection.execSQL("INSERT INTO memos VALUES ('memos/1', 'Old memo', 1700000000000, NULL)")
    connection.execSQL("PRAGMA user_version = 1")
    connection.close()
  }
}
