package space.be1ski.vibits.feature.settings.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.locale.AppLanguage
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.settings.domain.model.AppTheme
import space.be1ski.vibits.feature.settings.domain.model.ExportResult
import space.be1ski.vibits.feature.settings.presentation.action.SettingsAction
import space.be1ski.vibits.feature.settings.presentation.effect.SettingsEffect
import space.be1ski.vibits.feature.settings.presentation.reducer.settingsReducer
import space.be1ski.vibits.feature.settings.presentation.state.SettingsState
import kotlin.test.Test
import kotlin.test.assertEquals

class SettingsReducerTest {
  private val openSettings =
    SettingsAction.Dialog.Open(
      baseUrl = "https://api.com",
      token = "secret",
      appMode = AppMode.ONLINE,
      language = AppLanguage.SYSTEM,
      theme = AppTheme.SYSTEM,
      syncDebounceSeconds = 45,
      meta = null,
      isOtherData = false,
    )
  private val resetConfirmation = SettingsState(isOpen = true, showResetConfirmation = true, hasUnsentChanges = false)
  private val runningReset = resetConfirmation.copy(isResetting = true)
  private val confirmations = listOf(false, true).map(SettingsAction.Reset::ConfirmReset)
  private val checkSucceeded =
    SettingsAction.Validation.ValidationSucceeded(
      validationId = 1,
      checked = CheckedCredentials(Credentials("https://api.com", "token123"), account = "account-a"),
    )

