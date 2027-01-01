package space.be1ski.vibits.server

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import space.be1ski.vibits.contract.Moment

/** A memo with every field the server uses. None has a default: a field that is missing is an answer that is not understood. */
@Serializable
internal data class MemoDto(
  val name: String,
  val creator: String,
  val content: String,
  val createTime: Moment,
  val state: MemoStateDto,
  val visibility: String,
  val pinned: Boolean,
  val attachments: List<JsonElement>,
  val relations: List<JsonElement>,
  val commentCount: Int,
  /** Only a comment has it. */
  val parent: String? = null,
) {
  init {
    // Another name could be taken for the id of another memo. Without its creator the memo would count as somebody else's,
    // and a broken text could be written back.
    require(MEMO.matches(name) && USER.matches(creator) && isWhole(content))
  }
}

@Serializable
internal enum class MemoStateDto { NORMAL, ARCHIVED }

@Serializable
internal class MemoPageDto(
  val memos: List<MemoDto>,
  val nextPageToken: String,
)

@Serializable
internal class MeDto(
  val user: UserDto,
)

private val MEMO = Regex("memos/.+")
private val USER = Regex("users/.+")

/** [createTime] as Memos prints it: the account is made from it. */
@Serializable
internal class UserDto(
  val name: String,
  val createTime: String,
) {
  init {
    require(USER.matches(name) && Moment.parseOrNull(createTime) != null)
  }
}

@Serializable
internal class ProfileDto(
  val version: String,
)

@Serializable
internal class MemosErrorDto(
  val code: Int? = null,
  val message: String? = null,
  val details: List<MemosErrorDetailDto> = emptyList(),
)

@Serializable
internal class MemosErrorDetailDto(
  val reason: String? = null,
  val metadata: Map<String, String> = emptyMap(),
)
