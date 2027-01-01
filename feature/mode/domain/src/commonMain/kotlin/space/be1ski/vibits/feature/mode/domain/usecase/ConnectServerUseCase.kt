package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.utils.coroutines.runSuspendCatching
import space.be1ski.vibits.core.utils.logging.Log
import space.be1ski.vibits.core.utils.logging.logName
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.journal.domain.OnlineJournal
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository

private const val TAG = "ConnectServer"

/**
 * The pair goes first: a pass that starts before the copy of the other account is gone meets another account and does nothing.
 * The mode goes last: whatever fails before it leaves the screens in the mode they show, and the step can be repeated.
 */
@Inject
class ConnectServerUseCase(
  private val journal: OnlineJournal,
  private val credentialsRepository: CredentialsRepository,
  private val appModeRepository: AppModeRepository,
) : ConnectServer {
  override suspend fun invoke(
    checked: CheckedCredentials,
    dropCopy: Boolean,
  ): ConnectResult {
    val kept =
      runSuspendCatching { journal.kept() }
        .onFailure { Log.e(TAG, "The queue does not read: ${it.logName()}") }
        .getOrElse { return ConnectResult.Unreadable }
    val isOther = kept.account != null && kept.account != checked.account
    return if (isOther && !dropCopy) ConnectResult.OtherData(kept.unsent) else connect(checked, isOther)
  }

  private suspend fun connect(
    checked: CheckedCredentials,
    isOther: Boolean,
  ): ConnectResult =
    runSuspendCatching {
      credentialsRepository.save(checked.credentials)
      if (isOther) check(journal.dropCopy()) { "The copy is still there" } else journal.endPass()
      if (appModeRepository.loadMode() != AppMode.ONLINE) appModeRepository.saveModeOnDisk(AppMode.ONLINE)
      ConnectResult.Connected(accountChanged = isOther)
    }.onFailure { Log.e(TAG, "Connecting failed: ${it.logName()}") }
      .getOrDefault(ConnectResult.Failed)
}
