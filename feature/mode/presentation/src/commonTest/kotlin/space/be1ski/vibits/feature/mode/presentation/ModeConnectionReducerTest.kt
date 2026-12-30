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
      idle =
        ModeSelectionState(
          showCredentialsDialog = true,
          baseUrl = " https://b.example ",
          token = "token-b",
          credentialsFillId = 1,
          validationId = 3,
        ),
      open =
        listOf(
          ModeSelectionAction.Dialog.Show,
          ModeSelectionAction.Input.UpdateBaseUrl(" https://b.example "),
          ModeSelectionAction.Input.UpdateToken("token-b"),
        ),
      start = ModeSelectionAction.Validation.Submit,
      check = { validationId -> Command.ValidateCredentials("https://b.example", "token-b", validationId) },
      submitted = pair,
      cancel = ModeSelectionAction.Dialog.Dismiss,
      cancelled = ModeSelectionState(credentialsFillId = 2, validationId = 4),
    )
  private val quickEntry =
    Entry(
      idle = ModeSelectionState(showQuickOnlineDialog = true, baseUrl = "https://typed.example", validationId = 3),
      open = listOf(ModeSelectionAction.QuickOnline.Show),
      start = ModeSelectionAction.QuickOnline.UseStoredCredentials,
      check = { validationId -> Command.UseStoredCredentialsWithValidation(validationId) },
      submitted = null,
      cancel = ModeSelectionAction.QuickOnline.Dismiss,
      cancelled = ModeSelectionState(baseUrl = "https://typed.example", validationId = 4),
    )
  private val entries = listOf(typedPair, quickEntry)

  private val checkResults =
    listOf(
      ModeSelectionAction.Validation.Succeeded(validationId = 4, checked = checked),
      ModeSelectionAction.Validation.Failed(validationId = 4, error = CredentialValidationError.CONNECTION_FAILED),
    )
  private val connectResults =
    listOf(
      ModeSelectionAction.Connection.Connected,
      ModeSelectionAction.Connection.UnsentChangesFound,
      ModeSelectionAction.Connection.Failed,
    )
  private val answers = listOf(ModeSelectionAction.Connection.ConfirmDiscard, ModeSelectionAction.Connection.CancelDiscard)

  private val submitTokenC = Command.ValidateCredentials("https://b.example", "token-c", validationId = 5)

  @Test
  fun `when a check starts then its dialog stays open and a second start sends nothing`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(entry.idle.copy(error = CredentialValidationError.SAVE_FAILED)) {
        send(entry.start)

        assertState(entry.validating)
        assertCommands(entry.check(4))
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
        send(ModeSelectionAction.Validation.Succeeded(validationId = 4, checked = checked))

        assertState(entry.connecting)
        assertCommands(Command.Connect(checked, discardUnsent = false))
        assertNoNotifications()
      }
    }

  @Test
  fun `when the app is connected then the dialogs close and the fields are empty and Online is announced once`() =
    entries.forEach { entry ->
      listOf(entry.connecting, entry.discarding).forEach { running ->
        modeSelectionReducer.test(running) {
          send(ModeSelectionAction.Connection.Connected)

          val closed = ModeSelectionState(credentialsFillId = running.credentialsFillId + 1, validationId = 4)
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
      send(ModeSelectionAction.Validation.Succeeded(validationId = 4, checked = checked))
      send(ModeSelectionAction.Connection.Connected)
      val closed = state

      send(ModeSelectionAction.QuickOnline.UseStoredCredentials)

      assertState(closed)
      assertNoEffects()
    }

  @Test
  fun `when neither Offline nor then the connection can be stored then the dialog has the error and no card has it`() =
    entries.forEach { entry ->
      modeSelectionReducer.test(ModeSelectionState()) {
        send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
        send(ModeSelectionAction.Selection.SaveFailed(AppMode.OFFLINE))
        entry.open.forEach(::send)
        send(entry.start)
        send(ModeSelectionAction.Validation.Succeeded(validationId = 1, checked = checked))
        assertCommands(Command.Connect(checked, discardUnsent = false))

        send(ModeSelectionAction.Connection.Failed)

        assertState { error == CredentialValidationError.SAVE_FAILED && unsavedMode == null }
        assertState { showCredentialsDialog || showQuickOnlineDialog }
      }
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

        assertState(entry.idleAgain)
        assertNoEffects()
      }
    }

  @Test
  fun `when the check or the connect step fails then the dialog shows it and the same button tries again`() =
    entries.forEach { entry ->
      listOf(
        Triple(
          entry.validating,
          ModeSelectionAction.Validation.Failed(validationId = 4, error = CredentialValidationError.CONNECTION_FAILED),
          CredentialValidationError.CONNECTION_FAILED,
        ),
        Triple(
          entry.validating,
          ModeSelectionAction.Validation.Failed(validationId = 4, error = CredentialValidationError.HTTPS_REQUIRED),
          CredentialValidationError.HTTPS_REQUIRED,
        ),
        Triple(entry.connecting, ModeSelectionAction.Connection.Failed, CredentialValidationError.SAVE_FAILED),
        Triple(entry.discarding, ModeSelectionAction.Connection.Failed, CredentialValidationError.SAVE_FAILED),
      ).forEach { (running, failure, error) ->
        modeSelectionReducer.test(running) {
          send(failure)

          assertState(entry.idleAgain.copy(error = error))
          assertNoEffects()

          send(entry.start)

          assertState(entry.validating.copy(validationId = 5))
          assertCommands(entry.check(5))
        }
      }
    }

  @Test
  fun `when the check is cancelled then its dialog closes and its late answer changes nothing`() =
    entries.forEach { entry ->
      checkResults.forEach { answer ->
        modeSelectionReducer.test(entry.validating) {
          send(entry.cancel)

          assertState(entry.cancelled)
          assertNoEffects()

          send(answer)

          assertState(entry.cancelled)
          assertNoEffects()
        }
      }
    }

  @Test
  fun `when a check runs after a cancelled one then only its own answer counts`() =
    entries.forEach { first ->
      entries.forEach { second ->
        checkResults.forEach { lateAnswer ->
          modeSelectionReducer.test(first.validating) {
            send(first.cancel)
            second.open.forEach(::send)
            send(second.start)
            assertCommands(second.check(5))
            val running = state

            send(lateAnswer)

            assertState(running)
            assertNoEffects()

            send(ModeSelectionAction.Validation.Succeeded(validationId = 5, checked = checked))

            assertState(running.copy(isValidating = false, isConnecting = true, checked = checked))
            assertCommands(Command.Connect(checked, discardUnsent = false))
          }
        }
      }
    }

  @Test
  fun `when both dialogs are open during a check then Cancel in either ends it and leaves the other one ready`() {
    modeSelectionReducer.test(typedPair.validating.copy(showQuickOnlineDialog = true)) {
      send(ModeSelectionAction.QuickOnline.Dismiss)

      assertState(typedPair.idleAgain)
      assertNoEffects()
    }
    modeSelectionReducer.test(quickEntry.validating.copy(showCredentialsDialog = true)) {
      send(ModeSelectionAction.Dialog.Dismiss)

      assertState(ModeSelectionState(showQuickOnlineDialog = true, credentialsFillId = 1, validationId = 4))
      assertNoEffects()
    }
  }

  @Test
  fun `when the user cancels during the connect step then nothing changes`() =
    entries.forEach { entry ->
      listOf(ModeSelectionAction.QuickOnline.Dismiss, ModeSelectionAction.Dialog.Dismiss).forEach { cancel ->
        assertIgnored(entry.connecting, cancel)
        assertIgnored(entry.discarding, cancel)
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
  fun `when the user presses anything but Cancel while something runs then nothing changes`() =
    listOf(
      ModeSelectionAction.Validation.Submit,
      ModeSelectionAction.QuickOnline.UseStoredCredentials,
      ModeSelectionAction.Dialog.Show,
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
        assertIgnored(entry.idleAgain, result)
        assertIgnored(entry.asking, result)
      }
      connectResults.forEach { assertIgnored(entry.validating, it) }
      checkResults.forEach { assertIgnored(entry.connecting, it) }
      answers.forEach { assertIgnored(entry.idleAgain, it) }
    }

  @Test
  fun `when the typed pair changes during its check then the answer is dropped and Submit checks the text on the screen`() =
    checkResults.forEach { result ->
      modeSelectionReducer.test(typedPair.idle) {
        send(ModeSelectionAction.Validation.Submit)
        send(ModeSelectionAction.Input.UpdateToken("token-c"))
        send(result)

        assertState(typedPair.idleAgain.copy(token = "token-c"))
        assertNoEffects()

        send(ModeSelectionAction.Validation.Submit)

        assertCommands(submitTokenC)
      }
    }

  @Test
  fun `when the typed address changes during its check then the pair is not connected`() =
    modeSelectionReducer.test(typedPair.validating) {
      send(ModeSelectionAction.Input.UpdateBaseUrl("https://c.example"))
      send(ModeSelectionAction.Validation.Succeeded(validationId = 4, checked = checked))

      assertState(typedPair.idleAgain.copy(baseUrl = "https://c.example"))
      assertNoEffects()
    }

  @Test
  fun `when the typed pair changes during the connect step then unsent changes open no question`() =
    modeSelectionReducer.test(typedPair.validating) {
      send(ModeSelectionAction.Validation.Succeeded(validationId = 4, checked = checked))
      send(ModeSelectionAction.Input.UpdateToken("token-c"))
      send(ModeSelectionAction.Connection.UnsentChangesFound)

      assertState(typedPair.idleAgain.copy(token = "token-c"))
      assertNoEffects()

      send(ModeSelectionAction.Validation.Submit)

      assertCommands(submitTokenC)
    }

  @Test
  fun `when the typed pair changes during the connect step then its failure is still shown`() =
    modeSelectionReducer.test(typedPair.connecting) {
      send(ModeSelectionAction.Input.UpdateToken("token-c"))
      send(ModeSelectionAction.Connection.Failed)

      assertState(typedPair.idleAgain.copy(token = "token-c", error = CredentialValidationError.SAVE_FAILED))
      assertNoEffects()
    }

  @Test
  fun `when stored credentials are used after a failed check of typed ones then exactly the stored pair is connected`() {
    val stored = CheckedCredentials(Credentials("https://stored.example", "stored"), user = null)
    modeSelectionReducer.test(ModeSelectionState(showQuickOnlineDialog = true, baseUrl = "https://api.com", token = "wrong")) {
      send(ModeSelectionAction.Validation.Submit)
      send(ModeSelectionAction.Validation.Failed(validationId = 1, error = CredentialValidationError.CONNECTION_FAILED))
      send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      send(ModeSelectionAction.Validation.Succeeded(validationId = 2, checked = stored))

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

  private fun allRunning() = entries.flatMap { listOf(it.validating, it.connecting, it.discarding) }

  private fun assertIgnored(
    state: ModeSelectionState,
    action: ModeSelectionAction,
  ) = modeSelectionReducer.test(state) {
    send(action)

    assertState(state)
    assertNoEffects()
  }

  /** One of the two dialogs that lead into Online, in every state of its way there. Its check has the id 4. */
  private inner class Entry(
    val idle: ModeSelectionState,
    val open: List<ModeSelectionAction>,
    val start: ModeSelectionAction,
    val check: (Int) -> Command,
    submitted: Credentials?,
    val cancel: ModeSelectionAction,
    val cancelled: ModeSelectionState,
  ) {
    val idleAgain = idle.copy(validationId = 4)
    val validating = idleAgain.copy(isValidating = true, submittedCredentials = submitted)
    val connecting = idleAgain.copy(isConnecting = true, submittedCredentials = submitted, checked = checked)
    val asking = connecting.copy(isConnecting = false, showDiscardQuestion = true)
    val discarding = asking.copy(isConnecting = true)
  }
}
