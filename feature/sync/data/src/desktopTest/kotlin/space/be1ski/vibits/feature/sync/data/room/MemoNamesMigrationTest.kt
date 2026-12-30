package space.be1ski.vibits.feature.sync.data.room

import androidx.room.Room
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.be1ski.vibits.feature.memos.data.room.MIGRATION_2_3
import space.be1ski.vibits.feature.memos.data.room.MIGRATION_3_4
import space.be1ski.vibits.feature.memos.data.room.MemoDatabase
import space.be1ski.vibits.feature.memos.data.room.MemoDatabaseConstructor
import space.be1ski.vibits.feature.memos.data.room.MemoEntity
import space.be1ski.vibits.feature.memos.data.room.RoomMemoCache
import space.be1ski.vibits.feature.memos.data.room.sync.SyncOperationEntity
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.data.FakeMemosServer
import space.be1ski.vibits.feature.sync.data.LocalWrites
import space.be1ski.vibits.feature.sync.data.NEW_MEMO_NAME
import space.be1ski.vibits.feature.sync.data.SyncDevice
import space.be1ski.vibits.feature.sync.data.SyncQueueRepositoryImpl
import space.be1ski.vibits.feature.sync.data.keepLocal
import space.be1ski.vibits.feature.sync.data.questions
import space.be1ski.vibits.feature.sync.data.settledMemos
import space.be1ski.vibits.feature.sync.data.syncedMemos
import space.be1ski.vibits.feature.sync.data.textsByName
import space.be1ski.vibits.feature.sync.data.updateMemo
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.RefusalChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

private const val OLD_NAME = "local_1735550000000_123456789"
private const val SCHEMAS = "/space.be1ski.vibits.feature.memos.data.room.MemoDatabase"

class MemoNamesMigrationTest {
  private val directory = createTempDirectory("vibits-names-migration").toFile()
  private var files = 0
  private var opened: MemoDatabase? = null
  private val database: MemoDatabase get() = checkNotNull(opened) { "No file was opened" }

  private val dayBefore = millis("2026-11-01T21:30:00.123Z")
  private val nineOClock = millis("2026-11-02T09:00:00.123Z")
  private val tenOClock = millis("2026-11-02T10:00:00.123Z")
  private val fiveMinutesLater = millis("2026-11-02T10:05:00.123Z")
  private val tenMinutesLater = millis("2026-11-02T10:10:00.123Z")

  /** In every file, next to the rows that change. */
  private val ordinaryCard = card("memos/1", "ordinary", tenOClock, tenOClock)
  private val ordinaryUpdate = operation("op-ordinary", "UPDATE", "memos/1", "ordinary, edited", tenMinutesLater)

  private val create = operation("op-create", "CREATE", OLD_NAME, "note", tenOClock)
  private val update = operation("op-update", "UPDATE", OLD_NAME, "edited", fiveMinutesLater)
  private val noteCard = card(OLD_NAME, "note", tenOClock, tenOClock)

  @AfterTest
  fun tearDown() {
    opened?.close()
    directory.deleteRecursively()
  }

  // ========== Without a card ==========

  @Test
  fun `when there is no card then the operations only get the new name`() =
    runTest {
      listOf(
        listOf(create),
        listOf(create, update),
        listOf(create.copy(status = "IN_PROGRESS")),
        listOf(update),
        listOf(create.copy(status = "FAILED")),
        listOf(create.copy(status = "FAILED"), update),
      ).forEach { operations ->
        migrate(cards = emptyList(), operations)

        val name = newName()
        assertTables(cards = emptyList(), operations.map { it.copy(memoName = name) }, "$operations")
      }
    }

  // ========== With a card ==========

