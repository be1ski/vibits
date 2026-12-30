package space.be1ski.vibits.feature.sync.domain.model

import kotlin.time.Instant

/**
 * Represents a pending sync operation that needs to be sent to the server.
 * @property content the new text, for MARKS the [DayMarks]; null for a DELETE
 * @property baseContent the text that an UPDATE or a DELETE was made on; null in operations of older app versions
 */
data class SyncOperation(
  val id: String,
  val type: SyncOperationType,
  val memoName: String? = null,
  val content: String? = null,
  val baseContent: String? = null,
  val createdAt: Instant =
    kotlin.time.Clock.System
      .now(),
  val status: SyncOperationStatus = SyncOperationStatus.PENDING,
) {
  val isRefused: Boolean get() = status == SyncOperationStatus.FAILED || status == SyncOperationStatus.TOO_LONG

  /** Refused, and nobody knows what it was made on: sent again it could overwrite a newer text. */
  val isLeftover: Boolean
    get() = isRefused && baseContent == null && (type == SyncOperationType.UPDATE || type == SyncOperationType.DELETE)

  /** A refused operation counts too and keeps its place in the queue, only a leftover does not. */
  val isUnsent: Boolean get() = status != SyncOperationStatus.SYNCED && !isLeftover
}

/**
 * A DELETE with a later UPDATE of its memo is taken back: the user went on with the memo. It is not sent, and the view leaves it out.
 * @param laterOperations the unsent operations queued after this one
 */
internal fun SyncOperation.isTakenBack(laterOperations: List<SyncOperation>): Boolean =
  type == SyncOperationType.DELETE && laterOperations.any { it.type == SyncOperationType.UPDATE && it.memoName == memoName }

/** The unsent operations of the queue in their order, without the deletes that are taken back. */
fun List<SyncOperation>.unsentInEffect(): List<SyncOperation> {
  val unsent = filter { it.isUnsent }
  return unsent.filterIndexed { index, operation -> !operation.isTakenBack(unsent.drop(index + 1)) }
}

/**
 * Type of sync operation.
 */
enum class SyncOperationType {
  CREATE,
  UPDATE,
  DELETE,

  /** Habit marks of a day. The name is only for a memo that has to be created for them. */
  MARKS,
}

/**
 * Status of a sync operation.
 */
enum class SyncOperationStatus {
  PENDING,
  IN_PROGRESS,

  /** Refused by the server. */
  FAILED,

  /** Refused because the text is too long. */
  TOO_LONG,
  SYNCED,
}
