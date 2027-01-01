package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.contract.Meta
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.FakeClock
import space.be1ski.vibits.core.platform.test.FakeFileExporter
import space.be1ski.vibits.core.platform.test.FakeOldOfflineData
import space.be1ski.vibits.core.platform.test.createFakeLocalConfigProvider
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.journal.domain.Checked
import space.be1ski.vibits.feature.journal.domain.Kept
import space.be1ski.vibits.feature.journal.domain.ServerCheck
import space.be1ski.vibits.feature.journal.domain.test.FakeJournalRepository
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.di.createModeSelectionFeature
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServerUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionOldDataEffectHandler
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private enum class WayIn { CREDENTIALS_DIALOG, QUICK_ENTRY }

@OptIn(ExperimentalCoroutinesApi::class)
class ModeSelectionConnectFeatureTest {
  private val pair = Credentials("https://a.example", "token")
  private val pairWithSpaces = Credentials(" https://a.example ", " token ")
  private val alice = accepted("alice")
  private val bob = accepted("bob")

  private fun accepted(account: String) =
    Checked.Ready(Meta(api = 1, server = "1.0.0", storage = "ok", account = account, memos = "0.30.0"))

  @Test
  fun `when a pair is configured then it is offered and checked trimmed and stored only after the connect step`() =
    runTest {
      val device = Device(this, configured = pairWithSpaces)
      assertTrue(device.state.showQuickOnlineDialog)
      device.assertNothingStored()

      device.send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      device.answerCheck(Checked.NoServer)

      assertTrue(device.state.showQuickOnlineDialog)
      assertEquals(CredentialValidationError.NoServer, device.state.error)
      device.assertNothingStored()

      device.send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      device.answerCheck(alice)

      assertEquals(listOf(pair, pair), device.askedPairs)
      device.assertConnected()
    }

  @Test
  fun `when a pair is typed then it is checked trimmed and stored only after the connect step`() =
    runTest {
      val device = Device(this)
      device.send(ModeSelectionAction.Dialog.Show)
      device.send(ModeSelectionAction.Input.UpdateBaseUrl(pairWithSpaces.baseUrl))
      device.send(ModeSelectionAction.Input.UpdateToken(pairWithSpaces.token))
      device.assertNothingStored()

      device.send(ModeSelectionAction.Validation.Submit)
      device.answerCheck(Checked.NoServer)
      device.assertNothingStored()

      device.send(ModeSelectionAction.Validation.Submit)
      device.answerCheck(alice)

      assertEquals(listOf(pair, pair), device.askedPairs)
      device.assertConnected()
    }

  @Test
  fun `when this device holds the data of the account or none then its owner signs in without a question and nothing is dropped`() =
    throughBothDialogs { wayIn ->
      listOf(Kept(account = "alice", unsent = 2), Kept(account = null, unsent = 0)).forEach { kept ->
        val device = Device(this, configured = pair, kept = kept)

        device.signIn(wayIn)
        device.answerCheck(alice)

        device.assertConnected()
        assertEquals(listOf("endPass"), device.journal.calls)
      }
    }

  @Test
  fun `when this device holds the data of another account then it is dropped only with permission`() =
    throughBothDialogs { wayIn ->
      listOf(0, 2).forEach { unsent ->
        val device = Device(this, configured = pair, kept = Kept(account = "alice", unsent = unsent))
        device.signIn(wayIn)
        device.answerCheck(bob)
        device.assertAsksAndKeeps(unsent)

        device.send(ModeSelectionAction.Connection.CancelDiscard)
        assertEquals(null, device.state.unsentToDrop)
        device.assertDialogOpen(wayIn)

        device.press(wayIn)
        device.answerCheck(bob)
        device.assertAsksAndKeeps(unsent)

        device.send(ModeSelectionAction.Connection.ConfirmDiscard)

        device.assertConnected()
        assertEquals(listOf("dropCopy"), device.journal.calls)
      }
    }

