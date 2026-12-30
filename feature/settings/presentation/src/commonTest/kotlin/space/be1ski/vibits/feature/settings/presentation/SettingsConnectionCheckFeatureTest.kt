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
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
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

private typealias SettingsFeature =
  FeatureImpl<SettingsAction, SettingsState, SettingsEffect.Command, SettingsEffect.Notification>

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsConnectionCheckFeatureTest {
  private val credentialsRepository = FakeCredentialsRepository()
  private val appModeRepository = FakeAppModeRepository(AppMode.DEMO)
  private val preferencesRepository = FakePreferencesRepository()
  private val onlineAccountStore = FakeOnlineAccountStore()
  private val offlineFirstMemoOperations = FakeOfflineFirstMemoOperations()
  private val pendingChecks = mutableListOf<CompletableDeferred<Result<ServerUser?>>>()
  private val checkedBaseUrls = mutableListOf<String>()
  private val notifications = mutableListOf<SettingsEffect.Notification>()
  private val alice = OnlineAccount("https://a.example", ServerUser("users/alice", createTime = null))

  @Test
  fun `when a check succeeds after Cancel then mode and saved connection stay as they were`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      runCurrent()

      pendingChecks.single().complete(Result.success(null))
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

      pendingChecks.first().complete(Result.success(null))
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
      pendingChecks.first().complete(Result.success(null))
      runCurrent()

      pendingChecks.last().complete(Result.success(null))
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

      pendingChecks.single().complete(Result.success(null))
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, appModeRepository.saveCalls)
      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
      assertTrue(feature.state.value.isOpen)
      assertFalse(feature.state.value.isValidating)
      assertEquals(emptyList(), notifications)
    }

  @Test
  fun `when Offline is selected during a check then its success connects nothing and Offline stays selected`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Input.SelectMode(AppMode.OFFLINE))
      runCurrent()

      pendingChecks.single().complete(Result.success(null))
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, offlineFirstMemoOperations.clearOnlineDataCalls)
      assertEquals(0, appModeRepository.saveCalls)
      assertTrue(feature.state.value.isOpen)
      assertEquals(AppMode.OFFLINE, feature.state.value.appMode)
      assertEquals(emptyList(), notifications)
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

      pendingChecks.first().complete(Result.success(null))
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, appModeRepository.saveCalls)
      assertTrue(feature.state.value.isOpen)
      assertTrue(feature.state.value.isValidating)

      pendingChecks.last().complete(Result.success(null))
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

      pendingChecks.single().complete(Result.success(null))
      runCurrent()

      assertEquals(Credentials(baseUrl = "https://test.example", token = "token"), credentialsRepository.stored)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertFalse(feature.state.value.isOpen)
      val connected = SettingsEffect.Notification.OnlineConnected(Credentials("https://test.example", "token"), accountChanged = true)
      assertTrue(connected in notifications)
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

      pendingChecks.single().complete(Result.success(null))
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

  @Test
  fun `when the user goes to another account after unsent changes and Demo then discarding them connects it`() =
    runTest {
      val feature = askAboutUnsentChangesOfAlice()

      feature.send(SettingsAction.Connection.ConfirmDiscard)
      runCurrent()

      assertEquals(Credentials("https://b.example", "token-b"), credentialsRepository.stored)
      assertEquals(OnlineAccount("https://b.example", ServerUser("users/bob", createTime = null)), onlineAccountStore.stored)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertEquals(emptyList(), offlineFirstMemoOperations.getCachedMemos())
      assertEquals(1, offlineFirstMemoOperations.clearOnlineDataCalls)
      assertFalse(feature.state.value.isOpen)
      val connected = SettingsEffect.Notification.OnlineConnected(Credentials("https://b.example", "token-b"), accountChanged = true)
      assertEquals(connected, notifications.last())
    }

  @Test
  fun `when the user keeps the unsent changes then nothing is switched and Save asks again`() =
    runTest {
      val feature = askAboutUnsentChangesOfAlice()

      feature.send(SettingsAction.Connection.CancelDiscard)
      runCurrent()

      assertAliceAndHerChangesAreKept()
      assertTrue(feature.state.value.isOpen)
      assertFalse(feature.state.value.showDiscardQuestion)

      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()
      pendingChecks.last().complete(Result.success(ServerUser("users/bob", createTime = null)))
      runCurrent()

      assertTrue(feature.state.value.showDiscardQuestion)
      assertAliceAndHerChangesAreKept()
    }

  @Test
  fun `when the same user takes a new token then the unsent changes stay without a question`() =
    runTest {
      signInAsAliceWithUnsentChanges()
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.send(SettingsAction.Input.UpdateToken("new-token-a"))
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()

      pendingChecks.single().complete(Result.success(ServerUser("users/alice", createTime = null)))
      runCurrent()

      assertEquals(Credentials("https://a.example", "new-token-a"), credentialsRepository.stored)
      assertEquals(listOf("unsent"), offlineFirstMemoOperations.getCachedMemos().map { it.content })
      assertEquals(0, offlineFirstMemoOperations.clearOnlineDataCalls)
      assertFalse(feature.state.value.isOpen)
      val connected = SettingsEffect.Notification.OnlineConnected(Credentials("https://a.example", "new-token-a"), accountChanged = false)
      assertEquals(connected, notifications.last())
    }

  @Test
  fun `when the connect step fails then the form shows it and nothing is stored or announced`() =
    runTest {
      offlineFirstMemoOperations.clearOnlineDataFailure = IllegalStateException("database locked")
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Input.SelectTheme(AppTheme.DARK))
      feature.send(SettingsAction.Input.SelectLanguage(AppLanguage.FRENCH))
      runCurrent()

      pendingChecks.single().complete(Result.success(null))
      runCurrent()

      assertTrue(feature.state.value.isOpen)
      assertFalse(feature.state.value.isConnecting)
      assertEquals(CredentialValidationError.SAVE_FAILED, feature.state.value.validationError)
      assertEquals(emptyList(), notifications)
      assertEquals(0, preferencesRepository.saveCalls)
      assertEquals(Credentials(baseUrl = "", token = ""), credentialsRepository.stored)
      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
    }

  @Test
  fun `when the account of the stored pair cannot be stored then the form shows an error and a new Save asks no question`() =
    runTest {
      signInAsAliceWithUnsentChanges()
      onlineAccountStore.clear()
      onlineAccountStore.saveFailure = IllegalStateException("disk full")
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.send(SettingsAction.Input.UpdateToken("new-token-a"))

      saveAndNameAliceForBothTokens(feature)

      assertEquals(CredentialValidationError.CONNECTION_FAILED, feature.state.value.validationError)
      assertFalse(feature.state.value.isValidating || feature.state.value.showDiscardQuestion)
      assertEquals(Credentials("https://a.example", "token-a"), credentialsRepository.stored)
      assertNull(onlineAccountStore.stored)
      assertEquals(listOf("unsent"), offlineFirstMemoOperations.getCachedMemos().map { it.content })

      onlineAccountStore.saveFailure = null
      saveAndNameAliceForBothTokens(feature)

      assertFalse(feature.state.value.isOpen || feature.state.value.showDiscardQuestion)
      assertEquals(Credentials("https://a.example", "new-token-a"), credentialsRepository.stored)
      assertEquals(alice, onlineAccountStore.stored)
      assertEquals(listOf("unsent"), offlineFirstMemoOperations.getCachedMemos().map { it.content })
      assertEquals(0, offlineFirstMemoOperations.clearOnlineDataCalls)
    }

  @Test
  fun `when the stored pair cannot be read then the form shows an error and Save tries again`() =
    runTest {
      val feature = launchFeature()
      credentialsRepository.loadFailure = IllegalStateException("keychain locked")
      feature.startCheck("https://test.example")
      runCurrent()
      pendingChecks.single().complete(Result.success(null))
      runCurrent()

      assertEquals(CredentialValidationError.CONNECTION_FAILED, feature.state.value.validationError)
      assertFalse(feature.state.value.isValidating)

      credentialsRepository.loadFailure = null
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()
      pendingChecks.last().complete(Result.success(null))
      runCurrent()

      assertFalse(feature.state.value.isOpen)
      assertEquals(Credentials("https://test.example", "token"), credentialsRepository.stored)
    }

  /** The new token is asked about first, then the stored one. */
  private fun TestScope.saveAndNameAliceForBothTokens(feature: SettingsFeature) {
    feature.send(SettingsAction.SaveAndLogs.Save)
    runCurrent()
    repeat(2) {
      pendingChecks.last().complete(Result.success(alice.user))
      runCurrent()
    }
  }

  private suspend fun signInAsAliceWithUnsentChanges() {
    credentialsRepository.save(Credentials("https://a.example", "token-a"))
    onlineAccountStore.save(alice)
    appModeRepository.saveMode(AppMode.ONLINE)
    offlineFirstMemoOperations.createMemoLocally("unsent")
    offlineFirstMemoOperations.hasUnsentChangesResult = Result.success(true)
  }

  private suspend fun TestScope.askAboutUnsentChangesOfAlice(): SettingsFeature {
    signInAsAliceWithUnsentChanges()
    val feature = launchFeature()
    feature.open(AppMode.ONLINE)
    feature.send(SettingsAction.Input.SelectMode(AppMode.DEMO))
    feature.send(SettingsAction.SaveAndLogs.Save)
    runCurrent()
    feature.open(AppMode.DEMO)
    feature.send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
    feature.send(SettingsAction.Input.UpdateBaseUrl("https://b.example"))
    feature.send(SettingsAction.Input.UpdateToken("token-b"))
    feature.send(SettingsAction.SaveAndLogs.Save)
    runCurrent()
    notifications.clear()

    pendingChecks.single().complete(Result.success(ServerUser("users/bob", createTime = null)))
    runCurrent()

    assertTrue(feature.state.value.showDiscardQuestion)
    assertAliceAndHerChangesAreKept()
    return feature
  }

  private suspend fun assertAliceAndHerChangesAreKept() {
    assertEquals(Credentials("https://a.example", "token-a"), credentialsRepository.stored)
    assertEquals(alice, onlineAccountStore.stored)
    assertEquals(AppMode.DEMO, appModeRepository.storedMode)
    assertEquals(listOf("unsent"), offlineFirstMemoOperations.getCachedMemos().map { it.content })
    assertEquals(0, offlineFirstMemoOperations.clearOnlineDataCalls)
    assertEquals(emptyList(), notifications)
  }

  private fun SettingsFeature.open(appMode: AppMode) =
    send(
      SettingsAction.Dialog.Open(
        baseUrl = "https://a.example",
        token = "token-a",
        appMode = appMode,
        language = AppLanguage.SYSTEM,
        theme = AppTheme.SYSTEM,
        syncDebounceSeconds = 30,
      ),
    )

  private fun TestScope.launchFeature(): SettingsFeature {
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

  private fun SettingsFeature.startCheck(baseUrl: String) {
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

  private fun SettingsFeature.openWithSavedConnection() {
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
    val connectionTester =
      ConnectionTester { baseUrl, _ ->
        checkedBaseUrls += baseUrl
        CompletableDeferred<Result<ServerUser?>>().also { pendingChecks += it }.await()
      }
    val resetApp =
      ResetAppUseCase(
        appModeRepository,
        credentialsRepository,
        preferencesRepository,
        FakeOnboardingStore(),
        offlineFirstMemoOperations,
        onlineAccountStore,
      )
    return SettingsEffectHandler(
      credentialsHandler =
        SettingsCredentialsEffectHandler(
          checkConnection =
            CheckConnectionUseCase(
              connectionTester,
              credentialsRepository,
              LearnOnlineAccountUseCase(connectionTester, credentialsRepository, onlineAccountStore),
            ),
          connectOnline = ConnectOnlineUseCase(credentialsRepository, onlineAccountStore, appModeRepository, offlineFirstMemoOperations),
        ),
      modeHandler =
        SettingsModeEffectHandler(
          switchAppMode = SwitchAppModeUseCase(appModeRepository),
          resetApp = resetApp,
          resetAppWithMemos = ResetAppWithMemosUseCase(resetApp, FakeMemoStorageManager()),
          offlineFirstMemoOperations = offlineFirstMemoOperations,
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
