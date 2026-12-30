package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.model.isFilled
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester

private const val TAG = "LearnOnlineAccount"

/**
 * The online data of an older version has no stored account and counts as that of the stored pair.
 * Asks the server whose this pair is, while its token still works.
 * It fails only when the local stores do: a server that does not tell the user leaves the account unknown.
 */
@Inject
class LearnOnlineAccountUseCase(
  private val connectionTester: ConnectionTester,
  private val credentialsRepository: CredentialsRepository,
  private val onlineAccountStore: OnlineAccountStore,
) {
  suspend operator fun invoke(): Result<Unit> =
    runSuspendCatching {
      val credentials = credentialsRepository.load()
      if (onlineAccountStore.load() == null && credentials.isFilled) {
        connectionTester(credentials.baseUrl, credentials.token)
          .onSuccess { user -> if (user != null) storeUnlessChanged(credentials, user) }
          .onFailure(::logUnknown)
      }
    }.onFailure(::logUnknown)

  private fun logUnknown(failure: Throwable) = Log.w(TAG, "The account of the stored pair stays unknown: ${failure.logName()}")

  // Not a suspend function: nothing may change the pair or the account between the look at them and the write.
  private fun storeUnlessChanged(
    asked: Credentials,
    user: ServerUser,
  ) {
    if (credentialsRepository.load() == asked && onlineAccountStore.load() == null) {
      onlineAccountStore.save(OnlineAccount(asked.baseUrl.normalizeBaseUrl(), user))
    }
  }
}