  @Test
  fun `when there is a card then a CREATE has its date and text and a second one the text of the queue if it is another`() =
    runTest {
      val oldCard = card(OLD_NAME, "note", dayBefore, dayBefore)
      val editedCard = card(OLD_NAME, "card", dayBefore, tenMinutesLater)
      listOf(
        Case("a waiting CREATE", oldCard, listOf(create), "note"),
        Case("a CREATE that was being sent", oldCard, listOf(create.copy(content = "newer", status = "IN_PROGRESS")), "note", "newer"),
        Case(
          "a CREATE edited in place with an UPDATE behind it, earlier than the card by the clock",
          editedCard,
          listOf(create.copy(content = "card"), update),
          "card",
          "edited",
        ),
        Case(
          "a CREATE edited in place with an UPDATE behind it, later than the card by the clock",
          editedCard.copy(updateTimeMillis = tenOClock),
          listOf(create.copy(content = "card"), update),
          "card",
          "edited",
        ),
        Case(
          "a rejected CREATE edited in place with an UPDATE behind it, earlier than the card by the clock",
          editedCard,
          listOf(create.copy(content = "card", status = "FAILED"), update),
          "card",
          "edited",
        ),
        Case("a CREATE with a newer text than the card", oldCard, listOf(create.copy(content = "newer")), "note", "newer"),
        Case(
          "an UPDATE after such a CREATE",
          oldCard,
          listOf(create.copy(content = "newer"), update.copy(content = "newest")),
          "note",
          "newest",
        ),
        Case(
          "a card that a load had wiped and an edit wrote anew, the CREATE has the text before the edit",
          card(OLD_NAME, "edited", fiveMinutesLater, fiveMinutesLater),
          listOf(create),
          "edited",
          "note",
        ),
        Case("an edit without a CREATE", oldCard, listOf(update), "note", "edited"),
        Case(
          "two edits without a CREATE, the clock was set back",
          noteCard,
          listOf(update, update.copy(id = "op-last", content = "edited last", createdAtMillis = nineOClock)),
          "note",
          "edited last",
        ),
        Case("no operation", oldCard, emptyList(), "note"),
        Case("only sent operations", oldCard, listOf(create.copy(content = "sent", status = "SYNCED")), "note"),
        Case("a rejected UPDATE alone", editedCard, listOf(update.copy(status = "FAILED")), "card"),
        Case(
          "a rejected CREATE and a waiting edit with the text of the card",
          editedCard,
          listOf(create.copy(status = "FAILED"), update.copy(content = "card")),
          "card",
        ),
      ).forEach { case ->
        migrate(listOf(case.card), case.operations)

        val names = newNames()
        val creates =
          case.texts.zip(listOf("migrated_$OLD_NAME", "migrated_${OLD_NAME}_queued")).mapIndexed { index, (text, id) ->
            operation(id, "CREATE", names.getOrNull(index), text, checkNotNull(case.card.createTimeMillis))
          }
        assertTables(cards = emptyList(), creates, case.description)
      }
    }

  @Test
  fun `when nothing says which text of a note is newer then both are sent with the date of the card`() =
    runTest {
      listOf(listOf(create.copy(content = "queued")), listOf(update.copy(content = "queued"))).forEach { operations ->
        val server = serverWithOrdinaryMemo()
        val device = migrate(listOf(card(OLD_NAME, "card", dayBefore, tenMinutesLater)), operations, server)

        val result = assertIs<SyncResult.Success>(device.engine.performSync())

        val storedDate = Instant.parse("2026-11-01T21:30:00Z")
        val notes = server.memos.filter { it.name != "memos/1" }
        assertEquals(listOf("card" to storedDate, "queued" to storedDate), notes.map { it.content to it.createTime }.sortedBy { it.first })
        assertEquals(server.memos.textsByName(), result.memos.textsByName())
        assertEquals(emptyList(), database.syncOperationDao().getAll())
      }
    }

  @Test
  fun `when a card has no create time then the CREATE has its update time`() =
    runTest {
      migrate(listOf(noteCard.copy(createTimeMillis = null, updateTimeMillis = dayBefore)), listOf(create))

      assertTables(cards = emptyList(), listOf(migratedCreate("note", dayBefore, newName())))
    }

