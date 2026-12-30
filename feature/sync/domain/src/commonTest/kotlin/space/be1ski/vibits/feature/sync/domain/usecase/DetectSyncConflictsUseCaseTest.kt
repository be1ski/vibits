package space.be1ski.vibits.feature.sync.domain.usecase

import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.sync.domain.model.ConflictType
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

class DetectSyncConflictsUseCaseTest {
  private val now = Clock.System.now()
  private val oneHourAgo = now - 1.hours
  private val twoHoursAgo = now - 2.hours

  @Test
  fun `when no pending operations then returns empty list`() {
    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = emptyList(),
        localMemos = listOf(createMemo("memos/1")),
        serverMemos = listOf(createMemo("memos/1")),
      )

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when CREATE operation then no conflict whether the server has the memo or not`() {
    val operation = createOperation(type = SyncOperationType.CREATE, createdAt = twoHoursAgo)

    listOf(emptyList(), listOf(createMemo("memos/1", content = "server content"))).forEach { serverMemos ->
      assertEquals(emptyList(), DetectSyncConflictsUseCase(listOf(operation), listOf(createMemo("memos/1")), serverMemos))
    }
  }

  @Test
  fun `when the server lacks an updated memo whose CREATE waits then no conflict`() {
    val operations = listOf(createOperation(type = SyncOperationType.CREATE), createOperation(type = SyncOperationType.UPDATE))

    assertEquals(emptyList(), DetectSyncConflictsUseCase(operations, listOf(createMemo("memos/1")), serverMemos = emptyList()))
  }

  @Test
  fun `when the server lacks an updated memo and only another CREATE waits then DELETED_ON_SERVER conflict`() {
    val operations =
      listOf(
        createOperation(type = SyncOperationType.CREATE, memoName = "memos/new"),
        createOperation(type = SyncOperationType.UPDATE),
      )

    val result = DetectSyncConflictsUseCase(operations, listOf(createMemo("memos/1")), serverMemos = emptyList())

    assertEquals(listOf("memos/1" to ConflictType.DELETED_ON_SERVER), result.map { it.operation.memoName to it.conflictType })
  }

  @Test
  fun `when the newer memo of the server has the text of the UPDATE then no conflict`() {
    val operation = createOperation(type = SyncOperationType.UPDATE, content = "same text", createdAt = twoHoursAgo)

    val result =
      DetectSyncConflictsUseCase(listOf(operation), listOf(createMemo("memos/1")), listOf(createMemo("memos/1", content = "same text")))

    assertEquals(emptyList(), result)
  }

  @Test
  fun `when a memo has several operations then only the last one is checked`() {
    val create = createOperation(type = SyncOperationType.CREATE, createdAt = twoHoursAgo)
    val update = createOperation(type = SyncOperationType.UPDATE, createdAt = twoHoursAgo)
    val lastUpdate = update.copy(id = "op-last")
    val delete = createOperation(type = SyncOperationType.DELETE, createdAt = twoHoursAgo)

    fun conflictsOfMissingMemo(vararg operations: SyncOperation) =
      DetectSyncConflictsUseCase(operations.toList(), listOf(createMemo("memos/1")), serverMemos = emptyList()).map { it.operation }

    assertEquals(listOf(lastUpdate), conflictsOfMissingMemo(update, lastUpdate))
    assertEquals(listOf(lastUpdate), conflictsOfMissingMemo(delete, lastUpdate))
    assertEquals(emptyList(), conflictsOfMissingMemo(create, update, delete))
    assertEquals(emptyList(), conflictsOfMissingMemo(update, delete))
  }

  @Test
  fun `when the server changed a memo after the first of two operations then the last one is a SERVER_NEWER conflict`() {
    val serverMemo = createMemo("memos/1", content = "server content", updateTime = oneHourAgo)
    val types =
      listOf(
        SyncOperationType.UPDATE to SyncOperationType.UPDATE,
        SyncOperationType.UPDATE to SyncOperationType.DELETE,
        SyncOperationType.CREATE to SyncOperationType.UPDATE,
        SyncOperationType.CREATE to SyncOperationType.DELETE,
      )

    val conflicts =
      types.associateWith { (firstType, lastType) ->
        val first = createOperation(type = firstType, createdAt = twoHoursAgo)
        val last = createOperation(type = lastType, createdAt = now).copy(id = "op-last")
        DetectSyncConflictsUseCase(listOf(first, last), listOf(createMemo("memos/1")), listOf(serverMemo))
          .map { it.operation.id to it.conflictType }
      }

    assertEquals(types.associateWith { listOf("op-last" to ConflictType.SERVER_NEWER) }, conflicts)
  }

  @Test
  fun `when the clock was set back between two operations then the earliest time is compared with the server`() {
    val serverMemo = createMemo("memos/1", content = "server content", updateTime = oneHourAgo)
    val types = listOf(SyncOperationType.UPDATE, SyncOperationType.DELETE)

    val conflicts =
      types.associateWith { lastType ->
        val first = createOperation(type = SyncOperationType.UPDATE, createdAt = now)
        val last = createOperation(type = lastType, createdAt = twoHoursAgo).copy(id = "op-last")
        DetectSyncConflictsUseCase(listOf(first, last), listOf(createMemo("memos/1")), listOf(serverMemo))
          .map { it.operation.id to it.conflictType }
      }

    assertEquals(types.associateWith { listOf("op-last" to ConflictType.SERVER_NEWER) }, conflicts)
  }

  @Test
  fun `when the clock was set back after a CREATE that arrived without an answer then no conflict`() {
    val create = createOperation(type = SyncOperationType.CREATE, createdAt = now)
    val update = createOperation(type = SyncOperationType.UPDATE, content = "edited", createdAt = twoHoursAgo)
    val arrived = createMemo("memos/1", updateTime = now)

    assertEquals(emptyList(), DetectSyncConflictsUseCase(listOf(create, update), listOf(createMemo("memos/1")), listOf(arrived)))
  }

  @Test
  fun `when the server changed a memo before the first of two operations then no conflict`() {
    val serverMemo = createMemo("memos/1", content = "server content", updateTime = twoHoursAgo)

    listOf(SyncOperationType.UPDATE, SyncOperationType.DELETE).forEach { lastType ->
      val first = createOperation(type = SyncOperationType.UPDATE, createdAt = oneHourAgo)
      val last = createOperation(type = lastType, createdAt = now)

      assertEquals(
        emptyList(),
        DetectSyncConflictsUseCase(listOf(first, last), listOf(createMemo("memos/1")), listOf(serverMemo)),
      )
    }
  }

  @Test
  fun `when two memos have a conflict each then both are found`() {
    val missing = createOperation(type = SyncOperationType.UPDATE)
    val changed = createOperation(type = SyncOperationType.DELETE, memoName = "memos/2", createdAt = twoHoursAgo).copy(id = "op-2")

    val result = DetectSyncConflictsUseCase(listOf(missing, changed), listOf(createMemo("memos/1")), listOf(createMemo("memos/2")))

    assertEquals(
      listOf(missing to ConflictType.DELETED_ON_SERVER, changed to ConflictType.SERVER_NEWER),
      result.map { it.operation to it.conflictType },
    )
  }

  @Test
  fun `when UPDATE operation and memo deleted on server then DELETED_ON_SERVER conflict`() {
    val operation =
      createOperation(
        type = SyncOperationType.UPDATE,
        memoName = "memos/1",
      )
    val localMemo = createMemo("memos/1")

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = listOf(localMemo),
        serverMemos = emptyList(),
      )

    assertEquals(1, result.size)
    assertEquals(ConflictType.DELETED_ON_SERVER, result[0].conflictType)
    assertEquals(localMemo, result[0].localMemo)
    assertEquals(null, result[0].serverMemo)
  }

  @Test
  fun `when UPDATE operation and server is newer then SERVER_NEWER conflict`() {
    val operation =
      createOperation(
        type = SyncOperationType.UPDATE,
        memoName = "memos/1",
        createdAt = twoHoursAgo,
      )
    val localMemo = createMemo("memos/1", updateTime = twoHoursAgo)
    val serverMemo = createMemo("memos/1", content = "server content", updateTime = now)

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = listOf(localMemo),
        serverMemos = listOf(serverMemo),
      )

    assertEquals(1, result.size)
    assertEquals(ConflictType.SERVER_NEWER, result[0].conflictType)
  }

  @Test
  fun `when UPDATE operation and server is older then no conflict`() {
    val operation =
      createOperation(
        type = SyncOperationType.UPDATE,
        memoName = "memos/1",
        createdAt = now,
      )
    val localMemo = createMemo("memos/1", updateTime = now)
    val serverMemo = createMemo("memos/1", updateTime = twoHoursAgo)

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = listOf(localMemo),
        serverMemos = listOf(serverMemo),
      )

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when DELETE operation and server modified after then SERVER_NEWER conflict`() {
    val operation =
      createOperation(
        type = SyncOperationType.DELETE,
        memoName = "memos/1",
        createdAt = twoHoursAgo,
      )
    val serverMemo = createMemo("memos/1", updateTime = now)

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = emptyList(),
        serverMemos = listOf(serverMemo),
      )

