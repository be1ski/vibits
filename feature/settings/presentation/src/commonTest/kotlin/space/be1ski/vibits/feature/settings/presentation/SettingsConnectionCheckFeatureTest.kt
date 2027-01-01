package space.be1ski.vibits.feature.settings.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.elm.FeatureImpl
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.locale.LocaleProvider
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeFileExporter
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.Kept
import space.be1ski.vibits.feature.journal.domain.ServerCheck
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.journal.domain.test.FakeOfflineData
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ForgetConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SwitchAppModeUseCase
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.settings.domain.usecase.ExportService
import space.be1ski.vibits.feature.settings.domain.usecase.SaveLanguageUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveSyncDebounceUseCase
import space.be1ski.vibits.feature.settings.domain.usecase.SaveThemeUseCase
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsCredentialsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffectHandler
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsExportEffectHandler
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
  private var kept = Kept(account = null, unsent = 0)
  private val journal = FakeJournalRepository().apply { keptResult = { kept } }
  private val pendingChecks = mutableListOf<CompletableDeferred<Checked>>()
  private val checkedBaseUrls = mutableListOf<String>()
  private val notifications = mutableListOf<SettingsEffect.Notification>()
  private val alice = accepted("alice")
  private val bob = accepted("bob")

  private fun accepted(account: String) =
    Checked.Ready(Meta(api = 1, server = "1.0.0", storage = "ok", account = account, memos = "0.30.0"))

  @Test
  fun `when a check succeeds after Cancel then mode and saved connection stay as they were`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      runCurrent()

      pendingChecks.single().complete(alice)
      runCurrent()

      assertEquals(AppMode.DEMO, appModeRepository.storedMode)
      assertEquals(0, appModeRepository.saveCalls)
      assertEquals(Credentials(baseUrl = "", token = ""), credentialsRepository.stored)
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(emptyList(), notifications)
    }

  @Test
  fun `when a check fails after Cancel then no error is kept`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Dialog.Dismiss)
      runCurrent()

      pendingChecks.single().complete(Checked.NoServer)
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

      pendingChecks.first().complete(alice)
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

      pendingChecks.first().complete(Checked.NoServer)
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
      pendingChecks.first().complete(alice)
      runCurrent()

      pendingChecks.last().complete(alice)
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

      pendingChecks.single().complete(alice)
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

      pendingChecks.single().complete(alice)
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(emptyList(), journal.calls)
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

      pendingChecks.first().complete(alice)
      runCurrent()

      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, appModeRepository.saveCalls)
      assertTrue(feature.state.value.isOpen)
      assertTrue(feature.state.value.isValidating)

      pendingChecks.last().complete(alice)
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

      pendingChecks.single().complete(alice)
      runCurrent()

      assertEquals(Credentials(baseUrl = "https://test.example", token = "token"), credentialsRepository.stored)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertFalse(feature.state.value.isOpen)
      val connected = SettingsEffect.Notification.OnlineConnected(Credentials("https://test.example", "token"), accountChanged = false)
      assertTrue(connected in notifications)
    }

  @Test
  fun `when a reset is confirmed during a check then its success saves nothing`() =
    runTest {
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Reset.RequestReset)
      runCurrent()
      feature.send(SettingsAction.Reset.ConfirmReset(everything = false))
      runCurrent()

      pendingChecks.single().complete(alice)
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
      pendingChecks.forEach { it.complete(Checked.NoServer) }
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
  fun `when the person goes to another account after Demo then dropping the copy connects it`() =
    runTest {
      listOf(0, 2).forEach { unsent ->
        val feature = askAboutTheCopyOfAlice(unsent)

        feature.send(SettingsAction.Connection.ConfirmDiscard)
        runCurrent()

        assertEquals(Credentials("https://b.example", "token-b"), credentialsRepository.stored)
        assertEquals(listOf("dropCopy"), journal.calls)
        assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
        assertFalse(feature.state.value.isOpen)
        val connected = SettingsEffect.Notification.OnlineConnected(Credentials("https://b.example", "token-b"), accountChanged = true)
        assertEquals(connected, notifications.last())
      }
    }

  @Test
  fun `when the person keeps the copy then nothing is switched and Save asks again`() =
    runTest {
      val feature = askAboutTheCopyOfAlice(unsent = 2)

      feature.send(SettingsAction.Connection.CancelDiscard)
      runCurrent()

      assertAliceIsKept()
      assertTrue(feature.state.value.isOpen)
      assertNull(feature.state.value.unsentToDrop)

      saveAndAnswer(feature, bob)

      assertEquals(2, feature.state.value.unsentToDrop)
      assertAliceIsKept()
    }

  @Test
  fun `when the same account gets a new key then the unsent changes stay without a question`() =
    runTest {
      signInAsAlice(unsent = 2)
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.send(SettingsAction.Input.UpdateToken("new-token-a"))

      saveAndAnswer(feature, alice)

      assertEquals(Credentials("https://a.example", "new-token-a"), credentialsRepository.stored)
      assertEquals(listOf("endPass"), journal.calls)
      assertFalse(feature.state.value.isOpen)
      val connected = SettingsEffect.Notification.OnlineConnected(Credentials("https://a.example", "new-token-a"), accountChanged = false)
      assertEquals(connected, notifications.last())
    }

  @Test
  fun `when the unchanged pair leads to other data then Save asks about the copy until it is dropped`() =
    runTest {
      listOf(0, 2).forEach { unsent ->
        signInAsAlice(unsent)
        val feature = launchFeature()
        feature.open(AppMode.ONLINE, isOtherData = true)

        saveAndAnswer(feature, bob)
        assertEquals(unsent, feature.state.value.unsentToDrop)
        feature.send(SettingsAction.Connection.CancelDiscard)
        runCurrent()
        assertTrue(feature.state.value.isOpen)
        assertEquals(emptyList(), journal.calls)

        saveAndAnswer(feature, bob)
        journal.isWritten = false
        feature.send(SettingsAction.Connection.ConfirmDiscard)
        runCurrent()
        assertEquals(CredentialValidationError.SaveFailed, feature.state.value.validationError)
        assertTrue(feature.state.value.isOpen)

        journal.isWritten = true
        saveAndAnswer(feature, bob)
        assertEquals(unsent, feature.state.value.unsentToDrop)
        feature.send(SettingsAction.Connection.ConfirmDiscard)
        runCurrent()

        assertFalse(feature.state.value.isOpen)
        assertEquals(listOf("dropCopy", "dropCopy"), journal.calls)
      }
    }

  @Test
  fun `when the connect step failed behind the new pair then the old one is not taken for the stored one`() =
    runTest {
      signInAsAlice(unsent = 0)
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.type(Credentials("https://b.example", "token-b"))
      journal.isWritten = false
      saveAndAnswer(feature, bob)
      feature.send(SettingsAction.Connection.ConfirmDiscard)
      runCurrent()
      assertEquals(Credentials("https://b.example", "token-b"), credentialsRepository.stored)

      feature.type(Credentials("https://a.example", "token-a"))
      saveAndAnswer(feature, alice)

      assertEquals(Credentials("https://a.example", "token-a"), credentialsRepository.stored)
      assertFalse(feature.state.value.isOpen)
    }

  @Test
  fun `when the copy was not dropped then settings opened again still ask about it until the connection succeeds`() =
    runTest {
      signInAsAlice(unsent = 3)
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.type(Credentials("https://b.example", "token-b"))
      journal.isWritten = false
      saveAndAnswer(feature, bob)
      feature.send(SettingsAction.Connection.ConfirmDiscard)
      runCurrent()
      assertEquals(CredentialValidationError.SaveFailed, feature.state.value.validationError)

      feature.send(SettingsAction.Dialog.Dismiss)
      feature.open(AppMode.ONLINE, pair = Credentials("https://b.example", "token-b"))
      saveAndAnswer(feature, bob)
      assertEquals(3, feature.state.value.unsentToDrop)

      journal.isWritten = true
      feature.send(SettingsAction.Connection.ConfirmDiscard)
      runCurrent()
      assertFalse(feature.state.value.isOpen)

      feature.open(AppMode.ONLINE, pair = Credentials("https://b.example", "token-b"))
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()
      assertEquals(2, checkedBaseUrls.size)
      assertFalse(feature.state.value.isOpen)
    }

  @Test
  fun `when the copy was not dropped and the old pair was not stored after that then settings opened again still ask`() =
    runTest {
      signInAsAlice(unsent = 3)
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.type(Credentials("https://b.example", "token-b"))
      journal.isWritten = false
      saveAndAnswer(feature, bob)
      feature.send(SettingsAction.Connection.ConfirmDiscard)
      runCurrent()
      credentialsRepository.saveFailure = IllegalStateException("disk full")
      feature.type(Credentials("https://a.example", "token-a"))
      saveAndAnswer(feature, alice)
      assertEquals(CredentialValidationError.SaveFailed, feature.state.value.validationError)
      assertEquals(Credentials("https://b.example", "token-b"), credentialsRepository.stored)

      credentialsRepository.saveFailure = null
      feature.send(SettingsAction.Dialog.Dismiss)
      feature.open(AppMode.ONLINE, pair = credentialsRepository.stored)
      saveAndAnswer(feature, bob)

      assertEquals(3, feature.state.value.unsentToDrop)
    }

  @Test
  fun `when a new key was not stored then settings opened again with the old one save a theme without the server`() =
    runTest {
      signInAsAlice(unsent = 0)
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.type(Credentials("https://a.example", "token-new"))
      credentialsRepository.saveFailure = IllegalStateException("disk full")
      saveAndAnswer(feature, alice)
      assertEquals(CredentialValidationError.SaveFailed, feature.state.value.validationError)

      feature.send(SettingsAction.Dialog.Dismiss)
      feature.open(AppMode.ONLINE)
      feature.send(SettingsAction.Input.SelectTheme(AppTheme.DARK))
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()

      assertEquals(1, checkedBaseUrls.size)
      assertEquals(AppTheme.DARK, preferencesRepository.stored.theme)
      assertFalse(feature.state.value.isOpen)
    }

  @Test
  fun `when the server does not take the pair then the form says why and nothing is stored`() =
    runTest {
      mapOf(
        Checked.NoServer to CredentialValidationError.NoServer,
        Checked.UnknownKey to CredentialValidationError.UnknownKey,
        Checked.StorageDown("busy") to CredentialValidationError.StorageDown("busy"),
        Checked.HttpsRequired to CredentialValidationError.HttpsRequired,
      ).forEach { (answer, error) ->
        val feature = launchFeature()
        feature.startCheck("https://test.example")
        runCurrent()

        pendingChecks.last().complete(answer)
        runCurrent()

        assertEquals(error, feature.state.value.validationError)
        assertTrue(feature.state.value.isOpen)
        assertNothingIsStored()
      }
    }

  @Test
  fun `when the queue does not read then the form says so and nothing is stored`() =
    runTest {
      journal.keptResult = { error("The queue does not read") }
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      runCurrent()

      pendingChecks.single().complete(alice)
      runCurrent()

      assertEquals(CredentialValidationError.Unreadable, feature.state.value.validationError)
      assertTrue(feature.state.value.isOpen)
      assertNothingIsStored()
    }

  @Test
  fun `when the queue does not read for a new pair then the old one is still the stored one and a theme is saved with it`() =
    runTest {
      signInAsAlice(unsent = 0)
      journal.keptResult = { error("The queue does not read") }
      val feature = launchFeature()
      feature.open(AppMode.ONLINE)
      feature.type(Credentials("https://b.example", "token-b"))
      saveAndAnswer(feature, bob)
      assertEquals(CredentialValidationError.Unreadable, feature.state.value.validationError)

      feature.type(Credentials("https://a.example", "token-a"))
      feature.send(SettingsAction.Input.SelectTheme(AppTheme.DARK))
      feature.send(SettingsAction.SaveAndLogs.Save)
      runCurrent()

      assertEquals(listOf("https://b.example"), checkedBaseUrls)
      assertEquals(AppTheme.DARK, preferencesRepository.stored.theme)
      assertFalse(feature.state.value.isOpen)
    }

  @Test
  fun `when a reset is asked for then the queue is counted in every mode and the warning goes only when nothing waits for sure`() =
    runTest {
      val counts = mapOf<() -> Int, Boolean>({ 0 } to false, { 2 } to true, { error("The queue does not read") } to true)
      listOf(AppMode.ONLINE, AppMode.OFFLINE, AppMode.DEMO).forEach { mode ->
        counts.forEach { (count, isWarned) ->
          var counted = 0
          journal.keptResult = {
            counted++
            Kept(account = "alice", unsent = count())
          }
          val feature = launchFeature()
          feature.open(mode)
          feature.send(SettingsAction.Reset.RequestReset)
          runCurrent()

          assertEquals(1, counted, mode.name)
          assertEquals(isWarned, feature.state.value.hasUnsentChanges, mode.name)
          assertTrue(feature.state.value.showResetConfirmation)
        }
      }
    }

  @Test
  fun `when the mode cannot be stored then the form shows it and nothing is announced and Save connects later`() =
    runTest {
      appModeRepository.saveFailure = IllegalStateException("disk full")
      val feature = launchFeature()
      feature.startCheck("https://test.example")
      feature.send(SettingsAction.Input.SelectTheme(AppTheme.DARK))
      feature.send(SettingsAction.Input.SelectLanguage(AppLanguage.FRENCH))
      runCurrent()

      pendingChecks.single().complete(alice)
      runCurrent()

      assertTrue(feature.state.value.isOpen)
      assertFalse(feature.state.value.isConnecting)
      assertEquals(CredentialValidationError.SaveFailed, feature.state.value.validationError)
      assertEquals(emptyList(), notifications)
      assertEquals(0, preferencesRepository.saveCalls)
      assertEquals(AppMode.DEMO, appModeRepository.storedMode)

      appModeRepository.saveFailure = null
      saveAndAnswer(feature, alice)

      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertFalse(feature.state.value.isOpen)
    }

  private fun TestScope.saveAndAnswer(
    feature: SettingsFeature,
    answer: Checked,
  ) {
    feature.send(SettingsAction.SaveAndLogs.Save)
    runCurrent()
    pendingChecks.last().complete(answer)
    runCurrent()
  }

  private fun SettingsFeature.type(pair: Credentials) {
    send(SettingsAction.Input.UpdateBaseUrl(pair.baseUrl))
    send(SettingsAction.Input.UpdateToken(pair.token))
  }

  private fun signInAsAlice(unsent: Int) {
    credentialsRepository.save(Credentials("https://a.example", "token-a"))
    appModeRepository.saveMode(AppMode.ONLINE)
    kept = Kept(account = "alice", unsent = unsent)
    journal.calls.clear()
  }

  private fun TestScope.askAboutTheCopyOfAlice(unsent: Int): SettingsFeature {
    signInAsAlice(unsent)
    val feature = launchFeature()
    feature.open(AppMode.ONLINE)
    feature.send(SettingsAction.Input.SelectMode(AppMode.DEMO))
    feature.send(SettingsAction.SaveAndLogs.Save)
    runCurrent()
    feature.open(AppMode.DEMO)
    feature.send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
    feature.type(Credentials("https://b.example", "token-b"))
    notifications.clear()

    saveAndAnswer(feature, bob)

    assertEquals(unsent, feature.state.value.unsentToDrop)
    assertAliceIsKept()
    return feature
  }

  private fun assertAliceIsKept() {
    assertEquals(Credentials("https://a.example", "token-a"), credentialsRepository.stored)
    assertEquals(AppMode.DEMO, appModeRepository.storedMode)
    assertEquals(emptyList(), journal.calls)
    assertEquals(emptyList(), notifications)
  }

  private fun assertNothingIsStored() {
    assertEquals(0, credentialsRepository.saveCount)
    assertEquals(0, appModeRepository.saveCalls)
    assertEquals(emptyList(), journal.calls)
    assertEquals(emptyList(), notifications)
  }

  private fun SettingsFeature.open(
    appMode: AppMode,
    isOtherData: Boolean = false,
    pair: Credentials = Credentials("https://a.example", "token-a"),
  ) = send(
    SettingsAction.Dialog.Open(
      baseUrl = pair.baseUrl,
      token = pair.token,
      appMode = appMode,
      language = AppLanguage.SYSTEM,
      theme = AppTheme.SYSTEM,
      syncDebounceSeconds = 30,
      meta = null,
      isOtherData = isOtherData,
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
        meta = null,
        isOtherData = false,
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
        meta = null,
        isOtherData = false,
      ),
    )
  }

  private fun effectHandler(): SettingsEffectHandler {
    val serverCheck =
      ServerCheck { address, _ ->
        checkedBaseUrls += address
        CompletableDeferred<Checked>().also { pendingChecks += it }.await()
      }
    return SettingsEffectHandler(
      credentialsHandler =
        SettingsCredentialsEffectHandler(
          checkServer = CheckServerUseCase(serverCheck),
          connectServer = ConnectServerUseCase(journal, credentialsRepository, appModeRepository),
        ),
      modeHandler =
        SettingsModeEffectHandler(
          switchAppMode = SwitchAppModeUseCase(appModeRepository),
          resetApp =
            ResetAppUseCase(
              appModeRepository = appModeRepository,
              offlineData = FakeOfflineData(),
              forgetConnection = ForgetConnectionUseCase(FakeOfflineFirstMemoOperations(), credentialsRepository, FakeOnlineAccountStore()),
              preferencesRepository = preferencesRepository,
              onboardingStore = FakeOnboardingStore(),
            ),
          countUnsent = { journal.kept().unsent },
        ),
      preferencesHandler =
        SettingsPreferencesEffectHandler(
          saveLanguage = SaveLanguageUseCase(preferencesRepository, LocaleProvider()),
          saveTheme = SaveThemeUseCase(preferencesRepository),
          saveSyncDebounce = SaveSyncDebounceUseCase(preferencesRepository),
        ),
      exportHandler = SettingsExportEffectHandler(ExportService(FakeFileExporter(), FakeOfflineData(), FakeClock())),
    )
  }
}
