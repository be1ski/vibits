package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.auth.domain.model.trimmed
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials

/**
 * The network half of the way into Online. It can be abandoned at any moment: neither the pair nor the mode is stored here.
 */
@Inject
class CheckConnectionUseCase(
  private val connectionTester: ConnectionTester,
  private val credentialsRepository: CredentialsRepository,
  private val learnOnlineAccount: LearnOnlineAccountUseCase,
) {
  suspend operator fun invoke(credentials: Credentials): Result<CheckedCredentials> =
    runSuspendCatching {
      val pair = credentials.trimmed()
      val user = connectionTester(pair.baseUrl, pair.token).getOrThrow()
      // Without the account the connect step would compare the tokens and take the owner of the data for a stranger.
      if (isNewTokenOfStoredAddress(pair)) learnOnlineAccount().getOrThrow()
      CheckedCredentials(pair, user)
    }

  private fun isNewTokenOfStoredAddress(pair: Credentials): Boolean {
    val stored = credentialsRepository.load()
    return stored.baseUrl.normalizeBaseUrl() == pair.baseUrl.normalizeBaseUrl() && stored.token.trim() != pair.token
  }
}
