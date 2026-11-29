package space.be1ski.vibits.feature.memos.data.remote

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.feature.memos.data.remote.dto.CreateMemoRequestDto
import space.be1ski.vibits.feature.memos.data.remote.dto.ListMemosResponseDto
import space.be1ski.vibits.feature.memos.data.remote.dto.MemoDto
import space.be1ski.vibits.feature.memos.data.remote.dto.UpdateMemoRequestDto

private const val TAG = "MemosApi"

private fun String.normalizeBaseUrl(): String = trim().trimEnd('/')

// The body is left out of the error: a server may echo the token back in it.
private fun HttpResponse.requireSuccess(): HttpResponse = apply { if (!status.isSuccess()) throw MemosHttpException(status) }

@Inject
@SingleIn(AppScope::class)
class MemosApi(
  private val httpClient: HttpClient,
) {
  suspend fun listMemos(
    baseUrl: String,
    token: String,
    pageSize: Int,
    pageToken: String?,
  ): ListMemosResponseDto {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/memos"
    Log.i(TAG, "GET $fullUrl")
    return runSuspendCatching {
      val response: ListMemosResponseDto =
        httpClient
          .get(fullUrl) {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("pageSize", pageSize)
            parameter("limit", pageSize)
            if (!pageToken.isNullOrBlank()) {
              parameter("pageToken", pageToken)
            }
          }.requireSuccess()
          .body()
      // Memos 26.11.2+ lists comments as memos with a parent. Its `parent == null` filter
      // is rejected by 26.10.0–26.11.1, so comments are dropped here instead.
      val memos = response.memos.filter { it.parent.isNullOrEmpty() }
      Log.i(TAG, "GET $fullUrl -> OK, ${memos.size} memos")
      response.copy(memos = memos)
    }.onFailure { e ->
      Log.e(TAG, "GET $fullUrl -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun updateMemo(
    baseUrl: String,
    token: String,
    name: String,
    content: String,
  ): MemoDto {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/$name"
    Log.i(TAG, "PATCH $fullUrl")
    return runSuspendCatching {
      val response: MemoDto =
        httpClient
          .patch(fullUrl) {
            header(HttpHeaders.Authorization, "Bearer $token")
            parameter("updateMask", "content")
            contentType(ContentType.Application.Json)
            setBody(UpdateMemoRequestDto(content = content))
          }.requireSuccess()
          .body()
      Log.i(TAG, "PATCH $fullUrl -> OK")
      response
    }.onFailure { e ->
      Log.e(TAG, "PATCH $fullUrl -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun createMemo(
    baseUrl: String,
    token: String,
    content: String,
  ): MemoDto {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/memos"
    Log.i(TAG, "POST $fullUrl")
    return runSuspendCatching {
      val response: MemoDto =
        httpClient
          .post(fullUrl) {
            header(HttpHeaders.Authorization, "Bearer $token")
            contentType(ContentType.Application.Json)
            setBody(CreateMemoRequestDto(content = content))
          }.requireSuccess()
          .body()
      Log.i(TAG, "POST $fullUrl -> OK")
      response
    }.onFailure { e ->
      Log.e(TAG, "POST $fullUrl -> FAILED", e)
    }.getOrThrow()
  }

  suspend fun deleteMemo(
    baseUrl: String,
    token: String,
    name: String,
  ) {
    val fullUrl = "${baseUrl.normalizeBaseUrl()}/api/$name"
    Log.i(TAG, "DELETE $fullUrl")
    runSuspendCatching {
      httpClient
        .delete(fullUrl) {
          header(HttpHeaders.Authorization, "Bearer $token")
        }.requireSuccess()
      Log.i(TAG, "DELETE $fullUrl -> OK")
    }.onFailure { e ->
      Log.e(TAG, "DELETE $fullUrl -> FAILED", e)
    }.getOrThrow()
  }
}

internal class MemosHttpException(
  val status: HttpStatusCode,
) : Exception("HTTP $status")
