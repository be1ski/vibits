package space.be1ski.vibits.feature.auth.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.env.LocalConfigProvider
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.maskUrl
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.isFilled

private const val TAG = "ConfiguredCredentials"
private const val CONFIG_MEMOS_BASE_URL = "memos.baseUrl"
private const val CONFIG_MEMOS_TOKEN = "memos.token"

/**
 * The pair of the local configuration stands in while nothing is stored. It is never stored here: that would put it
 * beside the online data of another account.
 */
@Inject
class LoadStoredOrConfiguredCredentialsUseCase(
  private val loadCredentials: LoadCredentialsUseCase,
  private val localConfigProvider: LocalConfigProvider,
) {
  operator fun invoke(): Credentials {
    val stored = loadCredentials()
    if (stored.baseUrl.isNotBlank() || stored.token.isNotBlank()) return stored

    val configured =
      Credentials(
        baseUrl = localConfigProvider.get(CONFIG_MEMOS_BASE_URL).orEmpty(),
        token = localConfigProvider.get(CONFIG_MEMOS_TOKEN).orEmpty(),
      )
    Log.i(TAG, "Nothing stored, configured: baseUrl='${configured.baseUrl.maskUrl()}' isFilled=${configured.isFilled}")
    return if (configured.isFilled) configured else stored
  }
}
