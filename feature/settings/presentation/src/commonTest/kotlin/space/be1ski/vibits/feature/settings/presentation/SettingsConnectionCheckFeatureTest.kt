package space.be1ski.vibits.feature.settings.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.SaveCredentialsUseCase
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppWithMemosUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsCredentialsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsModeEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsPreferencesEffectHandler
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsConnectionCheckFeatureTest {
  private val credentialsRepository = FakeCredentialsRepository()
  private val appModeRepository = FakeAppModeRepository(AppMode.DEMO)
  private val preferencesRepository = FakePreferencesRepository()
  private val pendingChecks = mutableListOf<CompletableDeferred<Result<Unit>>>()
  private val checkedBaseUrls = mutableListOf<String>()
  private val notifications = mutableListOf<SettingsEffect.Notification>()

  @Test
  fun `when a check succeeds after Cancel then mode and saved connection stay as they were`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      runCurrent()

      pendingChecks.single().complete(Result.success(Unit))
      runCurrent()

      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
      assertEquals(0, appModeRepository.saveCalls)
      assertEquals(Credentials(baseUrl = "", token = ""), credentialsRepository.stored)
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(listOf<SettingsEffect.Notification>(SettingsEffect.Notification.DialogClosed), notifications)
    }

  @Test
  fun `when a check fails after Cancel then no error is kept`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      runCurrent()

      pendingChecks.single().complete(Result.failure(IllegalStateException("timeout")))
      runCurrent()

      assertNull(feature.state.value.validationError)
      assertEquals(0, credentialsRepository.saveCount)
    }

  @Test
  fun `when an older check succeeds after a newer one started then it is ignored`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://old.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      feature.startCheck("https://new.example")
      runCurrent()

      pendingChecks.first().complete(Result.success(Unit))
      runCurrent()

      assertEquals(listOf("https://old.example", "https://new.example"), checkedBaseUrls)
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
      assertTrue(feature.state.value.isOpen)
      assertTrue(feature.state.value.isValidating)
    }

  @Test
  fun `when an older check fails after a newer one started then it is ignored`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://old.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      feature.startCheck("https://new.example")
      runCurrent()

      pendingChecks.first().complete(Result.failure(IllegalStateException("timeout")))
      runCurrent()

      assertTrue(feature.state.value.isValidating)
      assertNull(feature.state.value.validationError)
    }

  @Test
  fun `when the newer check succeeds after an older one was ignored then its connection is saved`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://old.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      feature.startCheck("https://new.example")
      runCurrent()
      pendingChecks.first().complete(Result.success(Unit))
      runCurrent()

      pendingChecks.last().complete(Result.success(Unit))
      runCurrent()

      assertEquals(Credentials(baseUrl = "https://new.example", token = "token"), credentialsRepository.stored)
      assertEquals(1, credentialsRepository.saveCount)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
    }

  @Test
  fun `when the address changes during a check then its success saves nothing`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://checked.example")
      feature.send(SettingsAction.Input.UpdateBaseUrl("https://unchecked.example"))
      runCurrent()

      pendingChecks.single().complete(Result.success(Unit))
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, appModeRepository.saveCalls)
      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
      assertTrue(feature.state.value.isOpen)
      assertFalse(feature.state.value.isValidating)
      assertTrue(notifications.none { it is SettingsEffect.Notification.CredentialsSaved })
    }

  @Test
  fun `when Save is pressed again during a check then only the newer check saves the connection`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      runCurrent()
      val firstValidationId = feature.state.value.validationId
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()

      assertEquals(firstValidationId + 1, feature.state.value.validationId)
      assertEquals(listOf("https://test.example", "https://test.example"), checkedBaseUrls)

      pendingChecks.first().complete(Result.success(Unit))
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, appModeRepository.saveCalls)
      assertTrue(feature.state.value.isOpen)
      assertTrue(feature.state.value.isValidating)

      pendingChecks.last().complete(Result.success(Unit))
      runCurrent()

      assertEquals(Credentials(baseUrl = "https://test.example", token = "token"), credentialsRepository.stored)
      assertEquals(1, credentialsRepository.saveCount)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertFalse(feature.state.value.isOpen)
    }

  @Test
  fun `when a check succeeds without Cancel then connection is saved and mode switches to Online`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      runCurrent()

      pendingChecks.single().complete(Result.success(Unit))
      runCurrent()

      assertEquals(Credentials(baseUrl = "https://test.example", token = "token"), credentialsRepository.stored)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertFalse(feature.state.value.isOpen)
      assertTrue(notifications.contains(SettingsEffect.Notification.ModeChanged(AppMode.ONLINE)))
    }

  @Test
  fun `when a reset is confirmed during a check then its success saves nothing`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Reset.RequestReset)
      runCurrent()
      feature.send(SettingsAction.Reset.ConfirmReset)
      runCurrent()

      pendingChecks.single().complete(Result.success(Unit))
      runCurrent()

      assertEquals(Credentials(baseUrl = "", token = ""), credentialsRepository.stored)
      assertEquals(AppMode.NOT_SELECTED, appModeRepository.storedMode)
    }

  @Test
  fun `when every check fails then a new theme is still stored in Online`() =
    runTest {
      val feature = launchFeature()
      feature.openWithSavedConnection()
      feature.send(SettingsAction.Input.SelectTheme(AppTheme.DARK))
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()
      pendingChecks.forEach { it.complete(Result.failure(IllegalStateException("timeout"))) }
      runCurrent()

      assertEquals(AppTheme.DARK, preferencesRepository.stored.theme)
      assertFalse(feature.state.value.isOpen)
      assertEquals(Credentials(baseUrl = "https://saved.example", token = "saved-token"), credentialsRepository.stored)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
    }

  @Test
  fun `when a half-edited token is saved in Demo then the stored connection stays`() =
    runTest {
      val feature = launchFeature()
      feature.openWithSavedConnection()
      feature.send(SettingsAction.Input.UpdateToken("saved-tok"))
      feature.send(SettingsAction.Input.SelectMode(AppMode.DEMO))
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()

      assertEquals(Credentials(baseUrl = "https://saved.example", token = "saved-token"), credentialsRepository.stored)
      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
      assertFalse(feature.state.value.isOpen)
    }

  private fun TestScope.launchFeature(): FeatureImpl<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification> {
    val feature =
      FeatureImpl(
        name = "settings",
        initialState = SettingsState(appMode = AppMode.DEMO),
        reducer = settingsReducer,
        effectHandler = effectHandler(),
      )
    feature.launchIn(backgroundScope)
    backgroundScope.launch { feature.notifications.collect { notifications += it } }
    return feature
  }

  private fun FeatureImpl<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>.startCheck(baseUrl: String) {
    send(
      SettingsAction.Dialog.Open(
        baseUrl = "",
        token = "",
        appMode = AppMode.DEMO,
        language = AppLanguage.SYSTEM,
        theme = AppTheme.SYSTEM,
        syncDebounceSeconds = 30,
      ),
    )
    send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
    send(SettingsAction.Input.UpdateBaseUrl(baseUrl))
    send(SettingsAction.Input.UpdateToken("token"))
    send(SettingsAction.SaveAndLogs.Save)
  }

  private fun FeatureImpl<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>.openWithSavedConnection() {
    appModeRepository.saveMode(AppMode.ONLINE)
    credentialsRepository.save(Credentials(baseUrl = "https://saved.example", token = "saved-token"))
    send(
      SettingsAction.Dialog.Open(
        baseUrl = "https://saved.example",
        token = "saved-token",
        appMode = AppMode.ONLINE,
        language = AppLanguage.SYSTEM,
        theme = AppTheme.SYSTEM,
        syncDebounceSeconds = 30,
      ),
    )
  }

  private fun effectHandler(): SettingsEffectHandler {
    val resetApp =
      ResetAppUseCase(
        appModeRepository,
        credentialsRepository,
        preferencesRepository,
        FakeOnboardingStore(),
        FakeOfflineFirstMemoOperations(),
      )
    return SettingsEffectHandler(
      credentialsHandler =
        SettingsCredentialsEffectHandler(
          connectionTester = { baseUrl, _ ->
            checkedBaseUrls += baseUrl
            CompletableDeferred<Result<Unit>>().also { pendingChecks += it }.await()
          },
          saveCredentials = SaveCredentialsUseCase(credentialsRepository),
        ),
      modeHandler =
        SettingsModeEffectHandler(
          switchAppMode = SwitchAppModeUseCase(appModeRepository),
          resetApp = resetApp,
          resetAppWithMemos = ResetAppWithMemosUseCase(resetApp, FakeMemoStorageManager()),
          offlineFirstMemoOperations = FakeOfflineFirstMemoOperations(),
        ),
      preferencesHandler =
        SettingsPreferencesEffectHandler(
          saveLanguage = SaveLanguageUseCase(preferencesRepository, LocaleProvider()),
          saveTheme = SaveThemeUseCase(preferencesRepository),
          saveSyncDebounce = SaveSyncDebounceUseCase(preferencesRepository),
        ),
    )
  }
}
