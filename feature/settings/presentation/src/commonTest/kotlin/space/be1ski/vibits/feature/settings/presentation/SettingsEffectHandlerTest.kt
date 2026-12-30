package space.be1ski.vibits.feature.settings.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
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
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class SettingsEffectHandlerTest {
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), ServerUser("users/bob", createTime = null))

  @Test
  fun `when ValidateCredentials succeeds then emits ValidationSucceeded`() =
    runTest {
      val handler = createHandler(connectionResult = Result.success(ServerUser("users/alice", createTime = null)))

      val actions =
        handler(
          SettingsEffect.Command.ValidateCredentials(
            baseUrl = "https://test.com",
            token = "token",
            targetMode = AppMode.ONLINE,
            validationId = 7,
          ),
        ).toList()

      val expected =
        SettingsAction.Validation.ValidationSucceeded(
          validationId = 7,
          checked = CheckedCredentials(Credentials("https://test.com", "token"), ServerUser("users/alice", createTime = null)),
        )
      assertEquals(listOf(expected), actions)
    }

  @Test
  fun `when ValidateCredentials fails then emits ValidationFailed`() =
    runTest {
      val handler = createHandler(connectionResult = Result.failure(Exception("Connection failed")))

      val actions =
        handler(
          SettingsEffect.Command.ValidateCredentials(
            baseUrl = "https://test.com",
            token = "token",
            targetMode = AppMode.ONLINE,
            validationId = 7,
          ),
        ).toList()

      assertEquals(
        listOf(SettingsAction.Validation.ValidationFailed(validationId = 7, error = CredentialValidationError.CONNECTION_FAILED)),
        actions,
      )
    }

  @Test
  fun `when SwitchMode to different mode then saves and emits ModeSwitched`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(initial = AppMode.ONLINE)
      val handler = createHandler(appModeRepository = appModeRepo)

      val actions = handler(SettingsEffect.Command.SwitchMode(mode = AppMode.OFFLINE)).toList()

      assertEquals(listOf(SettingsAction.Input.ModeSwitched), actions)
      assertEquals(AppMode.OFFLINE, appModeRepo.storedMode)
    }

  @Test
  fun `when SwitchMode to same mode then does not emit ModeSwitched`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(initial = AppMode.ONLINE)
      val handler = createHandler(appModeRepository = appModeRepo)

      val actions = handler(SettingsEffect.Command.SwitchMode(mode = AppMode.ONLINE)).toList()

      assertTrue(actions.isEmpty())
    }

  @Test
  fun `when Connect succeeds then stores the pair and the mode and emits Connected`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val appModeRepo = FakeAppModeRepository(initial = AppMode.DEMO)
      val handler = createHandler(appModeRepository = appModeRepo, credentialsRepository = credentialsRepo)

      val actions = handler(SettingsEffect.Command.Connect(checked, discardUnsent = false)).toList()

      assertEquals(listOf(SettingsAction.Connection.Connected(accountChanged = true)), actions)
      assertEquals(checked.credentials, credentialsRepo.stored)
      assertEquals(AppMode.ONLINE, appModeRepo.storedMode)
    }

  @Test
  fun `when Connect finds unsent changes of another account then emits UnsentChangesFound unless they may be discarded`() =
    runTest {
      val offlineFirstMemoOperations = FakeOfflineFirstMemoOperations().apply { hasUnsentChangesResult = Result.success(true) }
      val handler = createHandler(offlineFirstMemoOperations = offlineFirstMemoOperations)

      val refused = handler(SettingsEffect.Command.Connect(checked, discardUnsent = false)).toList()
      val allowed = handler(SettingsEffect.Command.Connect(checked, discardUnsent = true)).toList()

      assertEquals(listOf(SettingsAction.Connection.UnsentChangesFound), refused)
      assertEquals(listOf(SettingsAction.Connection.Connected(accountChanged = true)), allowed)
    }

  @Test
  fun `when Connect fails then emits Failed`() =
    runTest {
      val offlineFirstMemoOperations =
        FakeOfflineFirstMemoOperations().apply { clearOnlineDataFailure = IllegalStateException("database locked") }
      val handler = createHandler(offlineFirstMemoOperations = offlineFirstMemoOperations)

      val actions = handler(SettingsEffect.Command.Connect(checked, discardUnsent = false)).toList()

      assertEquals(listOf(SettingsAction.Connection.Failed), actions)
    }

  @Test
  fun `when CheckUnsentChanges finds unsent changes then reports unsent changes`() =
    runTest {
      val offlineFirstMemoOperations = FakeOfflineFirstMemoOperations().apply { hasUnsentChangesResult = Result.success(true) }
      val handler = createHandler(offlineFirstMemoOperations = offlineFirstMemoOperations)

      val actions = handler(SettingsEffect.Command.CheckUnsentChanges(checkId = 7)).toList()

      assertEquals(listOf(SettingsAction.Reset.UnsentChangesChecked(checkId = 7, hasUnsentChanges = true)), actions)
    }

  @Test
  fun `when CheckUnsentChanges finds none then reports no unsent changes`() =
    runTest {
      val handler = createHandler()

      val actions = handler(SettingsEffect.Command.CheckUnsentChanges(checkId = 7)).toList()

      assertEquals(listOf(SettingsAction.Reset.UnsentChangesChecked(checkId = 7, hasUnsentChanges = false)), actions)
    }

  @Test
  fun `when CheckUnsentChanges fails then reports unsent changes`() =
    runTest {
      val offlineFirstMemoOperations =
        FakeOfflineFirstMemoOperations().apply { hasUnsentChangesResult = Result.failure(IllegalStateException("database locked")) }
      val handler = createHandler(offlineFirstMemoOperations = offlineFirstMemoOperations)

      val actions = handler(SettingsEffect.Command.CheckUnsentChanges(checkId = 7)).toList()

      assertEquals(listOf(SettingsAction.Reset.UnsentChangesChecked(checkId = 7, hasUnsentChanges = true)), actions)
    }

  @Test
  fun `when ResetApp then resets and emits ResetCompleted`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(initial = AppMode.ONLINE)
      val handler = createHandler(appModeRepository = appModeRepo)

      val actions = handler(SettingsEffect.Command.ResetApp).toList()

      assertEquals(listOf(SettingsAction.Reset.ResetCompleted), actions)
      assertEquals(AppMode.NOT_SELECTED, appModeRepo.storedMode)
    }

  @Test
  fun `when ResetApp and clearing the online data fails then emits ResetFailed`() =
    runTest {
      val offlineFirstMemoOperations =
        FakeOfflineFirstMemoOperations().apply { clearOnlineDataFailure = IllegalStateException("database locked") }
      val handler = createHandler(offlineFirstMemoOperations = offlineFirstMemoOperations)

      val actions = handler(SettingsEffect.Command.ResetApp).toList()

      assertEquals(listOf(SettingsAction.Reset.ResetFailed), actions)
    }

  @Test
  fun `when ResetAppWithMemos then resets and clears memos and emits ResetCompleted`() =
    runTest {
      val appModeRepo = FakeAppModeRepository(initial = AppMode.ONLINE)
      val memoStorageManager = FakeMemoStorageManager()
      val handler = createHandler(appModeRepository = appModeRepo, memoStorageManager = memoStorageManager)

      val actions = handler(SettingsEffect.Command.ResetAppWithMemos).toList()

      assertEquals(listOf(SettingsAction.Reset.ResetCompleted), actions)
      assertEquals(AppMode.NOT_SELECTED, appModeRepo.storedMode)
      assertEquals(1, memoStorageManager.clearAllCalls)
    }

  @Test
  fun `when ResetAppWithMemos and clearing memos fails then emits ResetFailed`() =
    runTest {
      val memoStorageManager = FakeMemoStorageManager().apply { clearAllFailure = IllegalStateException("disk full") }
      val handler = createHandler(memoStorageManager = memoStorageManager)

      val actions = handler(SettingsEffect.Command.ResetAppWithMemos).toList()

      assertEquals(listOf(SettingsAction.Reset.ResetFailed), actions)
    }

  @Test
  fun `when SaveLanguage then saves language to repository`() =
    runTest {
      val prefsRepo = FakePreferencesRepository()
      val handler = createHandler(preferencesRepository = prefsRepo)

      handler(SettingsEffect.Command.SaveLanguage(language = AppLanguage.ENGLISH)).toList()

      assertEquals(AppLanguage.ENGLISH, prefsRepo.stored.language)
    }

  @Test
  fun `when SaveTheme then saves theme to repository`() =
    runTest {
      val prefsRepo = FakePreferencesRepository()
      val handler = createHandler(preferencesRepository = prefsRepo)

      handler(SettingsEffect.Command.SaveTheme(theme = AppTheme.DARK)).toList()

      assertEquals(AppTheme.DARK, prefsRepo.stored.theme)
    }

  @Test
  fun `when SaveSyncDebounce then saves debounce to repository`() =
    runTest {
      val prefsRepo = FakePreferencesRepository()
      val handler = createHandler(preferencesRepository = prefsRepo)

      handler(SettingsEffect.Command.SaveSyncDebounce(seconds = 60)).toList()

      assertEquals(60.seconds, prefsRepo.stored.memosAutoSyncDebounceDuration)
    }

  private fun createHandler(
    connectionResult: Result<ServerUser?> = Result.success(null),
    appModeRepository: FakeAppModeRepository = FakeAppModeRepository(),
    credentialsRepository: FakeCredentialsRepository = FakeCredentialsRepository(),
    preferencesRepository: FakePreferencesRepository = FakePreferencesRepository(),
    memoStorageManager: FakeMemoStorageManager = FakeMemoStorageManager(),
    offlineFirstMemoOperations: FakeOfflineFirstMemoOperations = FakeOfflineFirstMemoOperations(),
  ): SettingsEffectHandler {
    val onlineAccountStore = FakeOnlineAccountStore()
    val connectionTester = ConnectionTester { _, _ -> connectionResult }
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
          resetAppWithMemos = ResetAppWithMemosUseCase(resetApp, memoStorageManager),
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