  @Test
  fun `when a card has no dates then both texts are kept with the time of the migration`() =
    runTest {
      val before = Clock.System.now().toEpochMilliseconds()
      migrate(listOf(noteCard.copy(createTimeMillis = null, updateTimeMillis = null)), listOf(create, update))
      val migrated = database.syncOperationDao().getAll().last()
      val after = Clock.System.now().toEpochMilliseconds()

      assertTrue(migrated.createdAtMillis in before..after, "$before..$after: $migrated")
      val names = newNames()
      assertEquals(2, names.size, "New names: $names")
      assertTables(
        cards = emptyList(),
        listOf(
          migratedCreate("note", migrated.createdAtMillis, names.first()),
          migratedCreate("edited", migrated.createdAtMillis, names.last()).copy(id = "migrated_${OLD_NAME}_queued"),
        ),
      )
    }

  @Test
  fun `when a rejected note is migrated then its card becomes a rejected CREATE and another text of the queue a second one`() =
    runTest {
      val rejected = create.copy(status = "FAILED")
      listOf(
        Case("the text of the card", noteCard, listOf(rejected), "note"),
        Case(
          "a newer text on the card, its UPDATE was skipped and is gone",
          noteCard.copy(content = "edited"),
          listOf(rejected),
          "edited",
          "note",
        ),
        Case("a rejected edit", noteCard, listOf(rejected, update.copy(status = "FAILED")), "note", "edited"),
      ).forEach { case ->
        migrate(listOf(case.card), case.operations)

        val names = newNames()
        val creates =
          case.texts.zip(listOf("migrated_$OLD_NAME", "migrated_${OLD_NAME}_queued")).mapIndexed { index, (text, id) ->
            operation(id, "CREATE", names.getOrNull(index), text, tenOClock).copy(status = "FAILED")
          }
        assertTables(cards = emptyList(), creates, case.description)
      }
    }

  @Test
  fun `when a rejected note had a newer text on its card then both are shown and wait for the answer, also after a restart`() =
    runTest {
      val storedDate = Instant.parse("2026-11-01T21:30:00Z")
      val editedCard = card(OLD_NAME, "edited", dayBefore, fiveMinutesLater)
      mapOf(
        RefusalChoice.SEND_AGAIN to listOf("edited" to storedDate, "note" to storedDate),
        RefusalChoice.DISCARD to emptyList(),
      ).forEach { (choice, expected) ->
        val server = serverWithOrdinaryMemo()
        val migrated = migrate(listOf(editedCard), listOf(create.copy(status = "FAILED")), server)
        val dates = migrated.memos.cachedMemos().associate { it.content to it.createTime?.toEpochMilliseconds() }
        assertEquals(mapOf("ordinary, edited" to tenOClock, "edited" to dayBefore, "note" to dayBefore), dates, "$choice")
        val shown = migrated.syncedMemos().toSet()
        assertEquals(setOf("ordinary, edited", "edited", "note"), shown.map { it.content }.toSet(), "$choice")

        database.close()
        opened = openDatabase()
        val restarted = device(server)

        assertEquals(shown, restarted.memos.cachedMemos().toSet(), "$choice")
        assertEquals(shown, restarted.syncedMemos().toSet(), "$choice")
        assertEquals(listOf("UPDATE memos/1 ordinary, edited"), server.triedWrites, "$choice")
        val refused = restarted.queue.getAllOperations()
        assertEquals(listOf("edited", "note"), refused.filter { it.isRefused }.map { it.content }, "$choice")

        val memos = restarted.engine.answerRefused(refused, choice).settledMemos()

        assertEquals(server.memos.textsByName(), memos.textsByName(), "$choice")
        val notes = server.memos.filter { it.name != "memos/1" }
        assertEquals(expected, notes.map { it.content to it.createTime }.sortedBy { it.first }, "$choice")
        assertEquals(emptyList(), restarted.queue.getAllOperations(), "$choice")
      }
    }

