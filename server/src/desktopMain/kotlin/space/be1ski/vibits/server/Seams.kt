package space.be1ski.vibits.server

import space.be1ski.vibits.contract.ApiError
import space.be1ski.vibits.contract.CommandAnswer
import space.be1ski.vibits.contract.ReadAnswer
import kotlin.time.Instant

/** A memo as Memos returned it. [hiddenContent]: it has files, comments or links. */
internal data class Record(
  val id: String,
  val content: String,
  val createTime: Instant,
  val isOwn: Boolean,
  val isComment: Boolean,
  val isArchived: Boolean,
  val isPinned: Boolean,
  val isPrivate: Boolean,
  val hiddenContent: Boolean,
)

/** Which records a command or a read is about. */
internal sealed interface Query {
  /** The record with this id, own, in the normal state and not a comment; none when there is no such record. */
  data class One(
    val id: String,
  ) : Query

  /** Own records in the normal state that are not comments; [filter] may bring more than is wanted, never less, null takes all. */
  data class Own(
    val filter: String?,
  ) : Query

  /** Exactly what [filter] finds: in both states, comments and those of other people included. */
  data class Everything(
    val filter: String,
  ) : Query
}

/** One change in Memos. */
internal sealed interface Write {
  /** [createTime] null lets Memos set the time. */
  data class Create(
    val id: String,
    val content: String,
    val createTime: Instant?,
  ) : Write

  data class Edit(
    val record: Record,
    val content: String,
  ) : Write

  data class Delete(
    val record: Record,
  ) : Write
}

/** What a command comes to on the records it is about. */
internal sealed interface Plan {
  /** No writes: what is wanted already stands there. */
  data class Carry(
    val writes: List<Write>,
  ) : Plan

  data class Refuse(
    val error: ApiError,
  ) : Plan
}

/** A command, worked out without touching Memos: [plan] on the records as they are, [answer] on them as they are afterwards. */
internal class CommandSteps(
  val query: Query,
  val plan: (List<Record>) -> Plan,
  val answer: (records: List<Record>, changed: Boolean) -> CommandAnswer,
)

internal class ReadSteps(
  val query: Query,
  val answer: (List<Record>) -> ReadAnswer,
)

/** Ends a request with [error]; [detail] goes to the log alone and holds no text of a record. */
internal class Refusal(
  val error: ApiError,
  val detail: String? = null,
) : Exception(error.message)

/** The records once [write] is carried out; [stored] is the record as Memos returned it, null after a deletion. */
internal fun List<Record>.after(
  write: Write,
  stored: Record?,
): List<Record> =
  when (write) {
    is Write.Create -> this + listOfNotNull(stored)
    is Write.Edit -> map { if (it.id == write.record.id) stored ?: it else it }
    is Write.Delete -> filter { it.id != write.record.id }
  }
