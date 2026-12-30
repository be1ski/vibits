package space.be1ski.vibits.feature.mode.presentation

import space.be1ski.vibits.core.elm.test.test
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Notification
import space.be1ski.vibits.feature.mode.presentation.reducer.modeSelectionReducer
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import kotlin.test.Test

class ModeConnectionReducerTest {
  private val pair = Credentials("https://b.example", "token-b")
  private val checked = CheckedCredentials(pair, ServerUser("users/bob", createTime = null))

  private val typedPair =
    Entry(
      idle = ModeSelectionState(showCredentialsDialog = true, baseUrl = " https://b.example ", token = "token-b", credentialsFillId = 1),
      start = ModeSelectionAction.Validation.Submit,
      check = Command.ValidateCredentials("https://b.example", "token-b"),
      submitted = pair,
    )
  private val quickEntry =
    Entry(
      idle = ModeSelectionState(showQuickOnlineDialog = true, hasStoredCredentials = true, baseUrl = "https://typed.example"),
      start = ModeSelectionAction.QuickOnline.UseStoredCredentials,
      check = Command.UseStoredCredentialsWithValidation,
      submitted = null,
    )
  private val entries = listOf(typedPair, quickEntry)
  private val loadingFromKeychain = typedPair.idle.copy(isValidating = true)

  private val checkResults =
    listOf(
      ModeSelectionAction.Validation.Succeeded(checked),
      ModeSelectionAction.Validation.Failed,
      ModeSelectionAction.Keychain.Loaded(baseUrl = "https://keychain.example", token = "token-k"),
      ModeSelectionAction.Keychain.NotFound,
    )
  private val connectResults =
    listOf(
      ModeSelectionAction.Connection.Connected,
      ModeSelectionAction.Connection.UnsentChangesFound,
      ModeSelectionAction.Connection.Failed,
    )
  private val answers = listOf(ModeSelectionAction.Connection.ConfirmDiscard, ModeSelectionAction.Connection.CancelDiscard)

  private val submitTokenC = Command.ValidateCredentials("https://b.example", "token-c")