  @Test
  fun `when the edit of a rejected note was marked as sent then a CREATE sends the text of the card`() =
    runTest {
      val server = serverWithOrdinaryMemo()
      val editedCard = noteCard.copy(content = "edited", updateTimeMillis = fiveMinutesLater)
      val operations = listOf(create.copy(status = "FAILED"), update.copy(status = "SYNCED"))
      val device = migrate(listOf(editedCard), operations, server)
      val name = newName()
      assertTables(cards = emptyList(), listOf(migratedCreate("edited", tenOClock, name)))

      assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(mapOf("memos/1" to "ordinary, edited", name to "edited"), server.memos.textsByName())
    }

  @Test
  fun `when a rejected card stands next to the memo that another copy of the database has sent then both are there`() =
    runTest {
      val sentByTheOtherCopy = card("memos/local-1735550000000-123456789", "sent by the other copy", tenOClock, tenOClock)
      val rejected = create.copy(status = "FAILED")

      migrate(listOf(noteCard, sentByTheOtherCopy), listOf(rejected))

      assertTables(listOf(sentByTheOtherCopy), listOf(migratedCreate("note", tenOClock, newName()).copy(status = "FAILED")))
    }

  @Test
  fun `when the answer to a migrated CREATE is lost then the cache and the view have the text of the operation`() =
    runTest {
      val server = serverWithOrdinaryMemo()
      val device = migrate(listOf(noteCard.copy(content = "edited")), listOf(create, update), server)
      val expected = mapOf("memos/1" to "ordinary, edited", newName() to "edited")
      server.beforeCreateReturns = { throw RuntimeException("answer lost") }

      assertEquals(expected, device.syncedMemos().textsByName())

      assertEquals(emptyList(), database.syncOperationDao().getAll())
      assertEquals(expected, database.memoDao().loadAll().associate { it.name to it.content })
      assertEquals(expected, server.memos.textsByName())
    }

  // ========== A CREATE with a server name ==========

  @Test
  fun `when a CREATE with a server name has the text of the server then it is sent without a question`() =
    runTest {
      val server = serverWithOrdinaryMemo(memo("memos/server", "note", fiveMinutesLater))
      val interrupted = create.copy(memoName = "memos/server", status = "IN_PROGRESS")
      val serverCard = card("memos/server", "note", fiveMinutesLater, fiveMinutesLater)
      val device = migrate(listOf(serverCard), listOf(interrupted), server)
      assertTables(listOf(serverCard), listOf(interrupted.copy(type = "UPDATE")))

      assertEquals(mapOf("memos/1" to "ordinary, edited", "memos/server" to "note"), device.syncedMemos().textsByName())
      assertEquals(emptyList(), database.syncOperationDao().getAll())
    }

  @Test
  fun `when a CREATE with a server name has another text than the newer memo of the server then the sync opens the question`() =
    runTest {
      val server = serverWithOrdinaryMemo(memo("memos/server", "sent text", fiveMinutesLater))
      val interrupted = create.copy(memoName = "memos/server", content = "newer text")
      val serverCard = card("memos/server", "sent text", fiveMinutesLater, fiveMinutesLater)
      val device = migrate(listOf(serverCard), listOf(interrupted), server)
      assertTables(listOf(serverCard), listOf(interrupted.copy(type = "UPDATE")))

      val conflict = device.questions().single()

      assertEquals("newer text" to "sent text", conflict.localMemo?.content to conflict.serverMemo?.content)
      assertEquals(tenOClock, conflict.operation.createdAt.toEpochMilliseconds())
      assertEquals(conflict.serverMemo?.createTime, conflict.localMemo?.createTime)
      assertEquals(listOf("UPDATE memos/1 ordinary, edited"), server.triedWrites)
    }

