package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.platform.test.createFakeLocalConfigProvider
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.di.ModeSelectionDependencies
import space.be1ski.vibits.feature.mode.di.createModeSelectionFeature
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect
import space.be1ski.vibits.feature.mode.presentation.state.ModeSelectionState
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

private enum class WayIn { CREDENTIALS_DIALOG, QUICK_ENTRY }

@OptIn(ExperimentalCoroutinesApi::class)
class ModeSelectionConnectFeatureTest {
  private val pair = Credentials("https://a.example", "token")
  private val pairWithSpaces = Credentials(" https://a.example ", " token ")
  private val alice = ServerUser("users/alice", createTime = null)
  private val bob = ServerUser("users/bob", createTime = null)
  private val accountOfAlice = OnlineAccount("https://a.example", alice)
  private val timeout: Result<ServerUser?> = Result.failure(IllegalStateException("timeout"))

  @Test
  fun `when a pair is configured then it is offered and checked trimmed and stored only after the connect step`() =
    runTest {
      val device = Device(this, configured = pairWithSpaces)
      assertTrue(device.state.showQuickOnlineDialog)
      device.assertNothingStored()

      device.send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      device.answerCheck(timeout)

      assertTrue(device.state.showQuickOnlineDialog)
      assertEquals(CredentialValidationError.CONNECTION_FAILED, device.state.error)
      device.assertNothingStored()

      device.send(ModeSelectionAction.QuickOnline.UseStoredCredentials)
      device.answerCheck(Result.success(alice))

      assertEquals(listOf(pair, pair), device.askedPairs)
      device.assertConnected(accountOfAlice)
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
      device.answerCheck(timeout)
      device.assertNothingStored()

      device.send(ModeSelectionAction.Validation.Submit)
      device.answerCheck(Result.success(alice))

      assertEquals(listOf(pair, pair), device.askedPairs)
      device.assertConnected(accountOfAlice)
    }