  @Test
  fun `when the server does not take the pair then the dialog says why and the same button asks again`() =
    throughBothDialogs { wayIn ->
      mapOf(
        Checked.NoServer to CredentialValidationError.NoServer,
        Checked.UnknownKey to CredentialValidationError.UnknownKey,
        Checked.StorageDown("busy") to CredentialValidationError.StorageDown("busy"),
        Checked.HttpsRequired to CredentialValidationError.HttpsRequired,
      ).forEach { (answer, error) ->
        val device = Device(this, configured = pair)
        device.signIn(wayIn)
        device.answerCheck(answer)

        assertEquals(error, device.state.error)
        device.assertDialogOpen(wayIn)
        device.assertNothingStored()

        device.press(wayIn)
        device.answerCheck(alice)
        device.assertConnected()
      }
    }

  @Test
  fun `when the queue does not read then the dialog says so and nothing is stored or announced`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair)
      device.journal.keptResult = { error("The queue does not read") }

      device.signIn(wayIn)
      device.answerCheck(alice)

      assertEquals(CredentialValidationError.Unreadable, device.state.error)
      device.assertDialogOpen(wayIn)
      device.assertNothingStored()
    }

  @Test
  fun `when the copy cannot be dropped then the dialog says so and the same button asks the question again`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair, kept = Kept(account = "alice", unsent = 2))
      device.journal.isWritten = false
      device.signIn(wayIn)
      device.answerCheck(bob)
      device.send(ModeSelectionAction.Connection.ConfirmDiscard)

      assertEquals(CredentialValidationError.SaveFailed, device.state.error)
      device.assertDialogOpen(wayIn)
      device.assertNoMode()

      device.journal.calls.clear()
      device.journal.isWritten = true
      device.press(wayIn)
      device.answerCheck(bob)
      assertEquals(2, device.state.unsentToDrop)
      device.send(ModeSelectionAction.Connection.ConfirmDiscard)

      device.assertConnected()
    }

  @Test
  fun `when the stored pair cannot be read then the quick entry says so and can be used again`() =
    runTest {
      val device = Device(this, configured = pair)
      device.credentialsRepository.loadFailure = IllegalStateException("keychain locked")

      device.press(WayIn.QUICK_ENTRY)

      assertEquals(CredentialValidationError.Unreadable, device.state.error)
      assertEquals(emptyList(), device.askedPairs)
      device.assertDialogOpen(WayIn.QUICK_ENTRY)
      device.assertNothingStored()

      device.credentialsRepository.loadFailure = null
      device.press(WayIn.QUICK_ENTRY)
      device.answerCheck(alice)

      device.assertConnected()
    }

  @Test
  fun `when the button is pressed twice then the server is asked once and Online is announced once`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair)

      device.signIn(wayIn)
      device.press(wayIn)
      assertEquals(listOf(pair), device.askedPairs)

      device.answerCheck(alice)
      device.assertConnected()
    }

  @Test
  fun `when a hanging check is cancelled and Offline is chosen then Offline stays whatever the check answers`() =
    throughBothDialogs { wayIn ->
      listOf(alice, Checked.NoServer).forEach { lateAnswer ->
        val device = Device(this, configured = pair)
        device.signIn(wayIn)

        device.cancel(wayIn)
        device.send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
        device.assertOffline()

        device.answerFirstCheck(lateAnswer)
        device.assertOffline()
      }
    }

  @Test
  fun `when a new check runs after a cancelled one then only the new one decides who is connected`() =
    throughBothDialogs { wayIn ->
      listOf(bob, Checked.NoServer).forEach { lateAnswer ->
        val device = Device(this, configured = pair)
        device.signIn(wayIn)
        device.cancel(wayIn)
        device.signIn(WayIn.CREDENTIALS_DIALOG)

        device.answerFirstCheck(lateAnswer)
        assertTrue(device.state.isValidating)
        device.assertNothingStored()

        device.answerCheck(alice)
        device.assertConnected()
      }
    }

  @Test
  fun `when the chosen mode cannot be stored then the selection says so and stays until a choice is stored`() =
    runTest {
      listOf(AppMode.OFFLINE, AppMode.DEMO).forEach { mode ->
        val device = Device(this)
        device.appModeRepository.saveFailure = IllegalStateException("the storage is full")

        device.send(ModeSelectionAction.Selection.SelectMode(mode))

        device.assertNothingStored()
        assertEquals(mode, device.state.unsavedMode)

        device.appModeRepository.saveFailure = null
        device.send(ModeSelectionAction.Selection.SelectMode(mode))

        device.assertLeftFor(mode)
        assertEquals(null, device.state.unsavedMode)
      }
    }

  @Test
  fun `when the quick entry opens during a save that fails then the card says it and still does after the dismissal`() =
    runTest {
      val device = Device(this)
      device.appModeRepository.saveFailure = IllegalStateException("the storage is full")

      device.send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE), ModeSelectionAction.QuickOnline.Show)
      device.assertDialogOpen(WayIn.QUICK_ENTRY)
      assertEquals(AppMode.OFFLINE, device.state.unsavedMode)
      assertEquals(null, device.state.error)

      device.cancel(WayIn.QUICK_ENTRY)
      assertEquals(AppMode.OFFLINE, device.state.unsavedMode)
    }

  @Test
  fun `when the stored pair is used after a save failed behind the quick entry then the card is silent and only the dialog has an error`() =
    runTest {
      val device = Device(this, configured = pair)
      device.appModeRepository.saveFailure = IllegalStateException("the storage is full")
      device.send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE), ModeSelectionAction.QuickOnline.Show)
      assertEquals(AppMode.OFFLINE, device.state.unsavedMode)

      device.press(WayIn.QUICK_ENTRY)
      assertTrue(device.state.isValidating)
      assertEquals(null, device.state.unsavedMode)

      device.answerCheck(alice)
      assertEquals(CredentialValidationError.SaveFailed, device.state.error)
      assertEquals(null, device.state.unsavedMode)

      device.cancel(WayIn.QUICK_ENTRY)
      assertEquals(null, device.state.error)
      assertEquals(null, device.state.unsavedMode)
    }

  @Test
  fun `when a second mode is chosen before the app has left then the first one is stored and announced alone`() =
    runTest {
      val atOnce = Device(this)
      atOnce.send(
        ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE),
        ModeSelectionAction.Selection.SelectMode(AppMode.DEMO),
      )
      atOnce.assertLeftFor(AppMode.OFFLINE)

      val afterTheWrite = Device(this)
      afterTheWrite.send(ModeSelectionAction.Selection.SelectMode(AppMode.OFFLINE))
      afterTheWrite.send(ModeSelectionAction.Selection.SelectMode(AppMode.DEMO))
      afterTheWrite.assertLeftFor(AppMode.OFFLINE)
    }

  private fun throughBothDialogs(test: suspend TestScope.(WayIn) -> Unit) = runTest { WayIn.entries.forEach { test(it) } }

  /** An app without a chosen mode and a stored pair, as after a reset or a lost token, over the real use cases. */
  private inner class Device(
    private val testScope: TestScope,
    configured: Credentials? = null,
    kept: Kept = Kept(account = null, unsent = 0),
  ) {
    val journal = FakeJournalRepository().apply { keptResult = { if (isDropped()) Kept(account = null, unsent = 0) else kept } }
    val credentialsRepository = FakeCredentialsRepository()
    val appModeRepository = FakeAppModeRepository()
    val askedPairs = mutableListOf<Credentials>()
    val state: ModeSelectionState get() = feature.state.value

    private val pendingChecks = mutableListOf<CompletableDeferred<Checked>>()
    private val notifications = mutableListOf<ModeSelectionEffect.Notification>()
    private val config = configured?.let { mapOf("vibits.address" to it.baseUrl, "vibits.key" to it.token) }.orEmpty()
    private val feature = createModeSelectionFeature(dependencies())

    init {
      feature.launchIn(testScope.backgroundScope)
      testScope.backgroundScope.launch { feature.notifications.collect { notifications += it } }
      testScope.runCurrent()
    }

    fun send(vararg actions: ModeSelectionAction) {
      actions.forEach(feature::send)
      testScope.runCurrent()
    }

    fun signIn(wayIn: WayIn) {
      if (wayIn == WayIn.CREDENTIALS_DIALOG) {
        send(ModeSelectionAction.QuickOnline.Dismiss)
        send(ModeSelectionAction.Dialog.Show)
        send(ModeSelectionAction.Input.UpdateBaseUrl(pair.baseUrl))
        send(ModeSelectionAction.Input.UpdateToken(pair.token))
      }
      press(wayIn)
    }

    fun press(wayIn: WayIn) =
      when (wayIn) {
        WayIn.CREDENTIALS_DIALOG -> send(ModeSelectionAction.Validation.Submit)
        WayIn.QUICK_ENTRY -> send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      }

    fun cancel(wayIn: WayIn) =
      when (wayIn) {
        WayIn.CREDENTIALS_DIALOG -> send(ModeSelectionAction.Dialog.Dismiss)
        WayIn.QUICK_ENTRY -> send(ModeSelectionAction.QuickOnline.Dismiss)
      }

    fun answerCheck(answer: Checked) = answer(pendingChecks.last(), answer)

    fun answerFirstCheck(answer: Checked) = answer(pendingChecks.first(), answer)

    private fun answer(
      check: CompletableDeferred<Checked>,
      answer: Checked,
    ) {
      check.complete(answer)
      testScope.runCurrent()
    }

    private fun FakeJournalRepository.isDropped() = isWritten && "dropCopy" in calls

    fun assertDialogOpen(wayIn: WayIn) {
      assertEquals(wayIn == WayIn.CREDENTIALS_DIALOG, state.showCredentialsDialog)
      assertEquals(wayIn == WayIn.QUICK_ENTRY, state.showQuickOnlineDialog)
    }

    fun assertNothingStored() {
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(emptyList(), journal.calls)
      assertNoMode()
    }

    fun assertNoMode() {
      assertEquals(0, appModeRepository.saveCalls)
      assertEquals(emptyList(), notifications)
    }

    fun assertOffline() {
      assertEquals(0, credentialsRepository.saveCount)
      assertLeftFor(AppMode.OFFLINE)
      assertFalse(state.showQuickOnlineDialog || state.showCredentialsDialog || state.isValidating || state.isConnecting)
      assertEquals(null, state.error)
    }

    fun assertAsksAndKeeps(unsent: Int) {
      assertEquals(unsent, state.unsentToDrop)
      assertNothingStored()
    }

    fun assertConnected() {
      assertEquals(pair, credentialsRepository.stored)
      assertLeftFor(AppMode.ONLINE)
      assertFalse(state.showQuickOnlineDialog || state.showCredentialsDialog || state.unsentToDrop != null)
    }

    fun assertLeftFor(mode: AppMode) {
      assertEquals(mode, appModeRepository.storedMode)
      assertEquals(1, appModeRepository.saveCalls)
      assertEquals(listOf<ModeSelectionEffect.Notification>(ModeSelectionEffect.Notification.ModeSelected(mode)), notifications)
    }

    private fun dependencies(): ModeSelectionDependencies {
      val serverCheck =
        ServerCheck { address, key ->
          askedPairs += Credentials(address, key)
          CompletableDeferred<Checked>().also { pendingChecks += it }.await()
        }
      return ModeSelectionDependencies(
        checkServer = CheckServerUseCase(serverCheck),
        connectServer = ConnectServerUseCase(journal, credentialsRepository, appModeRepository),
        loadStoredOrConfiguredCredentials =
          LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(credentialsRepository), createFakeLocalConfigProvider(config)),
        saveAppMode = SaveAppModeUseCase(appModeRepository),
        oldDataHandler = ModeSelectionOldDataEffectHandler(FakeOldOfflineData(), FakeFileExporter(), FakeClock()),
      )
    }
  }
}
