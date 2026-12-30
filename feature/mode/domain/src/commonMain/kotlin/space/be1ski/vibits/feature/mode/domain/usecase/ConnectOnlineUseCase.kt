package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.isSameAccount
import space.be1ski.vibits.feature.auth.domain.model.normalizeBaseUrl
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

private const val TAG = "ConnectOnline"

/**
 * The local half of the way into Online. The online data of one account never stands beside the account
 * or the pair of another one, wherever the process stops: the data goes first, then its account, then the new ones come.
 * Once the new pair is stored nothing is undone: every state behind it is a valid one of the new account.
 */
@Inject
class ConnectOnlineUseCase(
  private val credentialsRepository: CredentialsRepository,
  private val onlineAccountStore: OnlineAccountStore,
  private val appModeRepository: AppModeRepository,
  private val offlineFirstMemoOperations: OfflineFirstMemoOperations,
) {
  /**
   * @param discardUnsent the user agreed to lose the unsent changes of another account
   */
  suspend operator fun invoke(
    checked: CheckedCredentials,
    discardUnsent: Boolean,
  ): ConnectResult =
    runSuspendCatching {
      val oldCredentials = credentialsRepository.load()
      val oldAccount = onlineAccountStore.load()
      val oldMode = appModeRepository.loadMode()
      if (isSameAccount(oldAccount, oldCredentials, checked.credentials, checked.user)) {
        val account = checked.account(knownCreateTimeOf = oldAccount)
        writeConnection(checked.credentials, account, oldCredentials, oldMode)
        ConnectResult.Connected(accountChanged = false)
      } else {
        val isCleared =
          clearOldData(discardUnsent) {
            onlineAccountStore.clear()
            writeConnection(checked.credentials, checked.account(), oldCredentials, oldMode)
          }
        if (isCleared) ConnectResult.Connected(accountChanged = true) else ConnectResult.UnsentChanges
      }
    }.onFailure { Log.e(TAG, "Connecting failed: ${it.logName()}") }
      .getOrDefault(ConnectResult.Failed)

  private suspend fun clearOldData(
    discardUnsent: Boolean,
    afterwards: () -> Unit,
  ): Boolean =
    if (discardUnsent) {
      offlineFirstMemoOperations.clearOnlineData(afterwards)
      true
    } else {
      offlineFirstMemoOperations.clearOnlineDataIfSent(afterwards)
    }

  /**
   * If [account] cannot be stored, the step goes on. What is stored then is the same account or none,
   * and only if there is none can [LearnOnlineAccountUseCase] learn it later.
   */
  private fun writeConnection(
    credentials: Credentials,
    account: OnlineAccount?,
    oldCredentials: Credentials,
    oldMode: AppMode,
  ) {
    writeCatching { credentialsRepository.save(credentials) }
      .onFailure {
        // The stores write the address and the token one after the other.
        writeCatching { credentialsRepository.save(oldCredentials) }
          .onFailure { Log.e(TAG, "Putting the old pair back failed: ${it.logName()}") }
      }.getOrThrow()
    if (account != null) {
      writeCatching { onlineAccountStore.save(account) }
        .onFailure { Log.w(TAG, "Storing the account failed: ${it.logName()}") }
    }
    if (oldMode != AppMode.ONLINE) appModeRepository.saveMode(AppMode.ONLINE)
  }

  /** Catches everything: [write] cannot suspend, so there is no cancellation to let through. */
  private fun writeCatching(write: () -> Unit): Result<Unit> =
    try {
      Result.success(write())
    } catch (expected: Throwable) {
      Result.failure(expected)
    }

  /** A server that stops giving the creation time does not erase the known one, which tells a recreated user apart. */
  private fun CheckedCredentials.account(knownCreateTimeOf: OnlineAccount? = null): OnlineAccount? =
    user?.let {
      val createTime = it.createTime ?: knownCreateTimeOf?.user?.createTime
      OnlineAccount(credentials.baseUrl.normalizeBaseUrl(), it.copy(createTime = createTime))
    }
}
