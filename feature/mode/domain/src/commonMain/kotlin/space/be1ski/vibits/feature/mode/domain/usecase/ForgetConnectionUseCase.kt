package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations

/** The copy of the online data, and with it the address, the key and the account. */
@Inject
class ForgetConnectionUseCase(
  private val offlineFirstMemoOperations: OfflineFirstMemoOperations,
  private val credentialsRepository: CredentialsRepository,
  private val onlineAccountStore: OnlineAccountStore,
) {
  suspend operator fun invoke() {
    offlineFirstMemoOperations.clearOnlineData(afterwards = { credentialsRepository.save(Credentials(baseUrl = "", token = "")) })
    onlineAccountStore.clear()
  }
}
