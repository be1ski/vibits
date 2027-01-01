package space.be1ski.vibits.feature.mode.presentation

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.env.LocalConfigProvider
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
import space.be1ski.vibits.feature.mode.domain.model.CheckResult
import space.be1ski.vibits.feature.mode.domain.model.CheckedCredentials
import space.be1ski.vibits.feature.mode.domain.model.ConnectResult
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.CheckServer
import space.be1ski.vibits.feature.mode.domain.usecase.ConnectServer
import space.be1ski.vibits.feature.mode.domain.usecase.SaveAppModeUseCase
import space.be1ski.vibits.feature.mode.presentation.action.ModeSelectionAction
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionCredentialsEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffect.Command
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionModeEffectHandler
import space.be1ski.vibits.feature.mode.presentation.effect.ModeSelectionOldDataEffectHandler
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ModeSelectionEffectHandlerTest {
  private val checked = CheckedCredentials(Credentials("https://b.example", "token-b"), account = "account-b")

  @Test
  fun `when a pair is checked then the server is asked about it and its answer goes on`() =
    runTest {
      val storageDown = CredentialValidationError.StorageDown("busy")
      mapOf(
        CheckResult.Ready(checked) to ModeSelectionAction.Validation.Succeeded(validationId = 7, checked = checked),
        CheckResult.Failed(storageDown) to ModeSelectionAction.Validation.Failed(validationId = 7, error = storageDown),
      ).forEach { (result, action) ->
        val asked = mutableListOf<Credentials>()
        val handler =
          createHandler(
            credentialsRepository = FakeCredentialsRepository(Credentials("https://stored.example", "stored")),
            checkServer = { pair -> result.also { asked += pair } },
          )

        val typed = handler(Command.ValidateCredentials(baseUrl = "https://b.example", token = "token-b", validationId = 7)).toList()
        val stored = handler(Command.UseStoredCredentialsWithValidation(validationId = 7)).toList()

        assertEquals(listOf<ModeSelectionAction>(action), typed)
        assertEquals(listOf<ModeSelectionAction>(action), stored)
        assertEquals(listOf(Credentials("https://b.example", "token-b"), Credentials("https://stored.example", "stored")), asked)
      }
    }

  @Test
  fun `when the app connects then the answer of the connect step goes on`() =
    runTest {
      mapOf(
        ConnectResult.Connected(accountChanged = true) to ModeSelectionAction.Connection.Connected,
        ConnectResult.OtherData(unsent = 3) to ModeSelectionAction.Connection.OtherDataFound(unsent = 3),
        ConnectResult.Unreadable to ModeSelectionAction.Connection.Failed(CredentialValidationError.Unreadable),
        ConnectResult.Failed to ModeSelectionAction.Connection.Failed(CredentialValidationError.SaveFailed),
      ).forEach { (result, action) ->
        listOf(false, true).forEach { dropCopy ->
          val calls = mutableListOf<Pair<CheckedCredentials, Boolean>>()
          val handler = createHandler(connectServer = { pair, agreed -> result.also { calls += pair to agreed } })

          val actions = handler(Command.Connect(checked, dropCopy)).toList()

          assertEquals(listOf<ModeSelectionAction>(action), actions)
          assertEquals(listOf(checked to dropCopy), calls)
        }
      }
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
        createFakeLocalConfigProvider(
          config =
            mapOf(
              "vibits.address" to "https://config.com",
              "vibits.key" to "config-token",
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
        createFakeLocalConfigProvider(config = emptyMap())
      val handler = createHandler(credentialsRepository = credentialsRepo, localConfigProvider = configProvider)

      val actions = handler(Command.InitializeFromLocalConfig).toList()

      assertEquals(emptyList(), actions)
    }

  private fun createHandler(
    credentialsRepository: FakeCredentialsRepository = FakeCredentialsRepository(),
    appModeRepository: FakeAppModeRepository = FakeAppModeRepository(),
    localConfigProvider: LocalConfigProvider = createFakeLocalConfigProvider(),
    checkServer: CheckServer = CheckServer { error("Nobody asks the server") },
    connectServer: ConnectServer = ConnectServer { _, _ -> error("Nobody connects") },
  ): ModeSelectionEffectHandler =
    ModeSelectionEffectHandler(
      credentialsHandler =
        ModeSelectionCredentialsEffectHandler(
          checkServer = checkServer,
          connectServer = connectServer,
          loadStoredOrConfiguredCredentials =
            LoadStoredOrConfiguredCredentialsUseCase(LoadCredentialsUseCase(credentialsRepository), localConfigProvider),
        ),
      modeHandler =
        ModeSelectionModeEffectHandler(
          saveAppMode = SaveAppModeUseCase(appModeRepository),
        ),
      oldDataHandler = ModeSelectionOldDataEffectHandler(FakeOldOfflineData(), FakeFileExporter(), FakeClock()),
    )
}
