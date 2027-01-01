package space.be1ski.vibits.feature.mode.domain.usecase

import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations

/** Everything a killed process would leave on the device. */
internal data class StoredState(
  val credentials: Credentials,
  val account: OnlineAccount?,
  val mode: AppMode,
  val cache: List<String>,
  val queue: List<String>,
)

internal enum class Step { READ_QUEUE, CLEAR_DATA, REMOVE_ACCOUNT, SAVE_CREDENTIALS, SAVE_ACCOUNT, SAVE_MODE }

/**
 * The stores of the app over one state. After every write [history] gets the whole state,
 * and [writesOutsideClearing] too when no clearing keeps a sync out at that moment.
 * @param failures the exception of a step by its number, counted from 1
 */
internal class RecordingDevice(
  initial: StoredState,
  private val failures: Map<Pair<Step, Int>, Throwable> = emptyMap(),
) {
  var stored = initial
    private set
  val history = mutableListOf<StoredState>()
  val writesOutsideClearing = mutableListOf<StoredState>()
  private val calls = mutableMapOf<Step, Int>()
  private var isClearing = false

  val credentialsRepository =
    object : CredentialsRepository by FakeCredentialsRepository() {
      override fun load(): Credentials = stored.credentials

      // The platforms write the address and the token one after the other.
      override fun save(credentials: Credentials) {
        failAt(Step.SAVE_CREDENTIALS) { stored = stored.copy(credentials = stored.credentials.copy(baseUrl = credentials.baseUrl)) }
        write(stored.copy(credentials = credentials))
      }
    }

  val onlineAccountStore =
    object : OnlineAccountStore {
      override fun load(): OnlineAccount? = stored.account

      override fun save(account: OnlineAccount) {
        failAt(Step.SAVE_ACCOUNT)
        write(stored.copy(account = account))
      }

      override fun clear() {
        failAt(Step.REMOVE_ACCOUNT)
        write(stored.copy(account = null))
      }
    }

  val appModeRepository =
    object : AppModeRepository {
      override fun loadMode(): AppMode = stored.mode

      override fun saveMode(mode: AppMode) {
        failAt(Step.SAVE_MODE)
        write(stored.copy(mode = mode))
      }

      override suspend fun saveModeOnDisk(mode: AppMode) = error("The old way does not wait for the disk")

      override suspend fun forgetMode() = error("No part of the way into Online")
    }

  val offlineFirstMemoOperations =
    object : OfflineFirstMemoOperations by FakeOfflineFirstMemoOperations() {
      override suspend fun hasUnsentChanges(): Boolean {
        failAt(Step.READ_QUEUE)
        return stored.queue.isNotEmpty()
      }

      override suspend fun clearOnlineData(afterwards: () -> Unit) {
        failAt(Step.CLEAR_DATA)
        isClearing = true
        try {
          write(stored.copy(cache = emptyList(), queue = emptyList()))
          afterwards()
        } finally {
          isClearing = false
        }
      }

      override suspend fun clearOnlineDataIfSent(afterwards: () -> Unit): Boolean {
        if (hasUnsentChanges()) return false
        clearOnlineData(afterwards)
        return true
      }
    }

  private fun failAt(
    step: Step,
    beforeFailure: () -> Unit = {},
  ) {
    val call = calls.getOrElse(step) { 0 } + 1
    calls[step] = call
    failures[step to call]?.let {
      beforeFailure()
      throw it
    }
  }

  private fun write(state: StoredState) {
    stored = state
    history += state
    if (!isClearing) writesOutsideClearing += state
  }
}
