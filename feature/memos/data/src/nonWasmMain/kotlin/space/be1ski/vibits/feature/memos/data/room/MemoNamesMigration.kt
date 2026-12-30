package space.be1ski.vibits.feature.memos.data.room

import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private const val UPDATE_TIME_COLUMN = 3

/**
 * Migration from version 2 to 3: no table changes, the temporary names go away.
 * A memo has its final name from the start, and a note the server does not have yet is only in the queue.
 * A rejected note keeps its card: the app shows it by the card alone.
 *
 * `substr` and not `LIKE`: there the underscore of "local_" would stand for any character.
 */
val MIGRATION_2_3 =
  object : Migration(startVersion = 2, endVersion = 3) {
    override fun migrate(connection: SQLiteConnection) {
      // An old version stopped between renaming a sent CREATE and marking it as sent. The memo is on the server,
      // but the operation can hold a newer text. That of a rejected CREATE would go with the first server list.
      connection.execSQL(
        "UPDATE sync_operations SET type = 'UPDATE' " +
          "WHERE type = 'CREATE' AND status <> 'SYNCED' AND substr(memoName, 1, 6) <> 'local_'",
      )
      connection.readTemporaryCards().forEach { card ->
        val operations = connection.readOperations(card.name)
        if (!isRejectedNote(operations)) connection.replaceWithCreates(card, textsToKeep(card, operations))
      }
      connection.readTemporaryNames().forEach { oldName ->
        // The card of a rejected note and its operation stay together.
        val newName = newMemoName()
        connection.execute("UPDATE memos SET name = ? WHERE name = ?", newName, oldName)
        connection.execute("UPDATE sync_operations SET memoName = ? WHERE memoName = ?", newName, oldName)
      }
    }
  }

// Not the entities: those follow the current version of the tables, a migration reads the tables of its own.
private class TemporaryCard(
  val name: String,
  val content: String,
  val createTimeMillis: Long?,
  val updateTimeMillis: Long?,
)

private class QueuedOperation(
  val type: String,
  val content: String?,
  val status: String,
) {
  val isUnsent: Boolean get() = status == "PENDING" || status == "IN_PROGRESS"
}

/** With an operation marked as sent it is none: version 1.8.1 marked the edit of a rejected note so without a request. */
private fun isRejectedNote(operations: List<QueuedOperation>): Boolean =
  operations.all { it.status == "FAILED" } && operations.any { it.type == "CREATE" }

/**
 * Version 1.8.1 wrote every edit into the card first, then into the queue. The versions after it change only the queue.
 * So the text of the card can be older or newer than that of the queue, and their times do not tell which:
 * the clock can have been set back, and version 1.8.1 wrote a card that a load had wiped anew,
 * with the time of the edit as its create time. Both texts are kept.
 */
private fun textsToKeep(
  card: TemporaryCard,
  operations: List<QueuedOperation>,
): List<String> {
  val queuedText = operations.lastOrNull { it.isUnsent && it.content != null }?.content
  return listOfNotNull(card.content, queuedText).distinct()
}

/**
 * Not made from the old name: a database can exist twice, after an Android backup or a device transfer.
 * With equal names the server would take the notes of the second copy for those of the first one.
 */
@OptIn(ExperimentalUuidApi::class)
private fun newMemoName(): String = "memos/${Uuid.random()}"

private fun SQLiteConnection.readTemporaryCards(): List<TemporaryCard> =
  prepare("SELECT name, content, createTimeMillis, updateTimeMillis FROM memos WHERE substr(name, 1, 6) = 'local_'").use { row ->
    buildList {
      while (row.step()) {
        add(
          TemporaryCard(
            name = row.getText(0),
            content = row.getText(1),
            createTimeMillis = if (row.isNull(2)) null else row.getLong(2),
            updateTimeMillis = if (row.isNull(UPDATE_TIME_COLUMN)) null else row.getLong(UPDATE_TIME_COLUMN),
          ),
        )
      }
    }
  }

private fun SQLiteConnection.readOperations(name: String): List<QueuedOperation> =
  prepare("SELECT type, content, status FROM sync_operations WHERE memoName = ? ORDER BY rowid").use { row ->
    row.bindText(1, name)
    buildList {
      while (row.step()) {
        add(
          QueuedOperation(
            type = row.getText(0),
            content = if (row.isNull(1)) null else row.getText(1),
            status = row.getText(2),
          ),
        )
      }
    }
  }

private fun SQLiteConnection.readTemporaryNames(): List<String> =
  prepare(
    "SELECT name FROM memos WHERE substr(name, 1, 6) = 'local_' " +
      "UNION SELECT memoName FROM sync_operations WHERE substr(memoName, 1, 6) = 'local_'",
  ).use { row ->
    buildList { while (row.step()) add(row.getText(0)) }
  }

private fun SQLiteConnection.replaceWithCreates(
  card: TemporaryCard,
  texts: List<String>,
) {
  execute("DELETE FROM sync_operations WHERE memoName = ?", card.name)
  execute("DELETE FROM memos WHERE name = ?", card.name)
  // Not the time of the operation: the date of a memo with habit settings says from when they apply.
  val createdAtMillis = card.createTimeMillis ?: card.updateTimeMillis ?: Clock.System.now().toEpochMilliseconds()
  texts.zip(listOf("migrated_${card.name}", "migrated_${card.name}_queued")).forEach { (text, id) ->
    execute(
      "INSERT INTO sync_operations (id, type, memoName, content, createdAtMillis, status) " +
        "VALUES (?, 'CREATE', ?, ?, $createdAtMillis, 'PENDING')",
      id,
      newMemoName(),
      text,
    )
  }
}

private fun SQLiteConnection.execute(
  sql: String,
  vararg texts: String,
) {
  prepare(sql).use { statement ->
    texts.forEachIndexed { index, text -> statement.bindText(index + 1, text) }
    statement.step()
  }
}
