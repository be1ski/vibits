package space.be1ski.vibits.server

import kotlinx.serialization.Serializable
import space.be1ski.vibits.contract.Moment
import kotlin.time.Instant

/** A file of `records/`: the clock and what Memos holds before and after; no `after` means that nothing changes. */
@Serializable
internal class RecordsFile(
  val now: Moment,
  val before: List<StoredRecord>,
  val after: List<StoredRecord>? = null,
)

/** A memo of the test. `createTime` null in `after`: Memos sets it, so it is not compared. */
@Serializable
internal data class StoredRecord(
  val id: String,
  val content: String,
  val createTime: Moment?,
  val isOwn: Boolean = true,
  val isComment: Boolean = false,
  val isArchived: Boolean = false,
  val isPinned: Boolean = false,
  val isPrivate: Boolean = true,
  val hiddenContent: Boolean = false,
) {
  /** Whether Memos made a tag of elapsed habits of the text; of a tag inside code it does not. Not part of the comparison. */
  val isTagged: Boolean = "#elapsed/" in content
}

internal fun StoredRecord.toRecord() =
  Record(id, content, requireNotNull(createTime).instant, isOwn, isComment, isArchived, isPinned, isPrivate, hiddenContent)

internal fun Record.toStored() =
  StoredRecord(id, content, Moment(createTime), isOwn, isComment, isArchived, isPinned, isPrivate, hiddenContent)

/** An ordinary memo of the owner, as [StoredRecord] has it by default. */
internal fun record(
  id: String,
  content: String,
  createTime: Instant,
  hiddenContent: Boolean = false,
): Record = StoredRecord(id, content, Moment(createTime), hiddenContent = hiddenContent).toRecord()