    assertEquals(1, result.size)
    assertEquals(ConflictType.SERVER_NEWER, result[0].conflictType)
    assertEquals(null, result[0].localMemo)
    assertEquals(serverMemo, result[0].serverMemo)
  }

  @Test
  fun `when DELETE operation and server not modified then no conflict`() {
    val operation =
      createOperation(
        type = SyncOperationType.DELETE,
        memoName = "memos/1",
        createdAt = now,
      )
    val serverMemo = createMemo("memos/1", updateTime = twoHoursAgo)

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = emptyList(),
        serverMemos = listOf(serverMemo),
      )

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when DELETE operation and memo not on server then no conflict`() {
    val operation =
      createOperation(
        type = SyncOperationType.DELETE,
        memoName = "memos/1",
      )

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = emptyList(),
        serverMemos = emptyList(),
      )

    assertTrue(result.isEmpty())
  }

  @Test
  fun `when operation has null memoName then skipped`() {
    val operation =
      createOperation(
        type = SyncOperationType.UPDATE,
        memoName = null,
      )

    val result =
      DetectSyncConflictsUseCase(
        pendingOperations = listOf(operation),
        localMemos = emptyList(),
        serverMemos = emptyList(),
      )

    assertTrue(result.isEmpty())
  }

  private fun createMemo(
    name: String,
    content: String = "content",
    updateTime: kotlin.time.Instant = now,
  ) = Memo(
    name = name,
    content = content,
    createTime = twoHoursAgo,
    updateTime = updateTime,
  )

  private fun createOperation(
    type: SyncOperationType,
    memoName: String? = "memos/1",
    content: String? = "content",
    createdAt: kotlin.time.Instant = now,
  ) = SyncOperation(
    id = "op-1",
    type = type,
    memoName = memoName,
    content = content,
    createdAt = createdAt,
  )
}
