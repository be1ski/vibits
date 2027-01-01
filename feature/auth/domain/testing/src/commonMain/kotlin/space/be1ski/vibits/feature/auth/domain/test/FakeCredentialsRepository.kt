package space.be1ski.vibits.feature.auth.domain.test

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository

class FakeCredentialsRepository(
  initial: Credentials = Credentials(baseUrl = "", token = ""),
) : CredentialsRepository {
  var stored: Credentials = initial
    private set
  var saveCount: Int = 0
    private set
  var loadFailure: Throwable? = null
  var saveFailure: Throwable? = null

  override fun load(): Credentials {
    loadFailure?.let { throw it }
    return stored
  }

  override fun save(credentials: Credentials) {
    saveFailure?.let { throw it }
    stored = credentials
    saveCount += 1
  }
}