  @Test
  fun `when a rejected CREATE has a server name then after the first sync its text is still in the queue and was not sent`() =
    runTest {
      val server = serverWithOrdinaryMemo(memo("memos/server", "sent text", fiveMinutesLater))
      val rejected = create.copy(memoName = "memos/server", content = "newer text", status = "FAILED")
      val serverCard = card("memos/server", "sent text", fiveMinutesLater, fiveMinutesLater)
      val device = migrate(listOf(serverCard), listOf(rejected), server)

      assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf(rejected.copy(type = "UPDATE")), database.syncOperationDao().getAll())
      assertEquals(listOf("UPDATE memos/1 ordinary, edited"), server.acceptedWrites)
    }

  // ========== The whole file ==========

  @Test
  fun `when one of two copies of a file was edited and both are synced then both texts are on the server`() =
    runTest {
      val server = serverWithOrdinaryMemo()
      val editedCard = noteCard.copy(content = "edited", updateTimeMillis = fiveMinutesLater)

      val copy = migrate(listOf(noteCard), listOf(create), server)
      assertIs<SyncResult.Success>(copy.engine.performSync())
      val editedCopy = migrate(listOf(editedCard), listOf(create.copy(content = "edited")), server)
      val result = assertIs<SyncResult.Success>(editedCopy.engine.performSync())

      assertEquals(listOf("edited", "note", "ordinary, edited"), server.memos.map { it.content }.sorted())
      assertEquals(server.memos.textsByName(), result.memos.textsByName())
    }

  @Test
  fun `when rows have no temporary name then they stay as they are next to one that has`() =
    runTest {
      val cards =
        listOf(
          card("memos/2", "no dates", null, null),
          card("localXnote", "only looks like a temporary name", tenOClock, tenOClock),
          card("memos/local_3", "a temporary name inside", tenOClock, tenOClock),
        )
      val operations =
        listOf(
          operation("op-1", "DELETE", "memos/2", null, tenOClock),
          operation("op-2", "UPDATE", "memos/4", "rejected", tenOClock).copy(status = "FAILED"),
          operation("op-3", "CREATE", "memos/5", "sent", tenOClock).copy(status = "SYNCED"),
          operation("op-4", "CREATE", null, "no name", tenOClock),
          operation("op-5", "UPDATE", "localXnote", "edited", tenOClock).copy(status = "IN_PROGRESS"),
        )

      migrate(cards + noteCard, operations + create)

      assertTables(cards, operations + migratedCreate("note", tenOClock, newName()))
    }

  @Test
  fun `when a file with all kinds of rows is migrated and synced then every unsent text is on the server once`() =
    runTest {
      fun old(number: Int) = "local_173555000000${number}_123456789"

      fun createOf(
        number: Int,
        content: String,
      ) = operation("create-$number", "CREATE", old(number), content, tenOClock)

      fun updateOf(
        number: Int,
        content: String,
      ) = operation("update-$number", "UPDATE", old(number), content, fiveMinutesLater)

      val server =
        serverWithOrdinaryMemo(memo("memos/2", "deleted here", tenOClock), memo("memos/server", "sent text", tenMinutesLater))
      val device =
        migrate(
          cards =
            listOf(
              card(old(1), "waiting", tenOClock, tenOClock),
              card(old(2), "edited in place", tenOClock, tenMinutesLater),
              card(old(3), "without an operation", tenOClock, tenOClock),
              card(old(4), "rejected", tenOClock, tenOClock),
              card(old(8), "edited in the card only", tenOClock, tenMinutesLater),
              card("memos/2", "deleted here", tenOClock, tenOClock),
              card("memos/server", "sent text", tenMinutesLater, tenMinutesLater),
            ),
          operations =
            listOf(
              createOf(1, "waiting"),
              createOf(2, "edited in place"),
              updateOf(2, "behind the edit in place"),
              createOf(4, "rejected").copy(status = "FAILED"),
              createOf(5, "without a card"),
              updateOf(5, "without a card, edited"),
              updateOf(6, "without a card and a CREATE"),
              createOf(7, "rejected without a card").copy(status = "FAILED"),
              createOf(8, "before the edit"),
              operation("create-server", "CREATE", "memos/server", "newer text", tenOClock).copy(status = "IN_PROGRESS"),
              operation("update-2", "UPDATE", "memos/2", "overridden by the DELETE", tenOClock).copy(id = "update-memos-2"),
              operation("delete-2", "DELETE", "memos/2", null, fiveMinutesLater),
            ),
          server,
        )
      assertNoTemporaryNames()
      val names = database.syncOperationDao().getAll().associate { it.id to it.memoName }

      fun nameOf(operationId: String): String = names.getValue(operationId).orEmpty()

      val conflicts = device.questions()
      assertEquals(setOf<String?>(nameOf("update-6"), "memos/server"), conflicts.map { it.operation.memoName }.toSet())
      assertEquals(emptyList(), server.memos.filter { it.content in setOf("without a card and a CREATE", "newer text") })

      val memos = device.keepLocal(conflicts).settledMemos()

      val recreated = server.memos.single { it.content == "without a card and a CREATE" }
      assertTrue(NEW_MEMO_NAME.matches(recreated.name), recreated.name)
      val sent =
        mapOf(
          "memos/1" to "ordinary, edited",
          "memos/server" to "newer text",
          nameOf("migrated_${old(1)}") to "waiting",
          nameOf("migrated_${old(2)}") to "edited in place",
          nameOf("migrated_${old(2)}_queued") to "behind the edit in place",
          nameOf("migrated_${old(3)}") to "without an operation",
          nameOf("create-5") to "without a card, edited",
          nameOf("migrated_${old(8)}") to "edited in the card only",
          nameOf("migrated_${old(8)}_queued") to "before the edit",
          recreated.name to "without a card and a CREATE",
        )
      assertEquals(sent, server.memos.textsByName())
      assertEquals(sent.size, server.memos.size)
      val rejected = mapOf(nameOf("migrated_${old(4)}") to "rejected", nameOf("create-7") to "rejected without a card")
      assertEquals(sent + rejected, memos.textsByName())
      assertEquals(
        listOf(
          "CREATE before the edit",
          "CREATE behind the edit in place",
          "CREATE edited in place",
          "CREATE edited in the card only",
          "CREATE waiting",
          "CREATE without a card",
          "CREATE without a card and a CREATE",
          "CREATE without an operation",
          "DELETE memos/2",
          "UPDATE memos/1 ordinary, edited",
          "UPDATE memos/2 overridden by the DELETE",
          "UPDATE memos/server newer text",
          "UPDATE ${nameOf("create-5")} without a card, edited",
        ).sorted(),
        server.acceptedWrites.sorted(),
      )

      server.acceptedWrites.clear()
      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(emptyList(), server.acceptedWrites)
      assertEquals(listOf("rejected without a card", "rejected"), database.syncOperationDao().getAll().map { it.content })
    }

  @Test
  fun `when a migrated file is opened again then a memo created meanwhile still waits for its CREATE`() =
    runTest {
      val device = migrate(listOf(noteCard), listOf(create))
      val new = device.memos.createMemo("created after the migration")
      val before = database.syncOperationDao().getAll()

      database.close()
      opened = openDatabase()

      assertEquals(before, database.syncOperationDao().getAll())
      val waiting = before.last()
      assertEquals(listOf("CREATE", new.name, "PENDING"), listOf(waiting.type, waiting.memoName, waiting.status))
    }

  @Test
  fun `when a version 3 file is opened then its rows are unchanged, have no base, and new operations are kept next to them`() =
    runTest {
      val cards = listOf(card("memos/2", "no dates", null, null), card("memos/3", "note", dayBefore, tenOClock))
      val operations =
        listOf(
          operation("op-1", "CREATE", "memos/new", "new", tenOClock),
          operation("op-2", "UPDATE", "memos/3", "edited, the clock was set back", nineOClock).copy(status = "IN_PROGRESS"),
          operation("op-3", "DELETE", "memos/2", null, tenOClock),
          operation("op-4", "UPDATE", "memos/4", "rejected", tenOClock).copy(status = "FAILED"),
          operation("op-5", "CREATE", null, "no name, sent", tenOClock).copy(status = "SYNCED"),
        )

      migrate(cards, operations, version = 3)

      assertTables(cards, operations)
      val withBase = operation("op-6", "UPDATE", "memos/3", "edited again", fiveMinutesLater).copy(baseContent = "edited")
      val marks = operation("op-7", "MARKS", "memos/day", """{"date":"2026-11-02","marks":{"#habits/a":true}}""", tenMinutesLater)
      database.syncOperationDao().upsert(withBase)
      database.syncOperationDao().upsert(marks)

      database.close()
      opened = openDatabase()

      assertTables(cards, operations + withBase + marks)
    }

  // ========== Changes of version 3 in a sync ==========

  @Test
  fun `when an edit without a base is of a missing memo then the sync asks and each answer settles it`() =
    runTest {
      listOf(ConflictChoice.KEEP_LOCAL to listOf("edited"), ConflictChoice.KEEP_SERVER to emptyList()).forEach { (choice, texts) ->
        val server = serverWithOrdinaryMemo()
        val edit = operation("op-edit", "UPDATE", "memos/2", "edited", tenOClock)
        val device = migrate(listOf(card("memos/2", "note", dayBefore, dayBefore)), listOf(edit), server, version = 3)
        val questions = device.questions()
        assertEquals(listOf("edited" to null), questions.map { it.localMemo?.content to it.serverMemo })

        val memos = device.engine.resolveConflicts(questions, choice).settledMemos()

        val storedDate = Instant.parse("2026-11-01T21:30:00Z")
        assertEquals(texts.map { it to storedDate }, memos.filter { it.name != "memos/1" }.map { it.content to it.createTime })
        assertEquals(server.memos.textsByName(), memos.textsByName())
        assertEquals(emptyList(), database.syncOperationDao().getAll())
      }
    }

  @Test
  fun `when an edit without a base is in conflict and the memo is edited again then the question is still about the old edit`() =
    runTest {
      listOf("after Cancel" to true, "before the first load" to false).forEach { (description, isAskedBefore) ->
        val server = serverWithOrdinaryMemo(memo("memos/2", "web", tenMinutesLater))
        val edit = operation("op-edit", "UPDATE", "memos/2", "edited", tenOClock)
        val device = migrate(listOf(card("memos/2", "note", dayBefore, dayBefore)), listOf(edit), server, version = 3)
        if (isAskedBefore) device.questions()
        device.memos.updateMemo("memos/2", "edited again")

        val question = device.questions().single()

        assertEquals("op-edit", question.operation.id, description)
        assertEquals(2, question.operationIds.size, description)
        assertEquals("edited" to "web", question.localMemo?.content to question.serverMemo?.content, description)
        assertEquals("web", server.memos.textsByName()["memos/2"], description)
        assertEquals("edited again", device.keepLocal(listOf(question)).settledMemos().textsByName()["memos/2"], description)
        assertEquals("edited again", server.memos.textsByName()["memos/2"], description)
      }
    }

  /** @property texts of the CREATEs that replace the card: that of the card, then that of the queue if it is another */
  private class Case(
    val description: String,
    val card: MemoEntity,
    val operations: List<SyncOperationEntity>,
    vararg val texts: String,
  )

  /** Opens a new file of an old version with these rows and the ordinary ones. */
  private suspend fun migrate(
    cards: List<MemoEntity>,
    operations: List<SyncOperationEntity>,
    server: FakeMemosServer = FakeMemosServer(),
    version: Int = 2,
  ): SyncDevice {
    opened?.close()
    files += 1
    createFile(version, listOf(ordinaryCard) + cards, listOf(ordinaryUpdate) + operations)
    opened = openDatabase()
    // The first query opens the file.
    database.memoDao().loadAll()
    return device(server)
  }

  private fun device(server: FakeMemosServer) =
    SyncDevice(
      server = server,
      cache = RoomMemoCache { database.memoDao() },
      queue = SyncQueueRepositoryImpl(RoomSyncOperationStore { database.syncOperationDao() }),
      localWrites = LocalWrites(RoomLocalTransaction { database }),
    )

  private suspend fun assertTables(
    cards: List<MemoEntity>,
    operations: List<SyncOperationEntity>,
    message: String? = null,
  ) {
    assertEquals((cards + ordinaryCard).toSet(), database.memoDao().loadAll().toSet(), message)
    assertEquals(listOf(ordinaryUpdate) + operations, database.syncOperationDao().getAll(), message)
  }

  /** The names that the migration gave, in the order of the queue, then of the cards. */
  private suspend fun newNames(): List<String> =
    (database.syncOperationDao().getAll().mapNotNull { it.memoName } + database.memoDao().loadAll().map { it.name })
      .filter { NEW_MEMO_NAME.matches(it) }
      .distinct()

  /** One old name has one new name in both tables. */
  private suspend fun newName(): String {
    val names = newNames()
    assertEquals(1, names.size, "New names: $names")
    return names.single()
  }

  private suspend fun assertNoTemporaryNames() {
    val names = database.memoDao().loadAll().map { it.name } + database.syncOperationDao().getAll().mapNotNull { it.memoName }
    assertEquals(emptyList(), names.filter { it.startsWith("local_") })
  }

  private fun currentFile() = File(directory, "memos-$files.db")

  private fun openDatabase(): MemoDatabase =
    Room
      .databaseBuilder<MemoDatabase>(name = currentFile().path, factory = MemoDatabaseConstructor::initialize)
      .addMigrations(MIGRATION_2_3, MIGRATION_3_4)
      .setDriver(ReverseUnorderedSelectsDriver())
      .build()

  private fun createFile(
    version: Int,
    cards: List<MemoEntity>,
    operations: List<SyncOperationEntity>,
  ) {
    val schema = Json.parseToJsonElement(checkNotNull(javaClass.getResource("$SCHEMAS/$version.json")).readText()).jsonObject
    val database = schema.getValue("database").jsonObject
    val connection = BundledSQLiteDriver().open(currentFile().path)
    database.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
      val table = entity.getValue("tableName").jsonPrimitive.content
      connection.execSQL(
        entity
          .getValue("createSql")
          .jsonPrimitive.content
          .replace("\${TABLE_NAME}", table),
      )
    }
    database.getValue("setupQueries").jsonArray.forEach { connection.execSQL(it.jsonPrimitive.content) }
    connection.execSQL("PRAGMA user_version = $version")
    cards.forEach {
      connection.insert(
        "INSERT INTO memos (name, content, createTimeMillis, updateTimeMillis) VALUES (?, ?, ?, ?)",
        listOf(it.name, it.content, it.createTimeMillis, it.updateTimeMillis),
      )
    }
    operations.forEach {
      connection.insert(
        "INSERT INTO sync_operations (id, type, memoName, content, createdAtMillis, status) VALUES (?, ?, ?, ?, ?, ?)",
        listOf(it.id, it.type, it.memoName, it.content, it.createdAtMillis, it.status),
      )
    }
    connection.close()
  }

  private fun SQLiteConnection.insert(
    sql: String,
    values: List<Any?>,
  ) = prepare(sql).use { statement ->
    values.forEachIndexed { index, value ->
      when (value) {
        null -> statement.bindNull(index + 1)
        is Long -> statement.bindLong(index + 1, value)
        else -> statement.bindText(index + 1, value.toString())
      }
    }
    statement.step()
  }

  private fun serverWithOrdinaryMemo(vararg memos: Memo) = FakeMemosServer(memo("memos/1", "ordinary", tenOClock), *memos)

  private fun migratedCreate(
    content: String,
    createdAtMillis: Long,
    name: String,
  ) = operation("migrated_$OLD_NAME", "CREATE", name, content, createdAtMillis)

  private fun card(
    name: String,
    content: String,
    createTimeMillis: Long?,
    updateTimeMillis: Long?,
  ) = MemoEntity(name, content, createTimeMillis, updateTimeMillis)

  private fun operation(
    id: String,
    type: String,
    name: String?,
    content: String?,
    createdAtMillis: Long,
  ) = SyncOperationEntity(id, type, name, content, createdAtMillis, status = "PENDING", baseContent = null)

  private fun memo(
    name: String,
    content: String,
    timeMillis: Long,
  ) = Instant.fromEpochMilliseconds(timeMillis).let { Memo(name, content, createTime = it, updateTime = it) }

  private fun millis(time: String): Long = Instant.parse(time).toEpochMilliseconds()
}
