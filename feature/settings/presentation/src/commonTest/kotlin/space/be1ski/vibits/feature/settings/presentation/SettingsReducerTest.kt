package space.be1ski.vibits.feature.settings.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsReducerTest {
  @Test
  fun `when Open then opens dialog with provided values`() =
    settingsReducer.test(SettingsState(resetFailed = true)) {
      send(
        SettingsAction.Dialog.Open(
          baseUrl = "https://api.com",
          token = "secret",
          appMode = AppMode.ONLINE,
          language = AppLanguage.SYSTEM,
          theme = AppTheme.SYSTEM,
          syncDebounceSeconds = 45,
        ),
      )

      assertState {
        isOpen &&
          editBaseUrl == "https://api.com" &&
          editToken == "secret" &&
          appMode == AppMode.ONLINE &&
          selectedSyncDebounceSeconds == 45 &&
          !isValidating &&
          validationError == null &&
          !showResetConfirmation &&
          !showLogsDialog &&
          !resetFailed
      }
      assertNoEffects()
    }

  @Test
  fun `when Close then closes dialog and emits NotifyDialogClosed`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        showLogsDialog = true,
        validationError = CredentialValidationError.CONNECTION_FAILED,
      ),
    ) {
      send(SettingsAction.Dialog.Close)

      assertState { !isOpen && !showLogsDialog && validationError == null }
      assertNotifications(SettingsEffect.Notification.DialogClosed)
    }

  @Test
  fun `when Dismiss then closes dialog and emits NotifyDialogClosed`() =
    settingsReducer.test(SettingsState(isOpen = true)) {
      send(SettingsAction.Dialog.Dismiss)

      assertState { !isOpen }
      assertNotifications(SettingsEffect.Notification.DialogClosed)
    }

  @Test
  fun `when UpdateBaseUrl then updates baseUrl and clears error`() =
    settingsReducer.test(
      SettingsState(
        editToken = "token123",
        validationError = CredentialValidationError.FILL_ALL_FIELDS,
      ),
    ) {
      send(SettingsAction.Input.UpdateBaseUrl("https://new.api.com"))

      assertState { editBaseUrl == "https://new.api.com" && validationError == null }
      assertNoEffects()
    }

  @Test
  fun `when UpdateToken then updates token and clears error`() =
    settingsReducer.test(
      SettingsState(
        editBaseUrl = "https://api.com",
        validationError = CredentialValidationError.FILL_ALL_FIELDS,
      ),
    ) {
      send(SettingsAction.Input.UpdateToken("new-token"))

      assertState { editToken == "new-token" && validationError == null }
      assertNoEffects()
    }

  @Test
  fun `when SelectMode then updates mode without immediate effect`() =
    settingsReducer.test(
      SettingsState(
        appMode = AppMode.ONLINE,
        validationError = CredentialValidationError.FILL_ALL_FIELDS,
      ),
    ) {
      send(SettingsAction.Input.SelectMode(AppMode.OFFLINE))

      assertState { appMode == AppMode.OFFLINE && validationError == null }
      assertNoEffects()
    }

  @Test
  fun `when SelectLanguage then updates language and marks changed`() =
    settingsReducer.test(SettingsState()) {
      send(SettingsAction.Input.SelectLanguage(AppLanguage.ENGLISH))

      assertState { selectedLanguage == AppLanguage.ENGLISH && languageChanged }
      assertNoEffects()
    }

  @Test
  fun `when SelectTheme then updates theme`() =
    settingsReducer.test(SettingsState()) {
      send(SettingsAction.Input.SelectTheme(AppTheme.DARK))

      assertState { selectedTheme == AppTheme.DARK }
      assertNoEffects()
    }

  @Test
  fun `when SelectSyncDebounce then updates sync debounce seconds`() =
    settingsReducer.test(SettingsState()) {
      send(SettingsAction.Input.SelectSyncDebounce(60))

      assertState { selectedSyncDebounceSeconds == 60 }
      assertNoEffects()
    }

  @Test
  fun `when ValidationSucceeded then saves all settings with the checked pair and closes dialog`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        isValidating = true,
        validationId = 3,
        checkedCredentials = Credentials(baseUrl = "https://checked.com", token = "checked-token"),
        editBaseUrl = "https://api.com",
        editToken = "token123",
        selectedLanguage = AppLanguage.ENGLISH,
        selectedTheme = AppTheme.DARK,
        selectedSyncDebounceSeconds = 45,
      ),
    ) {
      send(SettingsAction.Validation.ValidationSucceeded(validationId = 3))

      assertState { !isValidating && !isOpen && appMode == AppMode.ONLINE }
      assertCommandCount(5)
      assertHasCommand<SettingsEffect.Command.SaveCredentials> { it.baseUrl == "https://checked.com" && it.token == "checked-token" }
      assertHasCommand<SettingsEffect.Command.SwitchMode>()
      assertHasCommand<SettingsEffect.Command.SaveLanguage>()
      assertHasCommand<SettingsEffect.Command.SaveTheme>()
      assertHasCommand<SettingsEffect.Command.SaveSyncDebounce> { it.seconds == 45 }
      assertHasNotification<SettingsEffect.Notification.LanguageChanged>()
      assertHasNotification<SettingsEffect.Notification.ThemeChanged>()
      assertHasNotification<SettingsEffect.Notification.CredentialsSaved> {
        it.baseUrl == "https://checked.com" && it.token == "checked-token"
      }
    }

  @Test
  fun `when ValidationFailed then stops validating and shows error`() =
    settingsReducer.test(
      SettingsState(
        isValidating = true,
        validationId = 3,
      ),
    ) {
      send(SettingsAction.Validation.ValidationFailed(validationId = 3, error = CredentialValidationError.CONNECTION_FAILED))

      assertState { !isValidating && validationError == CredentialValidationError.CONNECTION_FAILED }
      assertNoEffects()
    }

  @Test
  fun `when ModeSwitched then emits NotifyModeChanged`() =
    settingsReducer.test(SettingsState(appMode = AppMode.OFFLINE)) {
      send(SettingsAction.Input.ModeSwitched)

      val effect = assertHasNotification<SettingsEffect.Notification.ModeChanged>()
      assertEquals(AppMode.OFFLINE, effect.newMode)
    }

  @Test
  fun `when RequestReset then shows reset confirmation`() =
    settingsReducer.test(SettingsState()) {
      send(SettingsAction.Reset.RequestReset)

      assertState { showResetConfirmation }
      assertNoEffects()
    }

  @Test
  fun `when ConfirmReset then hides confirmation, clears a previous failure and emits ResetApp`() =
    settingsReducer.test(SettingsState(showResetConfirmation = true, resetFailed = true)) {
      send(SettingsAction.Reset.ConfirmReset)

      assertState { !showResetConfirmation && isResetting && !resetFailed }
      assertCommands(SettingsEffect.Command.ResetApp)
    }

  @Test
  fun `when ConfirmResetWithMemos then hides confirmation, clears a previous failure and emits ResetAppWithMemos`() =
    settingsReducer.test(SettingsState(showResetConfirmation = true, resetFailed = true)) {
      send(SettingsAction.Reset.ConfirmResetWithMemos)

      assertState { !showResetConfirmation && isResetting && !resetFailed }
      assertCommands(SettingsEffect.Command.ResetAppWithMemos)
    }

  @Test
  fun `when CancelReset then hides reset confirmation`() =
    settingsReducer.test(SettingsState(showResetConfirmation = true)) {
      send(SettingsAction.Reset.CancelReset)

      assertState { !showResetConfirmation }
      assertNoEffects()
    }

  @Test
  fun `when ResetCompleted then closes dialog and emits NotifyResetCompleted`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        isResetting = true,
      ),
    ) {
      send(SettingsAction.Reset.ResetCompleted)

      assertState { !isOpen && !isResetting }
      assertNotifications(SettingsEffect.Notification.ResetCompleted)
    }

  @Test
  fun `when ResetFailed then keeps dialog open and shows the failure`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        isResetting = true,
      ),
    ) {
      send(SettingsAction.Reset.ResetFailed)

      assertState { isOpen && !isResetting && resetFailed }
      assertNoEffects()
    }

  @Test
  fun `when OpenLogs then shows logs dialog`() =
    settingsReducer.test(SettingsState()) {
      send(SettingsAction.SaveAndLogs.OpenLogs)

      assertState { showLogsDialog }
      assertNoEffects()
    }

  @Test
  fun `when CloseLogs then hides logs dialog`() =
    settingsReducer.test(SettingsState(showLogsDialog = true)) {
      send(SettingsAction.SaveAndLogs.CloseLogs)

      assertState { !showLogsDialog }
      assertNoEffects()
    }

  @Test
  fun `when Save in Offline mode then saves all settings and closes dialog`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.OFFLINE,
        selectedLanguage = AppLanguage.RUSSIAN,
        selectedTheme = AppTheme.LIGHT,
        selectedSyncDebounceSeconds = 60,
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)

      assertState { !isOpen }
      assertCommandCount(5)
      assertHasCommand<SettingsEffect.Command.SaveCredentials>()
      assertHasCommand<SettingsEffect.Command.SwitchMode>()
      assertHasCommand<SettingsEffect.Command.SaveLanguage>()
      assertHasCommand<SettingsEffect.Command.SaveTheme>()
      assertHasCommand<SettingsEffect.Command.SaveSyncDebounce> { it.seconds == 60 }
    }

  @Test
  fun `when Save in Online mode with empty credentials then shows error`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.ONLINE,
        editBaseUrl = "",
        editToken = "",
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && validationError == CredentialValidationError.FILL_ALL_FIELDS }
      assertNoEffects()
    }

  @Test
  fun `when Save in Online mode with credentials then starts validation`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.ONLINE,
        editBaseUrl = "https://api.com",
        editToken = "token123",
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && isValidating && validationError == null && validationId == 1 }

      val effect = assertHasCommand<SettingsEffect.Command.ValidateCredentials>()
      assertEquals("https://api.com", effect.baseUrl)
      assertEquals("token123", effect.token)
      assertEquals(1, effect.validationId)
    }

  @Test
  fun `when Save starts another check then it gets a new validation id`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.ONLINE,
        editBaseUrl = "https://api.com",
        editToken = "token123",
        validationId = 1,
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)

      assertState { validationId == 2 }
      assertHasCommand<SettingsEffect.Command.ValidateCredentials> { it.validationId == 2 }
    }

  @Test
  fun `when ValidationSucceeded for another check then it is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, isValidating = true, validationId = 2)) {
      send(SettingsAction.Validation.ValidationSucceeded(validationId = 1))

      assertState(SettingsState(isOpen = true, isValidating = true, validationId = 2))
      assertNoEffects()
    }

  @Test
  fun `when ValidationSucceeded after Dismiss then it is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, isValidating = true, validationId = 1)) {
      send(SettingsAction.Dialog.Dismiss)
      val dismissedState = state

      send(SettingsAction.Validation.ValidationSucceeded(validationId = 1))

      assertState(dismissedState)
      assertNoEffects()
    }

  @Test
  fun `when ValidationFailed after Dismiss then it is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, isValidating = true, validationId = 1)) {
      send(SettingsAction.Dialog.Dismiss)
      val dismissedState = state

      send(SettingsAction.Validation.ValidationFailed(validationId = 1, error = CredentialValidationError.CONNECTION_FAILED))

      assertState(dismissedState)
      assertNoEffects()
    }

  @Test
  fun `when UpdateBaseUrl during a check then its success is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, appMode = AppMode.ONLINE, isValidating = true, validationId = 1)) {
      send(SettingsAction.Input.UpdateBaseUrl("https://other.example"))

      assertState { !isValidating }

      send(SettingsAction.Validation.ValidationSucceeded(validationId = 1))

      assertState { isOpen && appMode == AppMode.ONLINE }
      assertNoEffects()
    }

  @Test
  fun `when UpdateToken during a check then its failure is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, appMode = AppMode.ONLINE, isValidating = true, validationId = 1)) {
      send(SettingsAction.Input.UpdateToken("other-token"))

      assertState { !isValidating }

      send(SettingsAction.Validation.ValidationFailed(validationId = 1, error = CredentialValidationError.CONNECTION_FAILED))

      assertState { validationError == null }
      assertNoEffects()
    }

  @Test
  fun `when Save with an empty field during a check then its success is ignored`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.ONLINE,
        editBaseUrl = "",
        editToken = "token123",
        isValidating = true,
        validationId = 1,
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)

      assertState { !isValidating && validationError == CredentialValidationError.FILL_ALL_FIELDS }

      send(SettingsAction.Validation.ValidationSucceeded(validationId = 1))

      assertState { isOpen }
      assertNoEffects()
    }

  @Test
  fun `when a check succeeds then the trimmed checked pair is saved`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.ONLINE,
        editBaseUrl = "  https://api.com  ",
        editToken = " token123 ",
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)
      send(SettingsAction.Validation.ValidationSucceeded(validationId = 1))

      assertHasCommand<SettingsEffect.Command.SaveCredentials> { it.baseUrl == "https://api.com" && it.token == "token123" }
      assertHasNotification<SettingsEffect.Notification.CredentialsSaved> { it.baseUrl == "https://api.com" && it.token == "token123" }
    }
}
