package space.be1ski.vibits.feature.settings.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.repository.CountUnsent
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.mode.domain.usecase.ForgetConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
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
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), account = "account-bob")

  @Test
  fun `when a pair is checked then the server is asked about it and its answer goes on`() =
    runTest {
      val storageDown = CredentialValidationError.StorageDown("busy")
      mapOf(
        CheckResult.Ready(checked) to SettingsAction.Validation.ValidationSucceeded(validationId = 7, checked = checked),
        CheckResult.Failed(storageDown) to SettingsAction.Validation.ValidationFailed(validationId = 7, error = storageDown),
      ).forEach { (result, action) ->
        val asked = mutableListOf<Credentials>()
        val handler = createHandler(checkServer = { pair -> result.also { asked += pair } })

        val actions =
          handler(SettingsEffect.Command.ValidateCredentials("https://b.example", "token-b", validationId = 7)).toList()

        assertEquals(listOf<SettingsAction>(action), actions)
        assertEquals(listOf(Credentials("https://b.example", "token-b")), asked)
      }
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
  fun `when the app connects then the answer of the connect step goes on`() =
    runTest {
      mapOf(
        ConnectResult.Connected(accountChanged = true) to SettingsAction.Connection.Connected(accountChanged = true),
        ConnectResult.Connected(accountChanged = false) to SettingsAction.Connection.Connected(accountChanged = false),
        ConnectResult.OtherData(unsent = 3) to SettingsAction.Connection.OtherDataFound(unsent = 3),
        ConnectResult.Unreadable to SettingsAction.Connection.Failed(CredentialValidationError.Unreadable),
        ConnectResult.Failed to SettingsAction.Connection.Failed(CredentialValidationError.SaveFailed),
      ).forEach { (result, action) ->
        listOf(false, true).forEach { dropCopy ->
          val calls = mutableListOf<Pair<CheckedCredentials, Boolean>>()
          val handler = createHandler(connectServer = { pair, agreed -> result.also { calls += pair to agreed } })

          val actions = handler(SettingsEffect.Command.Connect(checked, dropCopy)).toList()

          assertEquals(listOf<SettingsAction>(action), actions)
          assertEquals(listOf(checked to dropCopy), calls)
        }
      }
    }

  @Test
  fun `when unsent changes are counted then only none at all is no reason to warn`() =
    runTest {
      val counts = mapOf<() -> Int, Boolean>({ 0 } to false, { 2 } to true, { error("The queue does not read") } to true)
      counts.forEach { (count, hasUnsentChanges) ->
        val handler = createHandler(countUnsent = { count() })

        val actions = handler(SettingsEffect.Command.CheckUnsentChanges(checkId = 7)).toList()

        assertEquals(listOf<SettingsAction>(SettingsAction.Reset.UnsentChangesChecked(checkId = 7, hasUnsentChanges)), actions)
      }
    }

  @Test
  fun `when the app is reset then the offline data goes only with everything`() =
    runTest {
      listOf(false to 0, true to 1).forEach { (everything, clearedMemos) ->
        val modes = FakeAppModeRepository(initial = AppMode.ONLINE)
        val memos = FakeMemoStorageManager()
        val handler = createHandler(appModeRepository = modes, memoStorageManager = memos)

        val actions = handler(SettingsEffect.Command.ResetApp(everything)).toList()

        assertEquals(listOf<SettingsAction>(SettingsAction.Reset.ResetCompleted), actions)
        assertEquals(AppMode.NOT_SELECTED, modes.storedMode)
        assertEquals(clearedMemos, memos.clearAllCalls)
      }
    }

  @Test
  fun `when the mode cannot be taken away then the reset failed and the mode stays`() =
    runTest {
      val modes = FakeAppModeRepository(initial = AppMode.ONLINE).apply { forgetFailure = IllegalStateException("disk full") }

      val actions = createHandler(appModeRepository = modes)(SettingsEffect.Command.ResetApp(everything = true)).toList()

      assertEquals(listOf<SettingsAction>(SettingsAction.Reset.ResetFailed), actions)
      assertEquals(AppMode.ONLINE, modes.storedMode)
    }

  @Test
  fun `when a later step fails then the reset is incomplete and the mode is gone`() =
    runTest {
      val modes = FakeAppModeRepository(initial = AppMode.ONLINE)
      val memos = FakeMemoStorageManager().apply { clearAllFailure = IllegalStateException("disk full") }

      val actions =
        createHandler(appModeRepository = modes, memoStorageManager = memos)(SettingsEffect.Command.ResetApp(everything = true)).toList()

      assertEquals(listOf<SettingsAction>(SettingsAction.Reset.ResetIncomplete), actions)
      assertEquals(AppMode.NOT_SELECTED, modes.storedMode)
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
    appModeRepository: FakeAppModeRepository = FakeAppModeRepository(),
    preferencesRepository: FakePreferencesRepository = FakePreferencesRepository(),
    memoStorageManager: FakeMemoStorageManager = FakeMemoStorageManager(),
    checkServer: CheckServer = CheckServer { error("Nobody asks the server") },
    connectServer: ConnectServer = ConnectServer { _, _ -> error("Nobody connects") },
    countUnsent: CountUnsent = CountUnsent { error("Nobody counts") },
  ): SettingsEffectHandler =
    SettingsEffectHandler(
      credentialsHandler = SettingsCredentialsEffectHandler(checkServer, connectServer),
      modeHandler =
        SettingsModeEffectHandler(
          switchAppMode = SwitchAppModeUseCase(appModeRepository),
          resetApp =
            ResetAppUseCase(
              appModeRepository = appModeRepository,
              memoStorageManager = memoStorageManager,
              forgetConnection =
                ForgetConnectionUseCase(
                  FakeOfflineFirstMemoOperations(),
                  FakeCredentialsRepository(),
                  FakeOnlineAccountStore(),
                ),
              preferencesRepository = preferencesRepository,
              onboardingStore = FakeOnboardingStore(),
            ),
          countUnsent = countUnsent,
        ),
      preferencesHandler =
        SettingsPreferencesEffectHandler(
          saveLanguage = SaveLanguageUseCase(preferencesRepository, LocaleProvider()),
          saveTheme = SaveThemeUseCase(preferencesRepository),
          saveSyncDebounce = SaveSyncDebounceUseCase(preferencesRepository),
        ),
    )
}
