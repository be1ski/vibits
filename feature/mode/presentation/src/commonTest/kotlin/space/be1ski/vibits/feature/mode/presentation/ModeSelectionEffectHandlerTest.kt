package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.auth.domain.usecase.LoadKeychainCredentialsUseCase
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

class ModeSelectionEffectHandlerTest {
  private val bob = ServerUser("users/bob", createTime = null)
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), bob)

  @Test
  fun `when ValidateCredentials effect succeeds then emits ValidationSucceeded`() =
    runTest {
      val handler = createHandler(connectionResult = Result.success(bob))

      val actions =
        handler(
          Command.ValidateCredentials(baseUrl = "https://b.example", token = "token-b"),
        ).toList()

      assertEquals(listOf(ModeSelectionAction.Validation.Succeeded(checked)), actions)
    }

  @Test
  fun `when ValidateCredentials effect fails then emits ValidationFailed`() =
    runTest {
      val handler = createHandler(connectionResult = Result.failure(Exception("Connection failed")))

      val actions =
        handler(
          Command.ValidateCredentials(baseUrl = "https://test.com", token = "token"),
        ).toList()

      assertEquals(listOf(ModeSelectionAction.Validation.Failed), actions)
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
  fun `when SaveMode effect then saves mode to repository`() =
    runTest {
      val appModeRepo = FakeAppModeRepository()
      val handler = createHandler(appModeRepository = appModeRepo)

      handler(Command.SaveMode(mode = AppMode.OFFLINE)).toList()

      assertEquals(AppMode.OFFLINE, appModeRepo.storedMode)
    }

  @Test
  fun `when InitializeFromLocalConfig with credentials then emits StoredCredentialsFound and stores nothing`() =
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

      assertEquals(listOf(ModeSelectionAction.StoredCredentials.Found(isKeychainAvailable = false)), actions)
      assertEquals(0, credentialsRepo.saveCount)
    }

  @Test
  fun `when InitializeFromLocalConfig without credentials then emits StoredCredentialsNotFound`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val configProvider =
        space.be1ski.vibits.core.platform.test
          .createFakeLocalConfigProvider(config = emptyMap())
      val handler = createHandler(credentialsRepository = credentialsRepo, localConfigProvider = configProvider)

      val actions = handler(Command.InitializeFromLocalConfig).toList()

      assertEquals(listOf(ModeSelectionAction.StoredCredentials.NotFound(isKeychainAvailable = false)), actions)
    }

  @Test
  fun `when InitializeFromLocalConfig then passes keychain availability`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository(secureStorageAvailable = true)
      val handler = createHandler(credentialsRepository = credentialsRepo)

      val actions = handler(Command.InitializeFromLocalConfig).toList()

      assertEquals(listOf(ModeSelectionAction.StoredCredentials.NotFound(isKeychainAvailable = true)), actions)
    }

  @Test
  fun `when CheckStoredCredentials with credentials then emits StoredCredentialsFound`() =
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

      val actions = handler(Command.CheckStoredCredentials).toList()

      assertEquals(listOf(ModeSelectionAction.StoredCredentials.Found(isKeychainAvailable = false)), actions)
    }

  @Test
  fun `when CheckStoredCredentials without credentials then emits StoredCredentialsNotFound`() =
    runTest {
      val credentialsRepo = FakeCredentialsRepository()
      val handler = createHandler(credentialsRepository = credentialsRepo)

      val actions = handler(Command.CheckStoredCredentials).toList()

      assertEquals(listOf(ModeSelectionAction.StoredCredentials.NotFound(isKeychainAvailable = false)), actions)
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

      val actions = handler(Command.UseStoredCredentialsWithValidation).toList()

      val existing = Credentials(baseUrl = "https://existing.com", token = "existing-token")
      assertEquals(listOf(ModeSelectionAction.Validation.Succeeded(CheckedCredentials(existing, user = null))), actions)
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

      val actions = handler(Command.UseStoredCredentialsWithValidation).toList()

      assertEquals(listOf(ModeSelectionAction.Validation.Failed), actions)
    }

  @Test
  fun `when LoadFromKeychain with credentials then emits KeychainLoaded`() =
    runTest {
      val credentialsRepo =
        FakeCredentialsRepository(
          secureStorageCredentials =
            space.be1ski.vibits.feature.auth.domain.model.Credentials(
              baseUrl = "https://keychain.com",
              token = "keychain-token",
            ),
        )
      val handler = createHandler(credentialsRepository = credentialsRepo)

      val actions = handler(Command.LoadFromKeychain).toList()

      assertEquals(
        listOf(ModeSelectionAction.Keychain.Loaded(baseUrl = "https://keychain.com", token = "keychain-token")),
        actions,
      )
    }

  @Test
  fun `when LoadFromKeychain without credentials then emits KeychainNotFound`() =
    runTest {
      val handler = createHandler()

      val actions = handler(Command.LoadFromKeychain).toList()

      assertEquals(listOf(ModeSelectionAction.Keychain.NotFound), actions)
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
          loadCredentials = loadCredentials,
          loadKeychainCredentials = LoadKeychainCredentialsUseCase(credentialsRepository),
        ),
      modeHandler =
        ModeSelectionModeEffectHandler(
          saveAppMode = SaveAppModeUseCase(appModeRepository),
        ),
    )
  }
}
