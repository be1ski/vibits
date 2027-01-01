package space.be1ski.vibits.server

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.MissingFieldException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import space.be1ski.vibits.contract.ApiError
import kotlin.time.Duration.Companion.seconds

private val CALL_LIMIT = 10.seconds
private const val PAGE_SIZE = 1000
private const val MEMOS = "/api/memos"
private const val NAME = "memos/"
private const val PRIVATE = "PRIVATE"
private const val NOT_FOUND_CODE = 5
private const val ALREADY_EXISTS_CODE = 6
private val MEMO_ID = Regex("[A-Za-z0-9-]{1,36}")
private const val ACCOUNT_LENGTH = 16

/** What `meta` tells of the storage. */
internal class Storage(
  val account: String,
  val version: String,
)

/** The id of the record that [write] makes is taken. */
internal class IdTaken(
  val write: Write.Create,
) : Exception()

/** The calls to Memos. Whatever is not exactly the expected answer ends in a [Refusal]. */
internal class MemosClient(
  engine: HttpClientEngine,
  private val url: String,
  private val token: String,
) {
  private val http = HttpClient(engine) { followRedirects = false }

  /** Each record once, by creation time and id: within one second Memos goes by its own row numbers. */
  suspend fun records(query: Query): List<Record> {
    val memos =
      when (query) {
        // Any other id belongs to nothing; `<id>?x` would reach the record `<id>`.
        is Query.One -> if (MEMO_ID.matches(query.id)) listOfNotNull(memo(query.id)) else return emptyList()
        is Query.Own -> memos(query.filter, MemoStateDto.NORMAL)
        is Query.Everything -> memos(query.filter, MemoStateDto.NORMAL) + memos(query.filter, MemoStateDto.ARCHIVED)
      }
    // After the memos: a Memos open to the public answers a wrong token too, with what everybody may see.
    val owner = owner().name
    return memos
      .map { it.toRecord(isOwn = it.creator == owner) }
      .filter { query is Query.Everything || (it.isOwn && !it.isComment && !it.isArchived) }
      .distinctBy { it.id }
      .sortedWith(compareBy(Record::createTime, Record::id))
  }

  /** The record as Memos stored it, which is what was sent; null after a deletion. */
  suspend fun carryOut(write: Write): Record? =
    when (write) {
      is Write.Create -> create(write)
      is Write.Edit -> edit(write)
      is Write.Delete -> {
        val answer = send(HttpMethod.Delete, write.record.id)
        if (answer.read<JsonObject>().isNotEmpty()) throw unexpected("${answer.call} is not empty")
        null
      }
    }

  suspend fun storage(): Storage {
    val createTime = owner().createTime
    send(HttpMethod.Get) { parameter("pageSize", 1) }.read<MemoPageDto>()
    return Storage(accountOf(createTime), send(HttpMethod.Get, path = "/api/instance/profile").read<ProfileDto>().version)
  }

  private suspend fun create(write: Write.Create): Record {
    val answer =
      send(HttpMethod.Post) {
        parameter("memoId", write.id)
        setJson {
          put("content", write.content)
          put("visibility", PRIVATE)
          write.createTime?.let { put("createTime", it.toString()) }
        }
      }
    if (answer.status == HttpStatusCode.Conflict && answer.error?.code == ALREADY_EXISTS_CODE) throw IdTaken(write)
    val stored = answer.read<MemoDto>().toRecord(isOwn = true)
    answer.demand("name", stored.id == write.id)
    answer.demand("content", stored.content == write.content)
    answer.demand("createTime", write.createTime == null || stored.createTime == write.createTime)
    answer.demand("visibility", stored.isPrivate)
    answer.demand("parent", !stored.isComment)
    answer.demand("state", !stored.isArchived)
    answer.demand("pinned", !stored.isPinned)
    return stored
  }

  private suspend fun edit(write: Write.Edit): Record {
    val answer =
      send(HttpMethod.Patch, write.record.id) {
        parameter("updateMask", "content")
        setJson { put("content", write.content) }
      }
    val stored = answer.read<MemoDto>().toRecord(write.record.isOwn)
    answer.demand("name", stored.id == write.record.id)
    answer.demand("content", stored.content == write.content)
    // One that differs was changed just before this edit, and the reads may not show what it wrote.
    answer.demand("visibility", stored.isPrivate == write.record.isPrivate)
    answer.demand("state", stored.isArchived == write.record.isArchived)
    answer.demand("pinned", stored.isPinned == write.record.isPinned)
    return stored
  }

  private suspend fun memo(id: String): MemoDto? {
    val answer = send(HttpMethod.Get, id)
    // A path that Memos does not know gives 404 with the same code and another message.
    val isMissing =
      answer.status == HttpStatusCode.NotFound && answer.error?.code == NOT_FOUND_CODE && answer.error?.message == "memo not found"
    return if (isMissing) null else answer.read<MemoDto>().also { answer.demand("name", it.name == "$NAME$id") }
  }

  private suspend fun memos(
    filter: String?,
    state: MemoStateDto,
  ): List<MemoDto> {
    val memos = mutableListOf<MemoDto>()
    val pageTokens = mutableSetOf<String>()
    var pageToken = ""
    do {
      val answer =
        send(HttpMethod.Get) {
          parameter("filter", filter)
          parameter("orderBy", "create_time asc")
          parameter("pageSize", PAGE_SIZE)
          parameter("state", state.name)
          if (pageToken.isNotEmpty()) parameter("pageToken", pageToken)
        }
      val page = answer.read<MemoPageDto>()
      memos += page.memos
      pageToken = page.nextPageToken
      // So it would be if Memos no longer knew the parameter.
      if (!pageTokens.add(pageToken)) throw unexpected("${answer.call} gives a page again")
    } while (pageToken.isNotEmpty())
    return memos
  }

  private suspend fun owner(): UserDto = send(HttpMethod.Get, path = "/api/auth/me").read<MeDto>().user

  /** Giving up after [CALL_LIMIT] closes the connection, and Memos drops a write that is not committed yet. */
  private suspend fun send(
    method: HttpMethod,
    id: String? = null,
    path: String = MEMOS,
    content: HttpRequestBuilder.() -> Unit = {},
  ): Answer {
    val call = "${method.value} $path" + if (id == null) "" else "/{id}"
    if (id != null && !MEMO_ID.matches(id)) throw unexpected("$call has no id")
    val answer =
      try {
        withTimeoutOrNull(CALL_LIMIT) {
          val response =
            http.request(url + path + if (id == null) "" else "/$id") {
              this.method = method
              bearerAuth(token)
              content()
            }
          Answer(call, isWrite = method != HttpMethod.Get, response.status, response.bodyAsBytes())
        }
      } catch (_: CancellationException) {
        // A connection that breaks can come as a cancellation as well; only a real one goes on.
        currentCoroutineContext().ensureActive()
        null
      } catch (_: Exception) {
        null
      }
    return answer ?: throw unreachable("$call has no answer")
  }

  private fun HttpRequestBuilder.setJson(fields: JsonObjectBuilder.() -> Unit) {
    contentType(ContentType.Application.Json)
    setBody(buildJsonObject(fields).toString())
  }
}

