package space.be1ski.vibits.feature.auth.data.internal

import space.be1ski.vibits.feature.auth.data.LocalCredentials
import space.be1ski.vibits.feature.auth.data.platform.CredentialsStore

private const val LINE_COUNT = 2

/** Keeps the pair as one value with two lines, address and key: an old key never goes to a new address. */
internal class CredentialsStoreImpl(
  private val stored: StoredValue,
) : CredentialsStore {
  override fun load(): LocalCredentials {
    val lines = stored.read()?.split('\n')?.map(String::trim)
    return if (lines?.size == LINE_COUNT && lines.all(String::isNotEmpty)) {
      LocalCredentials(baseUrl = lines[0], token = lines[1])
    } else {
      LocalCredentials(baseUrl = "", token = "")
    }
  }

  override fun save(credentials: LocalCredentials) {
    val old = stored.read()
    val new = credentials.run { if (baseUrl.isBlank() || token.isBlank()) null else "$baseUrl\n$token" }
    runCatching { stored.write(new) }.onFailure { failure ->
      runCatching { stored.write(old) }.onFailure(failure::addSuppressed)
      throw failure
    }
  }
}
