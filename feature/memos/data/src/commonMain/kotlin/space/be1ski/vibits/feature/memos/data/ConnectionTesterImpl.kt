package space.be1ski.vibits.feature.memos.data

import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.memos.data.remote.MemosApi
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester

private const val TAG = "ConnectionTester"

@Inject
@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
internal class ConnectionTesterImpl(
  private val memosApi: MemosApi,
) : ConnectionTester {
  override suspend operator fun invoke(
    baseUrl: String,
    token: String,
  ): Result<ServerUser?> {
    Log.d(TAG, "Testing connection...")
    return runSuspendCatching {
      val user = memosApi.getCurrentUser(baseUrl, token)
      if (user == null) {
        memosApi.listMemos(
          baseUrl = baseUrl,
          token = token,
          pageSize = 1,
          pageToken = null,
        )
      }
      user
    }.onSuccess {
      Log.i(TAG, "Connection successful, user known: ${it != null}")
    }.onFailure {
      // Not the message: for a token that is no valid header value Ktor quotes the whole header.
      Log.w(TAG, "Connection failed: ${it.logName()}")
    }
  }
}
