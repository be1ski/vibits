package space.be1ski.vibits.feature.settings.presentation

import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test

class SettingsConnectionReducerTest {
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), account = "account-bob")
  private val form =
    SettingsState(
      isOpen = true,
      openedMode = AppMode.DEMO,
      editBaseUrl = " https://b.example ",
      editToken = "token-b",
      credentialsFillId = 1,
      appMode = AppMode.ONLINE,
      selectedLanguage = AppLanguage.ENGLISH,
      selectedTheme = AppTheme.DARK,
      selectedSyncDebounceSeconds = 45,
      validationId = 3,
    )
  private val connecting = form.copy(checked = checked, isConnecting = true)
  private val asking = form.copy(checked = checked, unsentToDrop = 3)
  private val discarding = asking.copy(isConnecting = true)

  private val open =
    SettingsAction.Dialog.Open(
      baseUrl = "https://a.example",
      token = "token-a",
      appMode = AppMode.DEMO,
      language = AppLanguage.SYSTEM,
      theme = AppTheme.SYSTEM,
      syncDebounceSeconds = 30,
      meta = null,
      isOtherData = false,
    )

  @Test
  fun `when the current check succeeds then only the connect step starts and the form stays open`() =
    settingsReducer.test(form.copy(isValidating = true, showResetConfirmation = true)) {
      send(SettingsAction.Validation.ValidationSucceeded(validationId = 3, checked = checked))

      assertState(connecting)
      assertCommands(SettingsEffect.Command.Connect(checked, dropCopy = false))
      assertNoNotifications()
    }

  @Test
  fun `when the app is connected then settings close and the preferences are saved and the checked pair is announced`() =
    listOf(true, false).forEach { accountChanged ->
      listOf(connecting, discarding).forEach { running ->
        settingsReducer.test(running.copy(appMode = AppMode.DEMO)) {
          send(SettingsAction.Connection.Connected(accountChanged))

          assertState(form.copy(isOpen = false))
          assertCommands(
            SettingsEffect.Command.SaveLanguage(AppLanguage.ENGLISH),
            SettingsEffect.Command.SaveTheme(AppTheme.DARK),
            SettingsEffect.Command.SaveSyncDebounce(45),
          )
          assertNotifications(
            SettingsEffect.Notification.LanguageChanged(AppLanguage.ENGLISH),
            SettingsEffect.Notification.ThemeChanged(AppTheme.DARK),
            SettingsEffect.Notification.OnlineConnected(checked.credentials, accountChanged),
          )
        }
      }
    }

  @Test
  fun `when Save is pressed again after the app is connected then no second check starts`() =
    settingsReducer.test(form) {
      send(SettingsAction.SaveAndLogs.Save)
      send(SettingsAction.Validation.ValidationSucceeded(validationId = 4, checked = checked))
      send(SettingsAction.Connection.Connected(accountChanged = true))
      val closed = state

      send(SettingsAction.SaveAndLogs.Save)

      assertState(closed)
      assertNoEffects()
    }

  @Test
  fun `when other data is found then the question replaces the logs and nothing else changes`() =
    settingsReducer.test(connecting.copy(showLogsDialog = true)) {
      send(SettingsAction.Connection.OtherDataFound(unsent = 3))

      assertState(asking)
      assertNoEffects()
    }

  @Test
  fun `when the fields no longer hold the checked pair then other data opens no question and Save checks the typed text`() =
    mapOf(
      SettingsAction.Input.UpdateBaseUrl("https://c.example") to Credentials("https://c.example", "token-b"),
      SettingsAction.Input.UpdateToken("token-c") to Credentials("https://b.example", "token-c"),
    ).forEach { (edit, typed) ->
      settingsReducer.test(connecting) {
        send(edit)
        send(SettingsAction.Connection.OtherDataFound(unsent = 3))

        assertState { isOpen && !isConnecting && unsentToDrop == null && checked == null }
        assertNoEffects()

        send(SettingsAction.SaveAndLogs.Save)

        assertCommands(SettingsEffect.Command.ValidateCredentials(typed.baseUrl, typed.token, validationId = 4))
      }
    }

  @Test
  fun `when discarding is confirmed twice then one connect step starts and the question stays`() =
    settingsReducer.test(asking) {
      send(SettingsAction.Connection.ConfirmDiscard)

      assertState(discarding)
      assertCommands(SettingsEffect.Command.Connect(checked, dropCopy = true))
      assertNoNotifications()

      send(SettingsAction.Connection.ConfirmDiscard)

      assertState(discarding)
      assertNoEffects()
    }

  @Test
  fun `when discarding is confirmed without a question then nothing happens`() =
    listOf(form, connecting).forEach { state ->
      settingsReducer.test(state) {
        send(SettingsAction.Connection.ConfirmDiscard)

        assertState(state)
        assertNoEffects()
      }
    }

  @Test
  fun `when discarding is cancelled then the question closes and the fields stay as typed`() =
    settingsReducer.test(asking) {
      send(SettingsAction.Connection.CancelDiscard)

      assertState(form)
      assertNoEffects()
    }

  @Test
  fun `when discarding is cancelled while connecting then nothing happens`() =
    listOf(connecting, discarding).forEach { running ->
      settingsReducer.test(running) {
        send(SettingsAction.Connection.CancelDiscard)

        assertState(running)
        assertNoEffects()
      }
    }

  @Test
  fun `when the connect step fails then the form stays open and only a failed write leaves the stored pair unknown`() =
    listOf(connecting, discarding).forEach { running ->
      val opened = running.copy(openedCredentials = Credentials("https://a.example", "token-a"))
      val stillOpen = form.copy(openedCredentials = opened.openedCredentials)
      mapOf(
        CredentialValidationError.Unreadable to stillOpen,
        CredentialValidationError.SaveFailed to form.copy(unfinishedCredentials = setOf(checked.credentials)),
      ).forEach { (error, expected) ->
        settingsReducer.test(opened) {
          send(SettingsAction.Connection.Failed(error))

          assertState(expected.copy(validationError = error))
          assertNoEffects()
        }
      }
    }

  @Test
  fun `when Save is pressed with the unchanged pair then it is checked only if it can lead to other data`() {
    val unchanged = form.copy(openedMode = AppMode.ONLINE, openedCredentials = checked.credentials)

    settingsReducer.test(unchanged) {
      send(SettingsAction.SaveAndLogs.Save)

      assertState { !isOpen && !isValidating }
    }
    listOf(unchanged.copy(isOtherData = true), unchanged.copy(unfinishedCredentials = setOf(checked.credentials))).forEach { doubtful ->
      settingsReducer.test(doubtful) {
        send(SettingsAction.SaveAndLogs.Save)

        assertState { isOpen && isValidating }
        assertCommands(SettingsEffect.Command.ValidateCredentials("https://b.example", "token-b", validationId = 4))
      }
    }
  }

  @Test
  fun `when settings open then they show the last answer of the server and know whether the pair leads to other data`() {
    val meta = Meta(api = 1, server = "1.0.0", storage = "ok", account = "account-1", memos = "0.30.0")
    settingsReducer.test(SettingsState()) {
      send(open.copy(meta = meta, isOtherData = true))
      assertState { this.meta == meta && isOtherData }

      send(SettingsAction.Dialog.Dismiss)
      send(open)
      assertState { this.meta == null && !isOtherData }
    }
  }

  @Test
  fun `when text is typed while connecting then it is only stored`() =
    listOf(connecting, discarding).forEach { running ->
      settingsReducer.test(running) {
        send(SettingsAction.Input.UpdateBaseUrl("https://c.example"))
        assertState(running.copy(editBaseUrl = "https://c.example"))
        assertNoEffects()

        send(SettingsAction.Input.UpdateToken("token-c"))
        assertState(running.copy(editBaseUrl = "https://c.example", editToken = "token-c"))
        assertNoEffects()
      }
    }

  @Test
  fun `when anything but text or a result comes while connecting then nothing changes`() =
    listOf(
      open,
      SettingsAction.Dialog.Dismiss,
      SettingsAction.Input.SelectMode(AppMode.OFFLINE),
      SettingsAction.Input.SelectLanguage(AppLanguage.RUSSIAN),
      SettingsAction.Input.SelectTheme(AppTheme.LIGHT),
      SettingsAction.Input.SelectSyncDebounce(20),
      SettingsAction.Input.ModeSwitched,
      SettingsAction.Validation.ValidationSucceeded(validationId = 3, checked = checked),
      SettingsAction.Validation.ValidationFailed(validationId = 3, error = CredentialValidationError.NoServer),
      SettingsAction.Reset.RequestReset,
      SettingsAction.Reset.UnsentChangesChecked(checkId = 0, hasUnsentChanges = true),
      SettingsAction.Reset.ConfirmReset(everything = false),
      SettingsAction.Reset.ConfirmReset(everything = true),
      SettingsAction.Reset.CancelReset,
      SettingsAction.Reset.ResetCompleted,
      SettingsAction.Reset.ResetIncomplete,
      SettingsAction.Reset.ResetFailed,
      SettingsAction.SaveAndLogs.OpenLogs,
      SettingsAction.SaveAndLogs.CloseLogs,
      SettingsAction.SaveAndLogs.Save,
    ).forEach { action ->
      listOf(connecting, discarding).forEach { running ->
        settingsReducer.test(running) {
          send(action)

          assertState(running)
          assertNoEffects()
        }
      }
    }

  @Test
  fun `when a token is typed while connecting then the next Save checks the text on the screen`() =
    listOf(
      connecting to SettingsAction.Connection.Failed(CredentialValidationError.SaveFailed),
      discarding to SettingsAction.Connection.Failed(CredentialValidationError.SaveFailed),
      connecting to SettingsAction.Connection.OtherDataFound(unsent = 3),
    ).forEach { (running, result) ->
      settingsReducer.test(running) {
        send(SettingsAction.Input.UpdateToken("token-c"))
        send(result)
        send(SettingsAction.Connection.CancelDiscard)
        send(SettingsAction.SaveAndLogs.Save)

        assertCommands(SettingsEffect.Command.ValidateCredentials("https://b.example", "token-c", validationId = 4))
      }
    }

  @Test
  fun `when the user goes on without an answer then the question and its pair are gone`() =
    listOf(
      SettingsAction.Input.UpdateBaseUrl("https://c.example"),
      SettingsAction.Input.UpdateToken("token-c"),
      SettingsAction.Input.SelectMode(AppMode.OFFLINE),
      SettingsAction.Dialog.Dismiss,
      SettingsAction.SaveAndLogs.Save,
      SettingsAction.Reset.RequestReset,
    ).forEach { action -> assertQuestionGone(asking, action) }

  @Test
  fun `when Save needs no new check then the question and its pair are gone too`() =
    listOf(
      asking.copy(appMode = AppMode.OFFLINE),
      asking.copy(openedMode = AppMode.ONLINE, openedCredentials = checked.credentials),
      asking.copy(editToken = ""),
    ).forEach { state -> assertQuestionGone(state, SettingsAction.SaveAndLogs.Save) }

  @Test
  fun `when Open is sent while the question is open then it stays`() =
    settingsReducer.test(asking) {
      send(open)

      assertState(asking)
      assertNoEffects()
    }

  private fun assertQuestionGone(
    state: SettingsState,
    action: SettingsAction,
  ) = settingsReducer.test(state) {
    send(action)
    assertState("$action keeps the question") { unsentToDrop == null && checked == null }
    val withoutQuestion = this.state

    send(SettingsAction.Connection.ConfirmDiscard)

    assertState(withoutQuestion)
    assertNoEffects()
  }
}