  @Test
  fun `when a check starts then its dialog stays open and a second start sends nothing`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(entry.idle.copy(error = CredentialValidationError.SAVE_FAILED)) {
        send(entry.start)

        assertState(entry.validating)
        assertCommands(entry.check)
        assertNoNotifications()

        send(entry.start)

        assertState(entry.validating)
        assertNoEffects()
      }
    }

  @Test
  fun `when the check succeeds then only the connect step starts with exactly the checked pair`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(entry.validating) {
        send(ModeSelectionAction.Validation.Succeeded(checked))

        assertState(entry.connecting)
        assertCommands(Command.Connect(checked, discardUnsent = false))
        assertNoNotifications()
      }
    }

  @Test
  fun `when the pair comes from the keychain then it is connected like a typed one`() =
    modeSelectionReducer.test(ModeSelectionState(showCredentialsDialog = true)) {
      send(ModeSelectionAction.Keychain.Restore)
      send(ModeSelectionAction.Keychain.Loaded(baseUrl = " https://b.example ", token = " token-b "))
      assertNoEffects()

      send(ModeSelectionAction.Validation.Submit)
      assertCommands(Command.ValidateCredentials("https://b.example", "token-b"))

      send(ModeSelectionAction.Validation.Succeeded(checked))
      assertCommands(Command.Connect(checked, discardUnsent = false))
    }

  @Test
  fun `when the app is connected then the dialogs close, the fields are empty and Online is announced once`() =
    entries.forEach { entry ->
      listOf(entry.connecting, entry.discarding).forEach { running ->
        modeSelectionReducer.test(running) {
          send(ModeSelectionAction.Connection.Connected)

          val closed =
            ModeSelectionState(
              hasStoredCredentials = entry.idle.hasStoredCredentials,
              credentialsFillId =
                running.credentialsFillId + 1,
            )
          assertState(closed)
          assertNoCommands()
          assertNotifications(Notification.ModeSelected(AppMode.ONLINE))

          send(ModeSelectionAction.Connection.Connected)

          assertState(closed)
          assertNoEffects()
        }
      }
    }

  @Test
  fun `when the quick entry is pressed again after the app is connected then no second check starts`() =
    modeSelectionReducer.test(quickEntry.idle) {
      send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      send(ModeSelectionAction.Validation.Succeeded(checked))
      send(ModeSelectionAction.Connection.Connected)
      val closed = state

      send(ModeSelectionAction.QuickOnline.UseStoredCredentials)

      assertState(closed)
      assertNoEffects()
    }

  @Test
  fun `when unsent changes are found then the question opens over the dialog and nothing else changes`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(entry.connecting) {
        send(ModeSelectionAction.Connection.UnsentChangesFound)

        assertState(entry.asking)
        assertNoEffects()
      }
    }

  @Test
  fun `when discarding is confirmed twice then one connect step starts and the question stays`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(entry.asking) {
        send(ModeSelectionAction.Connection.ConfirmDiscard)

        assertState(entry.discarding)
        assertCommands(Command.Connect(checked, discardUnsent = true))
        assertNoNotifications()

        send(ModeSelectionAction.Connection.ConfirmDiscard)

        assertState(entry.discarding)
        assertNoEffects()
      }
    }

  @Test
  fun `when discarding is cancelled then the dialog stays as it was before the check`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(entry.asking) {
        send(ModeSelectionAction.Connection.CancelDiscard)

        assertState(entry.idle)
        assertNoEffects()
      }
    }

  @Test
  fun `when the check or the connect step fails then the dialog shows it and the same button tries again`() =
    entries.forEach { entry ->
      listOf(
        Triple(entry.validating, ModeSelectionAction.Validation.Failed, CredentialValidationError.CONNECTION_FAILED),
        Triple(entry.connecting, ModeSelectionAction.Connection.Failed, CredentialValidationError.SAVE_FAILED),
        Triple(entry.discarding, ModeSelectionAction.Connection.Failed, CredentialValidationError.SAVE_FAILED),
      ).forEach { (running, failure, error) ->
        modeSelectionReducer.test(running) {
          send(failure)

          assertState(entry.idle.copy(error = error))
          assertNoEffects()

          send(entry.start)

          assertState(entry.validating)
          assertCommands(entry.check)
        }
      }
    }

  @Test
  fun `when the quick entry is dismissed after an error then the error goes with it`() =
    modeSelectionReducer.test(quickEntry.idle.copy(error = CredentialValidationError.CONNECTION_FAILED)) {
      send(ModeSelectionAction.QuickOnline.Dismiss)

      assertState(quickEntry.idle.copy(showQuickOnlineDialog = false))
      assertNoEffects()
    }

  @Test
  fun `when the user presses anything while something runs then nothing changes`() =
    listOf(
      ModeSelectionAction.Validation.Submit,
      ModeSelectionAction.QuickOnline.UseStoredCredentials,
      ModeSelectionAction.QuickOnline.Dismiss,
      ModeSelectionAction.Dialog.Show,
      ModeSelectionAction.Dialog.Dismiss,
      ModeSelectionAction.Keychain.Restore,
      ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE),
      ModeSelectionAction.Selection.SelectMode(AppMode.DEMO),
      ModeSelectionAction.Connection.ConfirmDiscard,
      ModeSelectionAction.Connection.CancelDiscard,
    ).forEach { action -> allRunning().forEach { running -> assertIgnored(running, action) } }

  @Test
  fun `when text is typed while something runs then it is only stored`() =
    allRunning().forEach { running ->
      modeSelectionReducer.test(running) {
        send(ModeSelectionAction.Input.UpdateBaseUrl("https://c.example"))
        assertState(running.copy(baseUrl = "https://c.example"))
        assertNoEffects()

        send(ModeSelectionAction.Input.UpdateToken("token-c"))
        assertState(running.copy(baseUrl = "https://c.example", token = "token-c"))
        assertNoEffects()
      }
    }

  @Test
  fun `when a result comes that nothing waits for then it is ignored`() =
    entries.forEach { entry ->
      (checkResults + connectResults).forEach { result ->
        assertIgnored(entry.idle, result)
        assertIgnored(entry.asking, result)
      }
      connectResults.forEach { assertIgnored(entry.validating, it) }
      checkResults.forEach { assertIgnored(entry.connecting, it) }
      answers.forEach { assertIgnored(entry.idle, it) }
    }

  @Test
  fun `when the typed pair changes during its check then the answer is dropped and Submit checks the text on the screen`() =
    listOf(
      ModeSelectionAction.Validation.Succeeded(checked),
      ModeSelectionAction.Validation.Failed,
    ).forEach { result ->
      modeSelectionReducer.test(typedPair.idle) {
        send(ModeSelectionAction.Validation.Submit)
        send(ModeSelectionAction.Input.UpdateToken("token-c"))
        send(result)

        assertState(typedPair.idle.copy(token = "token-c"))
        assertNoEffects()

        send(ModeSelectionAction.Validation.Submit)

        assertCommands(submitTokenC)
      }
    }

  @Test
  fun `when the typed address changes during its check then the pair is not connected`() =
    modeSelectionReducer.test(typedPair.validating) {
      send(ModeSelectionAction.Input.UpdateBaseUrl("https://c.example"))
      send(ModeSelectionAction.Validation.Succeeded(checked))

      assertState(typedPair.idle.copy(baseUrl = "https://c.example"))
      assertNoEffects()
    }

  @Test
  fun `when the typed pair changes during the connect step then unsent changes open no question`() =
    modeSelectionReducer.test(typedPair.validating) {
      send(ModeSelectionAction.Validation.Succeeded(checked))
      send(ModeSelectionAction.Input.UpdateToken("token-c"))
      send(ModeSelectionAction.Connection.UnsentChangesFound)

      assertState(typedPair.idle.copy(token = "token-c"))
      assertNoEffects()

      send(ModeSelectionAction.Validation.Submit)

      assertCommands(submitTokenC)
    }

  @Test
  fun `when the typed pair changes during the connect step then its failure is still shown`() =
    modeSelectionReducer.test(typedPair.connecting) {
      send(ModeSelectionAction.Input.UpdateToken("token-c"))
      send(ModeSelectionAction.Connection.Failed)

      assertState(typedPair.idle.copy(token = "token-c", error = CredentialValidationError.SAVE_FAILED))
      assertNoEffects()
    }

  @Test
  fun `when stored credentials are used after a failed check of typed ones then exactly the stored pair is connected`() {
    val stored = CheckedCredentials(Credentials("https://stored.example", "stored"), user = null)
    modeSelectionReducer.test(ModeSelectionState(showQuickOnlineDialog = true, baseUrl = "https://api.com", token = "wrong")) {
      send(ModeSelectionAction.Validation.Submit)
      send(ModeSelectionAction.Validation.Failed)
      send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      send(ModeSelectionAction.Validation.Succeeded(stored))

      assertCommands(Command.Connect(stored, discardUnsent = false))
    }
  }

  @Test
  fun `when the user goes on without an answer then the question and its pair are gone`() =
    entries.forEach { entry ->
      listOf(
        ModeSelectionAction.Input.UpdateBaseUrl("https://c.example"),
        ModeSelectionAction.Input.UpdateToken(""),
        ModeSelectionAction.Dialog.Show,
        ModeSelectionAction.Dialog.Dismiss,
        ModeSelectionAction.QuickOnline.Dismiss,
        ModeSelectionAction.QuickOnline.UseStoredCredentials,
        ModeSelectionAction.Validation.Submit,
        ModeSelectionAction.Keychain.Restore,
        ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE),
      ).forEach { action ->
        modeSelectionReducer.test(entry.asking.copy(showQuickOnlineDialog = true)) {
          send(action)
          assertState("$action keeps the question") { !showDiscardQuestion && checked == null }
          val withoutQuestion = state

          send(ModeSelectionAction.Connection.ConfirmDiscard)

          assertState(withoutQuestion)
          assertNoEffects()
        }
      }
    }

  private fun allRunning() = entries.flatMap { listOf(it.validating, it.connecting, it.discarding) } + loadingFromKeychain

  private fun assertIgnored(
    state: ModeSelectionState,
    action: ModeSelectionAction,
  ) = modeSelectionReducer.test(state) {
    send(action)

    assertState(state)
    assertNoEffects()
  }

  /** One of the two dialogs that lead into Online, in every state of its way there. */
  private inner class Entry(
    val idle: ModeSelectionState,
    val start: ModeSelectionAction,
    val check: Command,
    submitted: Credentials?,
  ) {
    val validating = idle.copy(isValidating = true, submittedCredentials = submitted)
    val connecting = idle.copy(isConnecting = true, submittedCredentials = submitted, checked = checked)
    val asking = connecting.copy(isConnecting = false, showDiscardQuestion = true)
    val discarding = asking.copy(isConnecting = true)
  }
}
