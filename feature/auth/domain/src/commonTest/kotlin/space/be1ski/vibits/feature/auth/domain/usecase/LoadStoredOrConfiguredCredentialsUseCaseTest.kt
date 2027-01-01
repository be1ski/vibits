package space.be1ski.vibits.feature.auth.domain.usecase

import space.be1ski.vibits.core.platform.test.createFakeLocalConfigProvider
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import kotlin.test.Test
import kotlin.test.assertEquals

class LoadStoredOrConfiguredCredentialsUseCaseTest {
  private val config = mapOf("vibits.address" to "https://config.com", "vibits.key" to "config-token")

  @Test
  fun `when any part is stored then the stored pair is returned`() =
    listOf(
      Credentials(baseUrl = "https://existing.com", token = "existing-token"),
      Credentials(baseUrl = "https://existing.com", token = ""),
      Credentials(baseUrl = "", token = "existing-token"),
    ).forEach { stored -> assertLoaded(expected = stored, stored = stored, config = config) }

  @Test
  fun `when nothing is stored then the configured pair is returned and not stored`() =
    listOf(
      Credentials(baseUrl = "", token = ""),
      Credentials(baseUrl = " ", token = " "),
    ).forEach { stored ->
      assertLoaded(expected = Credentials(baseUrl = "https://config.com", token = "config-token"), stored = stored, config = config)
    }

  @Test
  fun `when nothing is stored and the configured pair is not complete then the stored pair is returned`() =
    listOf(
      emptyMap(),
      config - "vibits.key",
      config - "vibits.address",
      config + ("vibits.key" to " "),
      config + ("vibits.address" to " "),
    ).forEach { incomplete ->
      val empty = Credentials(baseUrl = "", token = "")
      assertLoaded(expected = empty, stored = empty, config = incomplete)
    }

  private fun assertLoaded(
    expected: Credentials,
    stored: Credentials,
    config: Map<String, String>,
  ) {
    val repository = FakeCredentialsRepository(initial = stored)
    val useCase = LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(repository), createFakeLocalConfigProvider(config))

    assertEquals(expected, useCase())
    assertEquals(0, repository.saveCount)
  }
}