internal fun unreachable(detail: String) = Refusal(ApiError.Unavailable("Memos does not answer", "unreachable"), detail)

internal fun unexpected(detail: String) =
  Refusal(ApiError.Unavailable("Memos gives an answer that is not understood", "unexpected"), detail)

private val json = Json { ignoreUnknownKeys = true }

/** What Memos answered to [call], which holds no id and no text and goes to the log. */
private class Answer(
  val call: String,
  val isWrite: Boolean,
  val status: HttpStatusCode,
  bytes: ByteArray,
) {
  /** Null when it is not UTF-8: read as another text it could be written back. */
  val body: String? =
    try {
      bytes.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
      null
    }

  val error: MemosErrorDto? by lazy {
    try {
      json.decodeFromString<MemosErrorDto>(requireNotNull(body))
    } catch (_: IllegalArgumentException) {
      null
    }
  }

  @OptIn(ExperimentalSerializationApi::class)
  inline fun <reified T> read(): T {
    if (status != HttpStatusCode.OK) throw refusal()
    return try {
      json.decodeFromString<T>(requireNotNull(body))
    } catch (expected: IllegalArgumentException) {
      // Its message quotes the text that could not be read, so the log gets the names of missing fields at most.
      val fields = (expected as? MissingFieldException)?.missingFields
      throw unexpected("$call ${fields?.joinToString(" ") ?: "cannot be read"}")
    }
  }

  fun refusal(): Refusal {
    val detail = "$call ${status.value}"
    return when {
      status == HttpStatusCode.BadRequest && isWrite -> Refusal(ApiError.Defect("Memos calls the record malformed"), detail)
      status == HttpStatusCode.Unauthorized || status == HttpStatusCode.Forbidden ->
        Refusal(ApiError.Unavailable("Memos does not accept the token of the server", "refused"), detail)
      status == HttpStatusCode.TooManyRequests ->
        Refusal(tooLong().takeIf { isWrite } ?: ApiError.Unavailable("Memos takes no more requests for now", "limited"), detail)
      status >= HttpStatusCode.InternalServerError -> unreachable(detail)
      else -> unexpected(detail)
    }
  }

  private fun tooLong(): ApiError.TooLong? {
    val quota =
      error?.details?.firstOrNull { it.reason == "QUOTA_EXCEEDED" && it.metadata["metric"] == "MEMO_CONTENT_BYTES" }?.metadata
    val limit = quota?.get("limit")?.toIntOrNull()
    val size = quota?.get("usage")?.toIntOrNull()
    return if (limit == null || size == null) null else ApiError.TooLong("The record is larger than the storage takes", limit, size)
  }

  fun demand(
    field: String,
    isAsExpected: Boolean,
  ) {
    if (!isAsExpected) throw unexpected("$call gives another $field")
  }
}

/** Not made from the name of the owner, which can change: devices would take the same data for somebody else's. */
private fun accountOf(createTime: String): String = sha256(createTime).take(ACCOUNT_LENGTH)

private fun MemoDto.toRecord(isOwn: Boolean) =
  Record(
    id = name.removePrefix(NAME),
    content = content,
    createTime = createTime.instant,
    isOwn = isOwn,
    isComment = parent != null,
    isArchived = state == MemoStateDto.ARCHIVED,
    isPinned = pinned,
    isPrivate = visibility == PRIVATE,
    hiddenContent = attachments.isNotEmpty() || relations.isNotEmpty() || commentCount != 0,
  )