  @Test
  fun `when Open then opens dialog with provided values`() =
    settingsReducer.test(SettingsState(resetFailed = true)) {
      send(openSettings)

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
  fun `when Open fills credentials in then the fields are told to take them and typing does not`() =
    settingsReducer.test(SettingsState(editToken = "typed", credentialsFillId = 1)) {
      send(openSettings)
      assertState { credentialsFillId == 2 }

      send(SettingsAction.Input.UpdateBaseUrl("https://typed.com"))
      send(SettingsAction.Input.UpdateToken("typed"))
      assertState { credentialsFillId == 2 }
    }

  @Test
  fun `when something is exported then the result shows until it is hidden or the next export begins`() =
    settingsReducer.test(SettingsState(isOpen = true)) {
      send(SettingsAction.Export.ExportLogs)
      assertCommands(SettingsEffect.Command.ExportLogs(1))
      send(SettingsAction.Export.Exported(1, ExportResult.Failure))
      assertState { exportResult == ExportResult.Failure }
      assertNoEffects()

      send(SettingsAction.Export.ExportData)
      assertState { exportResult == null }
      assertCommands(SettingsEffect.Command.ExportData(2))
      send(SettingsAction.Export.Exported(2, ExportResult.Failure))
      assertState { exportResult == ExportResult.Failure }
      assertNoEffects()

      send(SettingsAction.Export.HideResult(1))
      assertState { exportResult == ExportResult.Failure }
      send(SettingsAction.Export.HideResult(2))
      assertState { exportResult == null }
      assertNoEffects()
    }

  @Test
  fun `when settings open again then the result of an old export does not show`() =
    settingsReducer.test(SettingsState(exportResult = ExportResult.Failure)) {
      send(openSettings)

      assertState { isOpen && exportResult == null }
    }

  @Test
  fun `when an export answers late then it takes the place of no newer one and shows in no settings opened after it`() =
    settingsReducer.test(SettingsState(isOpen = true)) {
      send(SettingsAction.Export.ExportData)
      send(SettingsAction.Dialog.Dismiss)
      send(openSettings)
      send(SettingsAction.Export.Exported(1, ExportResult.Failure))
      assertState { exportResult == null }

      send(SettingsAction.Export.ExportLogs)
      val logs = ExportResult.Success("logs.txt")
      send(SettingsAction.Export.Exported(3, logs))
      send(SettingsAction.Export.Exported(1, ExportResult.Failure))
      assertState { exportResult == logs }
    }

  @Test
  fun `when the connect step runs then the log can be exported`() =
    settingsReducer.test(SettingsState(isOpen = true, isConnecting = true)) {
      send(SettingsAction.Export.ExportLogs)
      assertCommands(SettingsEffect.Command.ExportLogs(1))

      send(SettingsAction.Export.Exported(1, ExportResult.Failure))
      assertState { isConnecting && exportResult == ExportResult.Failure }
    }

  @Test
  fun `when Open is sent while settings are open then nothing changes`() {
    val open =
      SettingsState(
        isOpen = true,
        openedMode = AppMode.OFFLINE,
        openedCredentials = Credentials("https://saved.com", "saved"),
        editBaseUrl = "https://typed.com",
        editToken = "typed",
        credentialsFillId = 3,
        appMode = AppMode.DEMO,
        selectedLanguage = AppLanguage.RUSSIAN,
        selectedTheme = AppTheme.DARK,
        selectedSyncDebounceSeconds = 20,
        isValidating = true,
        showLogsDialog = true,
      )
    settingsReducer.test(open) {
      send(openSettings)

      assertState(open)
      assertNoEffects()
    }
  }

  @Test
  fun `when Dismiss then closes dialog`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        showLogsDialog = true,
        validationError = CredentialValidationError.NoServer,
      ),
    ) {
      send(SettingsAction.Dialog.Dismiss)

      assertState { !isOpen && !showLogsDialog && validationError == null }
      assertNoEffects()
    }

  @Test
  fun `when UpdateBaseUrl then updates baseUrl and clears error`() =
    settingsReducer.test(
      SettingsState(
        editToken = "token123",
        validationError = CredentialValidationError.FillAllFields,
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
        validationError = CredentialValidationError.FillAllFields,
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
        validationError = CredentialValidationError.FillAllFields,
      ),
    ) {
      send(SettingsAction.Input.SelectMode(AppMode.OFFLINE))

      assertState { appMode == AppMode.OFFLINE && validationError == null }
      assertNoEffects()
    }

  @Test
  fun `when SelectMode during a check then the check ends and its answer changes nothing`() =
    listOf(
      SettingsAction.Validation.ValidationSucceeded(
        validationId = 1,
        checked = CheckedCredentials(Credentials("https://api.com", "secret"), account = "account-a"),
      ),
      SettingsAction.Validation.ValidationFailed(validationId = 1, error = CredentialValidationError.NoServer),
    ).forEach { answer ->
      settingsReducer.test(SettingsState(isOpen = true, appMode = AppMode.ONLINE, isValidating = true, validationId = 1)) {
        send(SettingsAction.Input.SelectMode(AppMode.OFFLINE))

        assertState { appMode == AppMode.OFFLINE && !isValidating }
        assertNoEffects()
        val withoutCheck = state

        send(answer)

        assertState(withoutCheck)
        assertNoEffects()
      }
    }

  @Test
  fun `when SelectLanguage then changes nothing but the language`() =
    settingsReducer.test(SettingsState()) {
      send(SettingsAction.Input.SelectLanguage(AppLanguage.ENGLISH))

      assertState(SettingsState(selectedLanguage = AppLanguage.ENGLISH))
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
  fun `when ValidationFailed then stops validating and shows error`() =
    settingsReducer.test(
      SettingsState(
        isValidating = true,
        validationId = 3,
      ),
    ) {
      send(SettingsAction.Validation.ValidationFailed(validationId = 3, error = CredentialValidationError.NoServer))

      assertState { !isValidating && validationError == CredentialValidationError.NoServer }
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
  fun `when RequestReset then opens the confirmation at once and starts a new check for unsent changes`() =
    settingsReducer.test(SettingsState(isOpen = true, hasUnsentChanges = true, resetCheckId = 4)) {
      send(SettingsAction.Reset.RequestReset)

      assertState { showResetConfirmation && hasUnsentChanges == null && resetCheckId == 5 }
      assertCommands(SettingsEffect.Command.CheckUnsentChanges(checkId = 5))
    }

  @Test
  fun `when unsent changes are found then the open confirmation shows it`() =
    settingsReducer.test(SettingsState(isOpen = true, showResetConfirmation = true, resetCheckId = 5)) {
      send(SettingsAction.Reset.UnsentChangesChecked(checkId = 5, hasUnsentChanges = true))

      assertState { showResetConfirmation && hasUnsentChanges == true }
      assertNoEffects()
    }

  @Test
  fun `when no unsent changes are found then the open confirmation shows it`() =
    settingsReducer.test(SettingsState(isOpen = true, showResetConfirmation = true, resetCheckId = 5)) {
      send(SettingsAction.Reset.UnsentChangesChecked(checkId = 5, hasUnsentChanges = false))

      assertState { showResetConfirmation && hasUnsentChanges == false }
      assertNoEffects()
    }

  @Test
  fun `when the unsent changes check answers after CancelReset then the confirmation stays closed`() =
    settingsReducer.test(SettingsState(isOpen = true)) {
      send(SettingsAction.Reset.RequestReset)
      send(SettingsAction.Reset.CancelReset)
      send(SettingsAction.Reset.UnsentChangesChecked(checkId = 1, hasUnsentChanges = true))

      assertState { !showResetConfirmation && !canConfirmReset }
    }

  @Test
  fun `when a cancelled check answers after a new request then only the answer to the new one counts`() =
    settingsReducer.test(SettingsState(isOpen = true)) {
      send(SettingsAction.Reset.RequestReset)
      send(SettingsAction.Reset.CancelReset)
      send(SettingsAction.Reset.RequestReset)

      send(SettingsAction.Reset.UnsentChangesChecked(checkId = 1, hasUnsentChanges = false))
      assertState { hasUnsentChanges == null && !canConfirmReset }

      send(SettingsAction.Reset.UnsentChangesChecked(checkId = 2, hasUnsentChanges = true))
      assertState { hasUnsentChanges == true && canConfirmReset }
    }

  @Test
  fun `when settings were opened again between two requests then the answer to the first one is still ignored`() =
    settingsReducer.test(SettingsState(isOpen = true)) {
      send(SettingsAction.Reset.RequestReset)
      send(SettingsAction.Dialog.Dismiss)
      send(openSettings)
      send(SettingsAction.Reset.RequestReset)

      send(SettingsAction.Reset.UnsentChangesChecked(checkId = 1, hasUnsentChanges = false))

      assertState { hasUnsentChanges == null && !canConfirmReset }
    }

  @Test
  fun `when a reset is confirmed then it starts behind its confirmation and stops a connection check`() =
    listOf(false, true).forEach { everything ->
      settingsReducer.test(resetConfirmation.copy(resetFailed = true, isValidating = true)) {
        send(SettingsAction.Reset.ConfirmReset(everything))

        assertState { showResetConfirmation && isResetting && !resetFailed && !isValidating }
        assertCommands(SettingsEffect.Command.ResetApp(everything))
      }
    }

  @Test
  fun `when a reset is confirmed before the unsent changes check answers then it is ignored`() =
    confirmations.forEach { confirmation ->
      val checking = resetConfirmation.copy(hasUnsentChanges = null)
      settingsReducer.test(checking) {
        send(confirmation)

        assertState(checking)
        assertNoEffects()
      }
    }

  @Test
  fun `when a reset is confirmed while another one runs then it is ignored`() =
    confirmations.forEach { confirmation ->
      settingsReducer.test(runningReset) {
        send(confirmation)

        assertState(runningReset)
        assertNoEffects()
      }
    }

  @Test
  fun `when CancelReset then hides reset confirmation`() =
    settingsReducer.test(resetConfirmation) {
      send(SettingsAction.Reset.CancelReset)

      assertState { !showResetConfirmation }
      assertNoEffects()
    }

  @Test
  fun `when the user tries to leave during a reset then settings and the confirmation stay`() =
    listOf(
      SettingsAction.Reset.CancelReset,
      SettingsAction.Dialog.Dismiss,
      openSettings,
    ).forEach { action ->
      settingsReducer.test(runningReset) {
        send(action)

        assertState(runningReset)
        assertNoEffects()
      }
    }

  @Test
  fun `when the reset took the mode away then settings close and it is announced whether something is left`() =
    mapOf(
      SettingsAction.Reset.ResetCompleted to SettingsEffect.Notification.ResetCompleted,
      SettingsAction.Reset.ResetIncomplete to SettingsEffect.Notification.ResetIncomplete,
    ).forEach { (result, notification) ->
      settingsReducer.test(runningReset) {
        send(result)

        assertState { !isOpen && !showResetConfirmation && !isResetting }
        assertNotifications(notification)
      }
    }

  @Test
  fun `when ResetFailed then closes the confirmation and shows the failure in open settings`() =
    settingsReducer.test(runningReset) {
      send(SettingsAction.Reset.ResetFailed)

      assertState { isOpen && !showResetConfirmation && !isResetting && resetFailed }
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
  fun `when Save in Offline or Demo mode then saves everything but the edited credentials and closes dialog`() =
    listOf(AppMode.OFFLINE, AppMode.DEMO).forEach { mode ->
      settingsReducer.test(SettingsState()) {
        send(openSettings)
        send(SettingsAction.Input.UpdateToken("half-edi"))
        send(SettingsAction.Input.SelectMode(mode))
        send(SettingsAction.Input.SelectLanguage(AppLanguage.RUSSIAN))
        send(SettingsAction.Input.SelectTheme(AppTheme.LIGHT))
        send(SettingsAction.Input.SelectSyncDebounce(20))
        send(SettingsAction.SaveAndLogs.Save)

        assertState { !isOpen }
        assertCommands(
          SettingsEffect.Command.SwitchMode(mode),
          SettingsEffect.Command.SaveLanguage(AppLanguage.RUSSIAN),
          SettingsEffect.Command.SaveTheme(AppTheme.LIGHT),
          SettingsEffect.Command.SaveSyncDebounce(20),
        )
        assertNotifications(
          SettingsEffect.Notification.LanguageChanged(AppLanguage.RUSSIAN),
          SettingsEffect.Notification.ThemeChanged(AppTheme.LIGHT),
        )
      }
    }

  @Test
  fun `when Save in Online mode with unchanged credentials then saves the other settings without a check`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings)
      send(SettingsAction.Input.SelectLanguage(AppLanguage.RUSSIAN))
      send(SettingsAction.Input.SelectTheme(AppTheme.DARK))
      send(SettingsAction.Input.SelectSyncDebounce(20))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { !isOpen && !isValidating }
      assertCommands(
        SettingsEffect.Command.SaveLanguage(AppLanguage.RUSSIAN),
        SettingsEffect.Command.SaveTheme(AppTheme.DARK),
        SettingsEffect.Command.SaveSyncDebounce(20),
      )
      assertNotifications(
        SettingsEffect.Notification.LanguageChanged(AppLanguage.RUSSIAN),
        SettingsEffect.Notification.ThemeChanged(AppTheme.DARK),
      )
    }

  @Test
  fun `when credentials differ only in the spaces around them then Save in Online mode starts no check`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings.copy(baseUrl = " https://api.com", token = " secret"))
      send(SettingsAction.Input.UpdateBaseUrl("https://api.com "))
      send(SettingsAction.Input.UpdateToken("secret "))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { !isOpen && !isValidating }
      assertCommands(
        SettingsEffect.Command.SaveLanguage(AppLanguage.SYSTEM),
        SettingsEffect.Command.SaveTheme(AppTheme.SYSTEM),
        SettingsEffect.Command.SaveSyncDebounce(45),
      )
    }

  @Test
  fun `when the token changed then Save in Online mode only starts a check`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings)
      send(SettingsAction.Input.UpdateToken("other"))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && isValidating }
      assertCommands(SettingsEffect.Command.ValidateCredentials("https://api.com", "other", validationId = 1))
      assertNoNotifications()
    }

  @Test
  fun `when the address changed then Save in Online mode only starts a check`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings)
      send(SettingsAction.Input.UpdateBaseUrl("https://other.com"))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && isValidating }
      assertCommands(SettingsEffect.Command.ValidateCredentials("https://other.com", "secret", validationId = 1))
      assertNoNotifications()
    }

  @Test
  fun `when Online is chosen in settings opened in another mode then Save checks even unchanged credentials`() =
    listOf(AppMode.OFFLINE, AppMode.DEMO).forEach { openedMode ->
      settingsReducer.test(SettingsState()) {
        send(openSettings.copy(appMode = openedMode))
        send(SettingsAction.Input.SelectMode(AppMode.ONLINE))
        send(SettingsAction.SaveAndLogs.Save)

        assertState { isOpen && isValidating }
        assertCommands(SettingsEffect.Command.ValidateCredentials("https://api.com", "secret", validationId = 1))
        assertNoNotifications()
      }
    }

  @Test
  fun `when settings were opened in Online mode without credentials then Save still asks for them`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings.copy(baseUrl = "", token = ""))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && validationError == CredentialValidationError.FillAllFields }
      assertNoEffects()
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

      assertState { isOpen && validationError == CredentialValidationError.FillAllFields }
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
  fun `when a check succeeds while the reset confirmation is open then the confirmation closes and the settings stay`() =
    settingsReducer.test(
      SettingsState(isOpen = true, appMode = AppMode.ONLINE, editBaseUrl = "https://api.com", editToken = "token123"),
    ) {
      send(SettingsAction.SaveAndLogs.Save)
      send(SettingsAction.Reset.RequestReset)
      assertState { isOpen && isValidating && showResetConfirmation }

      send(checkSucceeded)

      assertState { isOpen && !showResetConfirmation }
    }

  @Test
  fun `when ValidationSucceeded for another check then it is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, isValidating = true, validationId = 2)) {
      send(checkSucceeded)

      assertState(SettingsState(isOpen = true, isValidating = true, validationId = 2))
      assertNoEffects()
    }

  @Test
  fun `when ValidationSucceeded after Dismiss then it is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, isValidating = true, validationId = 1)) {
      send(SettingsAction.Dialog.Dismiss)
      val dismissedState = state

      send(checkSucceeded)

      assertState(dismissedState)
      assertNoEffects()
    }

  @Test
  fun `when ValidationFailed after Dismiss then it is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, isValidating = true, validationId = 1)) {
      send(SettingsAction.Dialog.Dismiss)
      val dismissedState = state

      send(SettingsAction.Validation.ValidationFailed(validationId = 1, error = CredentialValidationError.NoServer))

      assertState(dismissedState)
      assertNoEffects()
    }

  @Test
  fun `when UpdateBaseUrl during a check then its success is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, appMode = AppMode.ONLINE, isValidating = true, validationId = 1)) {
      send(SettingsAction.Input.UpdateBaseUrl("https://other.example"))

      assertState { !isValidating }

      send(checkSucceeded)

      assertState { isOpen && appMode == AppMode.ONLINE }
      assertNoEffects()
    }

  @Test
  fun `when UpdateToken during a check then its failure is ignored`() =
    settingsReducer.test(SettingsState(isOpen = true, appMode = AppMode.ONLINE, isValidating = true, validationId = 1)) {
      send(SettingsAction.Input.UpdateToken("other-token"))

      assertState { !isValidating }

      send(SettingsAction.Validation.ValidationFailed(validationId = 1, error = CredentialValidationError.NoServer))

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

      assertState { !isValidating && validationError == CredentialValidationError.FillAllFields }

      send(checkSucceeded)

      assertState { isOpen }
      assertNoEffects()
    }

  @Test
  fun `when Save with spaces around the credentials then the trimmed pair is checked`() =
    settingsReducer.test(
      SettingsState(
        isOpen = true,
        appMode = AppMode.ONLINE,
        editBaseUrl = "  https://api.com  ",
        editToken = " token123 ",
      ),
    ) {
      send(SettingsAction.SaveAndLogs.Save)

      assertCommands(SettingsEffect.Command.ValidateCredentials("https://api.com", "token123", validationId = 1))
    }
}
