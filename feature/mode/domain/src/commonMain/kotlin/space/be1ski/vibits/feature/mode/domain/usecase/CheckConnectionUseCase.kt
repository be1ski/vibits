package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.network.isCleartextRefused
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

private const val TAG = "CheckConnection"

/**
 * The network half of the way into Online. It can be abandoned at any moment: neither the pair nor the mode is stored here.
 */
@Inject
class CheckConnectionUseCase(
  private val connectionTester: ConnectionTester,
  private val credentialsRepository: CredentialsRepository,
  private val learnOnlineAccount: LearnOnlineAccountUseCase,
) : CheckServer {
  override suspend fun invoke(credentials: Credentials): CheckResult =
    runSuspendCatching {
      val pair = credentials.trimmed()
      val user = connectionTester(pair.baseUrl, pair.token).getOrThrow()
      // Without the account the connect step would compare the tokens and take the owner of the data for a stranger.
      if (isNewTokenOfStoredAddress(pair)) learnOnlineAccount().getOrThrow()
      CheckedCredentials(pair, account = null, user = user)
    }.onFailure { Log.w(TAG, "Check failed: ${it.logName()}") }
      .fold(onSuccess = CheckResult::Ready, onFailure = { CheckResult.Failed(it.toCredentialValidationError()) })

  private fun Throwable.toCredentialValidationError(): CredentialValidationError =
    if (isCleartextRefused()) CredentialValidationError.HttpsRequired else CredentialValidationError.NoServer

  private fun isNewTokenOfStoredAddress(pair: Credentials): Boolean {
    val stored = credentialsRepository.load()
    return stored.baseUrl.normalizeBaseUrl() == pair.baseUrl.normalizeBaseUrl() && stored.token.trim() != pair.token
  }
}
