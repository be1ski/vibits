package space.be1ski.vibits.feature.mode.domain.usecase

import dev.zacsweers.metro.Inject
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.journal.domain.OnlineJournal

/** The copy of the online data, and with it the address and the key. */
@Inject
class ForgetConnectionUseCase(
  private val journal: OnlineJournal,
  private val credentialsRepository: CredentialsRepository,
) {
  suspend operator fun invoke() {
    check(journal.dropCopy()) { "The copy is still there" }
    credentialsRepository.save(Credentials(baseUrl = "", token = ""))
  }
}
