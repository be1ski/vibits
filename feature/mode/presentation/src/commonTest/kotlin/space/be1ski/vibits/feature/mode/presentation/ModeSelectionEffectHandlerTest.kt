package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.core.ui.form.CredentialValidationError
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadStoredOrConfiguredCredentialsUseCase
import space.be1ski.vibits.feature.memos.domain.repository.ConnectionTester
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectOnlineUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.LearnOnlineAccountUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionCredentialsEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionModeEffectHandler
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModeSelectionEffectHandlerTest {
  private val bob = ServerUser("users/bob", createTime = null)
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), bob)
  private val checkFailed =
    ModeSelectionAction.Validation.Failed(validationId = 7, error = CredentialValidationError.CONNECTION_FAILED)

  @Test
  fun `when ValidateCredentials effect succeeds then emits ValidationSucceeded`() =
    runTest {
      val handler = createHandler(connectionResult = Result.success(bob))

      val actions =
        handler(
          Command.ValidateCredentials(baseUrl = "https://b.example", token = "token-b", validationId = 7),
        ).toList()

      assertEquals(listOf(ModeSelectionAction.Validation.Succeeded(validationId = 7, checked = checked)), actions)
    }

  @Test
  fun `when ValidateCredentials effect fails then emits ValidationFailed`() =
    runTest {
      val handler = createHandler(connectionResult = Result.failure(Exception("Connection failed")))

      val actions =
        handler(
          Command.ValidateCredentials(baseUrl = "https://test.com", token = "token", validationId = 7),
        ).toList()

      assertEquals(listOf(checkFailed), actions)
    }

  @Test
  fun `when Connect finds nothing unsent then the checked pair and Online are stored and Connected is emitted`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val appModeRepo = FakeAppModeRepository()
      val handler = createHandler(credentialsRepository = credentialsRepo, appModeRepository = appModeRepo)

      val actions = handler(Command.Connect(checked, discardUnsent = false)).toList()

      assertEquals(listOf(ModeSelectionAction.Connection.Connected), actions)
      assertEquals(checked.credentials, credentialsRepo.stored)
      assertEquals(AppMode.ONLINE, appModeRepo.storedMode)
    }

  @Test
  fun `when Connect finds unsent changes then they are only discarded with permission`() =
    runTest {
      val memoOperations = FakeOfflineFirstMemoOperations().apply { hasUnsentChangesResult = Result.success(true) }
      val handler = createHandler(memoOperations = memoOperations)

      val refused = handler(Command.Connect(checked, discardUnsent = false)).toList()

      assertEquals(listOf(ModeSelectionAction.Connection.UnsentChangesFound), refused)
      assertEquals(0, memoOperations.clearOnlineDataCalls)

      val agreed = handler(Command.Connect(checked, discardUnsent = true)).toList()

      assertEquals(listOf(ModeSelectionAction.Connection.Connected), agreed)
      assertEquals(1, memoOperations.clearOnlineDataCalls)
    }

  @Test
  fun `when Connect fails then emits its failure`() =
    runTest {
      val memoOperations = FakeOfflineFirstMemoOperations().apply { clearOnlineDataFailure = IllegalStateException("locked") }
      val handler = createHandler(memoOperations = memoOperations)

      val actions = handler(Command.Connect(checked, discardUnsent = false)).toList()

      assertEquals(listOf(ModeSelectionAction.Connection.Failed), actions)
    }

  @Test
  fun `when SaveMode effect then saves mode to repository and emits Saved`() =
    runTest {
      val appModeRepo = FakeAppModeRepository()
      val handler = createHandler(appModeRepository = appModeRepo)

      val actions = handler(Command.SaveMode(mode = AppMode.OFFLINE)).toList()

      assertEquals(AppMode.OFFLINE, appModeRepo.storedMode)
      assertEquals(listOf(ModeSelectionAction.Selection.Saved(AppMode.OFFLINE)), actions)
    }

  @Test
  fun `when SaveMode fails then emits its failure`() =
    runTest {
      val appModeRepo = FakeAppModeRepository().apply { saveFailure = IllegalStateException("the storage is full") }
      val handler = createHandler(appModeRepository = appModeRepo)

      val actions = handler(Command.SaveMode(mode = AppMode.OFFLINE)).toList()

      assertEquals(listOf(ModeSelectionAction.Selection.SaveFailed(AppMode.OFFLINE)), actions)
    }

  @Test
  fun `when SaveMode is cancelled then it is not reported as a failure`() =
    runTest {
      val appModeRepo = FakeAppModeRepository().apply { saveFailure = CancellationException("the screen is gone") }
      val handler = createHandler(appModeRepository = appModeRepo)
      val actions = mutableListOf<ModeSelectionAction>()

      assertFailsWith<CancellationException> { handler(Command.SaveMode(mode = AppMode.OFFLINE)).toList(actions) }

      assertEquals(emptyList(), actions)
    }

  @Test
  fun `when InitializeFromLocalConfig with credentials then emits QuickOnlineShow and stores nothing`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val configProvider =
        space.be1ski.vibits.core.platform.test.createFakeLocalConfigProvider(
          config =
            mapOf(
              "memos.baseUrl" to "https://config.com",
              "memos.token" to "config-token",
            ),
        )
      val handler = createHandler(credentialsRepository = credentialsRepo, localConfigProvider = configProvider)

      val actions = handler(Command.InitializeFromLocalConfig).toList()

      assertEquals(listOf(ModeSelectionAction.QuickOnline.Show), actions)
      assertEquals(0, credentialsRepo.saveCount)
    }

  @Test
  fun `when InitializeFromLocalConfig without credentials then emits nothing`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val configProvider =
        space.be1ski.vibits.core.platform.test
          .createFakeLocalConfigProvider(config = emptyMap())
      val handler = createHandler(credentialsRepository = credentialsRepo, localConfigProvider = configProvider)

      val actions = handler(Command.InitializeFromLocalConfig).toList()

      assertEquals(emptyList(), actions)
    }

  @Test
  fun `when UseStoredCredentialsWithValidation succeeds then emits ValidationSucceeded`() =
    runTest {
      val credentialsRepo =
        FakeCredentialsRepository(
          initial =
            space.be1ski.vibits.feature.auth.domain.model.Credentials(
              baseUrl = "https://existing.com",
              token = "existing-token",
            ),
        )
      val handler = createHandler(credentialsRepository = credentialsRepo)

      val actions = handler(Command.UseStoredCredentialsWithValidation(validationId = 7)).toList()

      val existing = CheckedCredentials(Credentials(baseUrl = "https://existing.com", token = "existing-token"), user = null)
      assertEquals(listOf(ModeSelectionAction.Validation.Succeeded(validationId = 7, checked = existing)), actions)
    }

  @Test
  fun `when UseStoredCredentialsWithValidation fails then emits ValidationFailed`() =
    runTest {
      val credentialsRepo =
        FakeCredentialsRepository(
          initial =
            space.be1ski.vibits.feature.auth.domain.model.Credentials(
              baseUrl = "https://existing.com",
              token = "existing-token",
            ),
        )
      val handler = createHandler(connectionResult = Result.failure(Exception("Failed")), credentialsRepository = credentialsRepo)

      val actions = handler(Command.UseStoredCredentialsWithValidation(validationId = 7)).toList()

      assertEquals(listOf(checkFailed), actions)
    }

  private fun createHandler(
    connectionResult: Result<ServerUser?> = Result.success(null),
    credentialsRepository: FakeCredentialsRepository = FakeCredentialsRepository(),
    appModeRepository: FakeAppModeRepository = FakeAppModeRepository(),
    memoOperations: FakeOfflineFirstMemoOperations = FakeOfflineFirstMemoOperations(),
    localConfigProvider: space.be1ski.vibits.core.platform.env.LocalConfigProvider =
      space.be1ski.vibits.core.platform.test
        .createFakeLocalConfigProvider(),
  ): ModeSelectionEffectHandler {
    val connectionTester = ConnectionTester { _, _ -> connectionResult }
    val onlineAccountStore = FakeOnlineAccountStore()
    val loadCredentials = LoadCredentialsUseCase(credentialsRepository)
    return ModeSelectionEffectHandler(
      credentialsHandler =
        ModeSelectionCredentialsEffectHandler(
          checkConnection =
            CheckConnectionUseCase(
              connectionTester,
              credentialsRepository,
              LearnOnlineAccountUseCase(connectionTester, credentialsRepository, onlineAccountStore),
            ),
          connectOnline = ConnectOnlineUseCase(credentialsRepository, onlineAccountStore, appModeRepository, memoOperations),
          loadStoredOrConfiguredCredentials = LoadStoredOrConfiguredCredentialsUseCase(loadCredentials, localConfigProvider),
        ),
      modeHandler =
        ModeSelectionModeEffectHandler(
          saveAppMode = SaveAppModeUseCase(appModeRepository),
        ),
    )
  }
}
