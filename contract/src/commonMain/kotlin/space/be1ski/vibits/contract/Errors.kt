package space.be1ski.vibits.contract

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement

@Serializable
data class ErrorAnswer(
  val error: ApiError,
)

/** [message] is English, for logs and agents. */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("code")
sealed interface ApiError {
  val message: String

  @Serializable
  @SerialName("invalid")
  data class Invalid(
    override val message: String,
  ) : ApiError

  @Serializable
  @SerialName("unauthorized")
  data class Unauthorized(
    override val message: String,
  ) : ApiError

  @Serializable
  @SerialName("not_found")
  data class NotFound(
    override val message: String,
  ) : ApiError

  /** [now] has the shape of the thing the command is about, null when there is nothing. */
  @Serializable
  @SerialName("conflict")
  data class Conflict(
    override val message: String,
    val now: JsonElement,
  ) : ApiError

  @Serializable
  @SerialName("blocked")
  data class Blocked(
    override val message: String,
    val problems: List<Problem>,
  ) : ApiError

  @Serializable
  @SerialName("unknown_habit")
  data class UnknownHabit(
    override val message: String,
    val habits: List<String>,
  ) : ApiError

  @Serializable
  @SerialName("reserved_text")
  data class ReservedText(
    override val message: String,
  ) : ApiError

  /** In bytes of UTF-8. */
  @Serializable
  @SerialName("too_long")
  data class TooLong(
    override val message: String,
    val limit: Int,
    val size: Int,
  ) : ApiError

  @Serializable
  @SerialName("hidden_content")
  data class HiddenContent(
    override val message: String,
  ) : ApiError

  @Serializable
  @SerialName("before_start")
  data class BeforeStart(
    override val message: String,
    val startedAt: Moment?,
    val firstEvent: Moment?,
  ) : ApiError

  @Serializable
  @SerialName("clock")
  data class Clock(
    override val message: String,
    val serverTime: Moment,
  ) : ApiError

  @Serializable
  @SerialName("defect")
  data class Defect(
    override val message: String,
  ) : ApiError

  /** [reason] is for people: `unreachable`, `refused`, `unexpected`, `limited`, `busy` or `disk`. */
  @Serializable
  @SerialName("unavailable")
  data class Unavailable(
    override val message: String,
    val reason: String,
  ) : ApiError
}

private const val BAD_REQUEST = 400
private const val UNAUTHORIZED = 401
private const val NOT_FOUND = 404
private const val CONFLICT = 409
private const val UNPROCESSABLE = 422
private const val SERVER_ERROR = 500
private const val SERVICE_UNAVAILABLE = 503

val ApiError.status: Int
  get() =
    when (this) {
      is ApiError.Invalid -> BAD_REQUEST
      is ApiError.Unauthorized -> UNAUTHORIZED
      is ApiError.NotFound -> NOT_FOUND
      is ApiError.Conflict, is ApiError.Blocked -> CONFLICT
      is ApiError.UnknownHabit,
      is ApiError.ReservedText,
      is ApiError.TooLong,
      is ApiError.HiddenContent,
      is ApiError.BeforeStart,
      is ApiError.Clock,
      -> UNPROCESSABLE
      is ApiError.Defect -> SERVER_ERROR
      is ApiError.Unavailable -> SERVICE_UNAVAILABLE
    }
