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
  private val openSettings =
    SettingsAction.Dialog.Open(
      baseUrl = "https://api.com",
      token = "secret",
      appMode = AppMode.ONLINE,
      language = AppLanguage.SYSTEM,
      theme = AppTheme.SYSTEM,
      syncDebounceSeconds = 45,
    )
  private val resetConfirmation = SettingsState(isOpen = true, showResetConfirmation = true, hasUnsentChanges = false)
  private val runningReset = resetConfirmation.copy(isResetting = true)
  private val confirmations = listOf(SettingsAction.Reset.ConfirmReset, SettingsAction.Reset.ConfirmResetWithMemos)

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
        languageChanged = true,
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
  fun `when ConfirmReset then keeps the confirmation, stops a connection check and emits ResetApp`() =
    settingsReducer.test(resetConfirmation.copy(resetFailed = true, isValidating = true)) {
      send(SettingsAction.Reset.ConfirmReset)

      assertState { showResetConfirmation && isResetting && !resetFailed && !isValidating }
      assertCommands(SettingsEffect.Command.ResetApp)
    }

  @Test
  fun `when ConfirmResetWithMemos then keeps the confirmation, stops a connection check and emits ResetAppWithMemos`() =
    settingsReducer.test(resetConfirmation.copy(resetFailed = true, isValidating = true)) {
      send(SettingsAction.Reset.ConfirmResetWithMemos)

      assertState { showResetConfirmation && isResetting && !resetFailed && !isValidating }
      assertCommands(SettingsEffect.Command.ResetAppWithMemos)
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
      SettingsAction.Dialog.Close,
      openSettings,
    ).forEach { action ->
      settingsReducer.test(runningReset) {
        send(action)

        assertState(runningReset)
        assertNoEffects()
      }
    }

  @Test
  fun `when ResetCompleted then closes the confirmation and settings and emits NotifyResetCompleted`() =
    settingsReducer.test(runningReset) {
      send(SettingsAction.Reset.ResetCompleted)

      assertState { !isOpen && !showResetConfirmation && !isResetting }
      assertNotifications(SettingsEffect.Notification.ResetCompleted)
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
      assertCommands(SettingsEffect.Command.ValidateCredentials("https://api.com", "other", AppMode.ONLINE, validationId = 1))
      assertNoNotifications()
    }

  @Test
  fun `when the address changed then Save in Online mode only starts a check`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings)
      send(SettingsAction.Input.UpdateBaseUrl("https://other.com"))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && isValidating }
      assertCommands(SettingsEffect.Command.ValidateCredentials("https://other.com", "secret", AppMode.ONLINE, validationId = 1))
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
        assertCommands(SettingsEffect.Command.ValidateCredentials("https://api.com", "secret", AppMode.ONLINE, validationId = 1))
        assertNoNotifications()
      }
    }

  @Test
  fun `when settings were opened in Online mode without credentials then Save still asks for them`() =
    settingsReducer.test(SettingsState()) {
      send(openSettings.copy(baseUrl = "", token = ""))
      send(SettingsAction.SaveAndLogs.Save)

      assertState { isOpen && validationError == CredentialValidationError.FILL_ALL_FIELDS }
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
  fun `when a check succeeds while the reset confirmation is open then the confirmation closes with the settings`() =
    settingsReducer.test(
      SettingsState(isOpen = true, appMode = AppMode.ONLINE, editBaseUrl = "https://api.com", editToken = "token123"),
    ) {
      send(SettingsAction.SaveAndLogs.Save)
      send(SettingsAction.Reset.RequestReset)
      assertState { isOpen && isValidating && showResetConfirmation }

      send(SettingsAction.Validation.ValidationSucceeded(validationId = 1))

      assertState { !isOpen && !showResetConfirmation }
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
