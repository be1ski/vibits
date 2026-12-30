package space.be1ski.vibits.feature.auth.domain.test

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository

class FakeCredentialsRepository(
  initial: Credentials = Credentials(baseUrl = "", token = ""),
  private val secureStorageCredentials: Credentials? = null,
  private val secureStorageAvailable: Boolean = false,
) : CredentialsRepository {
  var stored: Credentials = initial
    private set
  var saveCount: Int = 0
    private set
  var loadFailure: Throwable? = null

  override fun load(): Credentials {
    loadFailure?.let { throw it }
    return stored
  }

  override fun save(credentials: Credentials) {
    stored = credentials
    saveCount += 1
  }

  override fun loadFromSecureStorage(): Credentials? = secureStorageCredentials

  override fun isSecureStorageAvailable(): Boolean = secureStorageAvailable
}