  @Test
  fun `when the pair is missing and the owner of the unsent changes signs in then they stay without a question`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair, account = accountOfAlice, hasUnsentChanges = true)

      device.signIn(wayIn)
      device.answerCheck(Result.success(alice))

      device.assertConnected(accountOfAlice)
      assertEquals(listOf("unsent"), device.memos())
      assertEquals(0, device.memoOperations.clearOnlineDataCalls)
    }

  @Test
  fun `when the pair is missing and another user signs in then the unsent changes are lost only with permission`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair, account = accountOfAlice, hasUnsentChanges = true)
      device.signIn(wayIn)
      device.answerCheck(Result.success(bob))
      device.assertAsksAndKeeps(accountOfAlice)

      device.send(ModeSelectionAction.Connection.CancelDiscard)
      assertFalse(device.state.showDiscardQuestion)
      device.assertDialogOpen(wayIn)

      device.press(wayIn)
      device.answerCheck(Result.success(bob))
      device.assertAsksAndKeeps(accountOfAlice)

      device.send(ModeSelectionAction.Connection.ConfirmDiscard)

      device.assertConnected(OnlineAccount("https://a.example", bob))
      assertEquals(emptyList(), device.memos())
      assertEquals(1, device.memoOperations.clearOnlineDataCalls)
    }

  @Test
  fun `when neither pair nor account is stored then unsent changes are asked about whoever signs in`() =
    throughBothDialogs { wayIn ->
      listOf(alice, null).forEach { user ->
        val device = Device(this, configured = pair, account = null, hasUnsentChanges = true)

        device.signIn(wayIn)
        device.answerCheck(Result.success(user))

        device.assertAsksAndKeeps(account = null)
      }
    }

  @Test
  fun `when the connect step fails then the dialog shows it and nothing is stored or announced`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair)
      device.memoOperations.clearOnlineDataFailure = IllegalStateException("database locked")

      device.signIn(wayIn)
      device.answerCheck(Result.success(alice))

      assertEquals(CredentialValidationError.SAVE_FAILED, device.state.error)
      device.assertDialogOpen(wayIn)
      device.assertNothingStored()
    }

  @Test
  fun `when the stored pair cannot be read then the dialog shows an error and can be used again`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair)
      device.credentialsRepository.loadFailure = IllegalStateException("keychain locked")

      device.signIn(wayIn)
      // The quick entry reads the pair before it asks the server.
      if (wayIn == WayIn.CREDENTIALS_DIALOG) device.answerCheck(Result.success(alice))

      assertEquals(CredentialValidationError.CONNECTION_FAILED, device.state.error)
      device.assertDialogOpen(wayIn)
      device.assertNothingStored()

      device.credentialsRepository.loadFailure = null
      device.press(wayIn)
      device.answerCheck(Result.success(alice))

      device.assertConnected(accountOfAlice)
    }

  @Test
  fun `when the button is pressed twice then the server is asked once and Online is announced once`() =
    throughBothDialogs { wayIn ->
      val device = Device(this, configured = pair)

      device.signIn(wayIn)
      device.press(wayIn)
      assertEquals(listOf(pair), device.askedPairs)

      device.answerCheck(Result.success(alice))
      device.assertConnected(accountOfAlice)
    }

  @Test
  fun `when a hanging check is cancelled and Offline is chosen then Offline stays whatever the check answers`() =
    throughBothDialogs { wayIn ->
      listOf(Result.success(alice), timeout).forEach { lateAnswer ->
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
      listOf(Result.success(bob), timeout).forEach { lateAnswer ->
        val device = Device(this, configured = pair)
        device.signIn(wayIn)
        device.cancel(wayIn)
        device.signIn(WayIn.CREDENTIALS_DIALOG)

        device.answerFirstCheck(lateAnswer)
        assertTrue(device.state.isValidating)
        device.assertNothingStored()

        device.answerCheck(Result.success(alice))
        device.assertConnected(accountOfAlice)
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

      device.answerCheck(Result.success(alice))
      assertEquals(CredentialValidationError.SAVE_FAILED, device.state.error)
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
    account: OnlineAccount? = null,
    private val hasUnsentChanges: Boolean = false,
  ) {
    val memoOperations = FakeOfflineFirstMemoOperations().apply { hasUnsentChangesResult = Result.success(hasUnsentChanges) }
    val credentialsRepository = FakeCredentialsRepository()
    val appModeRepository = FakeAppModeRepository()
    val askedPairs = mutableListOf<Credentials>()
    val state: ModeSelectionState get() = feature.state.value

    private val onlineAccountStore = FakeOnlineAccountStore(initial = account)
    private val pendingChecks = mutableListOf<CompletableDeferred<Result<ServerUser?>>>()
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

    suspend fun signIn(wayIn: WayIn) {
      if (hasUnsentChanges) memoOperations.createMemoLocally("unsent")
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

    fun answerCheck(result: Result<ServerUser?>) = answer(pendingChecks.last(), result)

    fun answerFirstCheck(result: Result<ServerUser?>) = answer(pendingChecks.first(), result)

    private fun answer(
      check: CompletableDeferred<Result<ServerUser?>>,
      result: Result<ServerUser?>,
    ) {
      check.complete(result)
      testScope.runCurrent()
    }

    suspend fun memos(): List<String> = memoOperations.getCachedMemos().map { it.content }

    fun assertDialogOpen(wayIn: WayIn) {
      assertEquals(wayIn == WayIn.CREDENTIALS_DIALOG, state.showCredentialsDialog)
      assertEquals(wayIn == WayIn.QUICK_ENTRY, state.showQuickOnlineDialog)
    }

    fun assertNothingStored() {
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, appModeRepository.saveCalls)
      assertEquals(emptyList(), notifications)
    }

    fun assertOffline() {
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(null, onlineAccountStore.stored)
      assertLeftFor(AppMode.OFFLINE)
      assertFalse(state.showQuickOnlineDialog || state.showCredentialsDialog || state.isValidating || state.isConnecting)
      assertEquals(null, state.error)
    }

    suspend fun assertAsksAndKeeps(account: OnlineAccount?) {
      assertTrue(state.showDiscardQuestion)
      assertNothingStored()
      assertEquals(account, onlineAccountStore.stored)
      assertEquals(listOf("unsent"), memos())
    }

    fun assertConnected(account: OnlineAccount) {
      assertEquals(pair, credentialsRepository.stored)
      assertEquals(account, onlineAccountStore.stored)
      assertLeftFor(AppMode.ONLINE)
      assertFalse(state.showQuickOnlineDialog || state.showCredentialsDialog || state.showDiscardQuestion)
    }

    fun assertLeftFor(mode: AppMode) {
      assertEquals(mode, appModeRepository.storedMode)
      assertEquals(1, appModeRepository.saveCalls)
      assertEquals(listOf<ModeSelectionEffect.Notification>(ModeSelectionEffect.Notification.ModeSelected(mode)), notifications)
    }

    private fun dependencies(): ModeSelectionDependencies {
      val connectionTester =
        ConnectionTester { baseUrl, token ->
          askedPairs += Credentials(baseUrl, token)
          CompletableDeferred<Result<ServerUser?>>().also { pendingChecks += it }.await()
        }
      val loadCredentials = LoadCredentialsUseCase(credentialsRepository)
      return ModeSelectionDependencies(
        checkConnection =
          CheckConnectionUseCase(
            connectionTester,
            credentialsRepository,
            LearnOnlineAccountUseCase(connectionTester, credentialsRepository, onlineAccountStore),
          ),
        connectOnline = ConnectOnlineUseCase(credentialsRepository, onlineAccountStore, appModeRepository, memoOperations),
        loadStoredOrConfiguredCredentials =
          LoadStoredOrConfiguredCredentialsUseCase(loadCredentials, createFakeLocalConfigProvider(config)),
        saveAppMode = SaveAppModeUseCase(appModeRepository),
      )
    }
  }
}
