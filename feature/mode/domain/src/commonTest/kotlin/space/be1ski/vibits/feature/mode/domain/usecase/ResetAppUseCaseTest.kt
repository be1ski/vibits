package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.repository.OnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.MemoStorageManager
import space.be1ski.vibits.feature.mode.domain.model.ResetResult
import space.be1ski.vibits.feature.mode.domain.repository.AppModeRepository
import space.be1ski.vibits.feature.onboarding.domain.repository.OnboardingStore
import space.be1ski.vibits.feature.settings.domain.model.TimeRangeTab
import space.be1ski.vibits.feature.settings.domain.model.UserPreferences
import space.be1ski.vibits.feature.settings.domain.repository.PreferencesRepository
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ResetAppUseCaseTest {
  private val settingsOnly = listOf("mode", "online data", "pair", "account", "settings", "onboarding")
  private val everything = listOf("mode", "offline data", "online data", "pair", "account", "settings", "onboarding")

  @Test
  fun `when only the settings are reset then the mode goes first and the offline data stays`() =
    runTest {
      val device = Device()

      assertEquals(ResetResult.COMPLETE, device.reset(everything = false))

      assertEquals(settingsOnly, device.gone)
    }

  @Test
  fun `when everything is reset then the offline data goes right after the mode`() =
    runTest {
      val device = Device()

      assertEquals(ResetResult.COMPLETE, device.reset(everything = true))

      assertEquals(everything, device.gone)
    }

  @Test
  fun `when the mode cannot be taken away then nothing else is touched`() =
    runTest {
      listOf(false, true).forEach { everything ->
        val device = Device(failing = "mode")

        assertEquals(ResetResult.MODE_KEPT, device.reset(everything))

        assertEquals(emptyList(), device.gone)
        assertEquals(AppMode.ONLINE, device.mode)
      }
    }

  @Test
  fun `when a later step fails then it ends there without a mode and a reset after a restart takes the rest`() =
    runTest {
      mapOf(false to settingsOnly, true to everything).forEach { (isEverything, steps) ->
        steps.drop(1).forEach { step ->
          val device = Device(failing = step)

          assertEquals(ResetResult.INCOMPLETE, device.reset(isEverything), step)
          assertEquals(steps.takeWhile { it != step }, device.gone, step)
          assertEquals(AppMode.NOT_SELECTED, device.mode, step)

          device.failing = null
          device.gone.clear()

          assertEquals(ResetResult.COMPLETE, device.reset(isEverything), step)
          assertEquals(steps, device.gone, step)
        }
      }
    }

  @Test
  fun `when it is cancelled then that is no failure`() =
    runTest {
      everything.forEach { step ->
        val device = Device(failing = step, failure = CancellationException("closed"))

        assertFailsWith<CancellationException>(step) { device.reset(everything = true) }
      }
    }

  /** [gone] are the things taken from the stores, in their order. Each reset is one of a new start, over what is stored. */
  private class Device(
    var failing: String? = null,
    private val failure: Exception = IllegalStateException("disk full"),
  ) {
    val gone = mutableListOf<String>()
    var mode = AppMode.ONLINE
      private set

    suspend fun reset(everything: Boolean): ResetResult = createUseCase()(everything)

    private fun createUseCase() =
      ResetAppUseCase(
        appModeRepository =
          object : AppModeRepository {
            override fun loadMode(): AppMode = mode

            override fun saveMode(mode: AppMode) = error("The reset waits until the mode is gone")

            override suspend fun saveModeOnDisk(mode: AppMode) = error("The reset stores no mode")

            override suspend fun forgetMode() {
              take("mode")
              this@Device.mode = AppMode.NOT_SELECTED
            }
          },
        memoStorageManager =
          object : MemoStorageManager {
            override fun clearAll() = take("offline data")
          },
        forgetConnection =
          ForgetConnectionUseCase(
            offlineFirstMemoOperations =
              object : OfflineFirstMemoOperations by FakeOfflineFirstMemoOperations() {
                override suspend fun clearOnlineData(afterwards: () -> Unit) {
                  take("online data")
                  afterwards()
                }
              },
            credentialsRepository =
              object : CredentialsRepository {
                override fun load(): Credentials = error("Nobody asks for the pair")

                override fun save(credentials: Credentials) {
                  assertEquals(Credentials(baseUrl = "", token = ""), credentials)
                  take("pair")
                }
              },
            onlineAccountStore =
              object : OnlineAccountStore {
                override fun load(): OnlineAccount? = error("Nobody asks for the account")

                override fun save(account: OnlineAccount) = error("No account comes with a reset")

                override fun clear() = take("account")
              },
          ),
        preferencesRepository =
          object : PreferencesRepository {
            override fun load(): UserPreferences = error("Nobody asks for the settings")

            override fun save(preferences: UserPreferences) {
              assertEquals(UserPreferences(TimeRangeTab.WEEKS), preferences)
              take("settings")
            }
          },
        onboardingStore =
          object : OnboardingStore {
            override fun isOnboardingCompleted(): Boolean = error("Nobody asks for the onboarding")

            override fun markOnboardingCompleted() = error("No onboarding ends with a reset")

            override fun reset() = take("onboarding")
          },
      )

    private fun take(thing: String) {
      if (failing == thing) throw failure
      gone += thing
    }
  }
}
