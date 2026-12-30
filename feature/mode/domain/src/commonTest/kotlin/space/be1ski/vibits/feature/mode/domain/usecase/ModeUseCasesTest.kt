package space.be1ski.vibits.feature.mode.domain.usecase

import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.model.OnlineAccount
import space.be1ski.vibits.feature.auth.domain.model.ServerUser
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.auth.domain.usecase.LoadCredentialsUseCase
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.sync.domain.repository.OfflineFirstMemoOperations
import space.be1ski.vibits.feature.sync.domain.test.FakeOfflineFirstMemoOperations
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoadAppModeUseCaseTest {
  @Test
  fun `when invoke then returns mode from repository`() {
    val repository = FakeAppModeRepository(initial = AppMode.ONLINE)
    val useCase = LoadAppModeUseCase(repository)

    val result = useCase()

    assertEquals(AppMode.ONLINE, result)
  }

  @Test
  fun `when mode is NotSelected then returns NotSelected`() {
    val repository = FakeAppModeRepository(initial = AppMode.NOT_SELECTED)
    val useCase = LoadAppModeUseCase(repository)

    val result = useCase()

    assertEquals(AppMode.NOT_SELECTED, result)
  }
}

class SaveAppModeUseCaseTest {
  @Test
  fun `when invoke then saves mode to repository`() {
    val repository = FakeAppModeRepository()
    val useCase = SaveAppModeUseCase(repository)

    useCase(AppMode.OFFLINE)

    assertEquals(AppMode.OFFLINE, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }
}

class ResetAppUseCaseTest {
  private fun createUseCase(
    appModeRepository: FakeAppModeRepository = FakeAppModeRepository(initial = AppMode.ONLINE),
    credentialsRepository: FakeCredentialsRepository = FakeCredentialsRepository(),
    preferencesRepository: FakePreferencesRepository = FakePreferencesRepository(),
    onboardingStore: FakeOnboardingStore = FakeOnboardingStore(),
    offlineFirstMemoOperations: OfflineFirstMemoOperations = FakeOfflineFirstMemoOperations(),
    onlineAccountStore: FakeOnlineAccountStore = FakeOnlineAccountStore(),
  ) = ResetAppUseCase(
    appModeRepository,
    credentialsRepository,
    preferencesRepository,
    onboardingStore,
    offlineFirstMemoOperations,
    onlineAccountStore,
  )

  private val storedAccount = OnlineAccount("https://example.com", ServerUser("users/alice", createTime = null))

  @Test
  fun `when invoke then clears the online data`() =
    runTest {
      val offlineFirstMemoOperations = FakeOfflineFirstMemoOperations().apply { createMemoLocally("Old account memo") }
      val useCase = createUseCase(offlineFirstMemoOperations = offlineFirstMemoOperations)

      useCase()

      assertEquals(emptyList(), offlineFirstMemoOperations.getCachedMemos())
    }

  @Test
  fun `when invoke then clears the stored account`() =
    runTest {
      val onlineAccountStore = FakeOnlineAccountStore(initial = storedAccount)
      val useCase = createUseCase(onlineAccountStore = onlineAccountStore)

      useCase()

      assertNull(onlineAccountStore.stored)
    }

  @Test
  fun `when clearing the online data fails then the failure propagates and the app is not reset`() =
    runTest {
      val onlineAccountStore = FakeOnlineAccountStore(initial = storedAccount)
      val credentials = Credentials(baseUrl = "https://example.com", token = "token")
      val appModeRepository = FakeAppModeRepository(initial = AppMode.ONLINE)
      val credentialsRepository = FakeCredentialsRepository(initial = credentials)
      val preferencesRepository = FakePreferencesRepository()
      val onboardingStore = FakeOnboardingStore(completed = true)
      val useCase =
        createUseCase(
          appModeRepository = appModeRepository,
          credentialsRepository = credentialsRepository,
          preferencesRepository = preferencesRepository,
          onboardingStore = onboardingStore,
          offlineFirstMemoOperations =
            FakeOfflineFirstMemoOperations().apply { clearOnlineDataFailure = IllegalStateException("database locked") },
          onlineAccountStore = onlineAccountStore,
        )

      val error = assertFailsWith<IllegalStateException> { useCase() }

      assertEquals("database locked", error.message)
      assertEquals(AppMode.ONLINE, appModeRepository.storedMode)
      assertEquals(credentials, credentialsRepository.stored)
      assertEquals(storedAccount, onlineAccountStore.stored)
      assertEquals(0, preferencesRepository.saveCalls)
      assertTrue(onboardingStore.isOnboardingCompleted())
    }

  @Test
  fun `when invoke then the credentials are cleared as a part of clearing the online data`() =
    runTest {
      val credentials = Credentials(baseUrl = "https://example.com", token = "token")
      val credentialsRepository = FakeCredentialsRepository(initial = credentials)
      val storedAroundTheStep = mutableListOf<Credentials>()
      val offlineFirstMemoOperations =
        object : OfflineFirstMemoOperations by FakeOfflineFirstMemoOperations() {
          override suspend fun clearOnlineData(afterwards: () -> Unit) {
            storedAroundTheStep += credentialsRepository.stored
            afterwards()
            storedAroundTheStep += credentialsRepository.stored
          }
        }
      val useCase = createUseCase(credentialsRepository = credentialsRepository, offlineFirstMemoOperations = offlineFirstMemoOperations)

      useCase()

      assertEquals(listOf(credentials, Credentials(baseUrl = "", token = "")), storedAroundTheStep.toList())
    }

  @Test
  fun `when invoke then clears credentials`() =
    runTest {
      val credentialsRepository =
        FakeCredentialsRepository(
          initial = Credentials(baseUrl = "https://example.com", token = "token"),
        )
      val useCase = createUseCase(credentialsRepository = credentialsRepository)

      useCase()

      assertEquals(Credentials(baseUrl = "", token = ""), credentialsRepository.stored)
    }

  @Test
  fun `when invoke then sets mode to NotSelected`() =
    runTest {
      val appModeRepository = FakeAppModeRepository(initial = AppMode.ONLINE)
      val useCase = createUseCase(appModeRepository = appModeRepository)

      useCase()

      assertEquals(AppMode.NOT_SELECTED, appModeRepository.storedMode)
    }

  @Test
  fun `when invoke then resets preferences`() =
    runTest {
      val preferencesRepository = FakePreferencesRepository()
      val useCase = createUseCase(preferencesRepository = preferencesRepository)

      useCase()

      assertEquals(1, preferencesRepository.saveCalls)
    }

  @Test
  fun `when invoke then resets onboarding`() =
    runTest {
      val onboardingStore = FakeOnboardingStore()
      onboardingStore.markOnboardingCompleted()
      val useCase = createUseCase(onboardingStore = onboardingStore)

      useCase()

      assertEquals(1, onboardingStore.resetCalls)
    }
}

class SwitchAppModeUseCaseTest {
  @Test
  fun `when mode is different then saves and returns true`() {
    val repository = FakeAppModeRepository(initial = AppMode.NOT_SELECTED)
    val useCase = SwitchAppModeUseCase(repository)

    val changed = useCase(AppMode.ONLINE)

    assertTrue(changed)
    assertEquals(AppMode.ONLINE, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }

  @Test
  fun `when mode is same then does not save and returns false`() {
    val repository = FakeAppModeRepository(initial = AppMode.OFFLINE)
    val useCase = SwitchAppModeUseCase(repository)

    val changed = useCase(AppMode.OFFLINE)

    assertFalse(changed)
    assertEquals(AppMode.OFFLINE, repository.storedMode)
    assertEquals(0, repository.saveCalls)
  }

  @Test
  fun `when switching from Demo to Online then saves and returns true`() {
    val repository = FakeAppModeRepository(initial = AppMode.DEMO)
    val useCase = SwitchAppModeUseCase(repository)

    val changed = useCase(AppMode.ONLINE)

    assertTrue(changed)
    assertEquals(AppMode.ONLINE, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }

  @Test
  fun `when switching from Online to Offline then saves and returns true`() {
    val repository = FakeAppModeRepository(initial = AppMode.ONLINE)
    val useCase = SwitchAppModeUseCase(repository)

    val changed = useCase(AppMode.OFFLINE)

    assertTrue(changed)
    assertEquals(AppMode.OFFLINE, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }
}

class FixInvalidOnlineModeUseCaseTest {
  private fun createUseCase(
    initialMode: AppMode = AppMode.NOT_SELECTED,
    initialCredentials: Credentials = Credentials(baseUrl = "", token = ""),
  ): Pair<FixInvalidOnlineModeUseCase, FakeAppModeRepository> {
    val appModeRepository = FakeAppModeRepository(initial = initialMode)
    val credentialsRepository = FakeCredentialsRepository(initial = initialCredentials)
    val useCase =
      FixInvalidOnlineModeUseCase(
        loadAppModeUseCase = LoadAppModeUseCase(appModeRepository),
        saveAppModeUseCase = SaveAppModeUseCase(appModeRepository),
        loadCredentialsUseCase = LoadCredentialsUseCase(credentialsRepository),
      )
    return useCase to appModeRepository
  }

  @Test
  fun `when mode is NotSelected then returns NotSelected without changes`() {
    val (useCase, repository) = createUseCase(initialMode = AppMode.NOT_SELECTED)

    val result = useCase()

    assertEquals(AppMode.NOT_SELECTED, result)
    assertEquals(0, repository.saveCalls)
  }

  @Test
  fun `when mode is Offline then returns Offline without changes`() {
    val (useCase, repository) = createUseCase(initialMode = AppMode.OFFLINE)

    val result = useCase()

    assertEquals(AppMode.OFFLINE, result)
    assertEquals(0, repository.saveCalls)
  }

  @Test
  fun `when mode is Demo then returns Demo without changes`() {
    val (useCase, repository) = createUseCase(initialMode = AppMode.DEMO)

    val result = useCase()

    assertEquals(AppMode.DEMO, result)
    assertEquals(0, repository.saveCalls)
  }

  @Test
  fun `when mode is Online with valid credentials then returns Online`() {
    val (useCase, repository) =
      createUseCase(
        initialMode = AppMode.ONLINE,
        initialCredentials = Credentials(baseUrl = "https://example.com", token = "token123"),
      )

    val result = useCase()

    assertEquals(AppMode.ONLINE, result)
    assertEquals(0, repository.saveCalls)
  }

  @Test
  fun `when mode is Online with blank baseUrl then saves NotSelected and returns it`() {
    val (useCase, repository) =
      createUseCase(
        initialMode = AppMode.ONLINE,
        initialCredentials = Credentials(baseUrl = "", token = "token123"),
      )

    val result = useCase()

    assertEquals(AppMode.NOT_SELECTED, result)
    assertEquals(AppMode.NOT_SELECTED, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }

  @Test
  fun `when mode is Online with blank token then saves NotSelected and returns it`() {
    val (useCase, repository) =
      createUseCase(
        initialMode = AppMode.ONLINE,
        initialCredentials = Credentials(baseUrl = "https://example.com", token = ""),
      )

    val result = useCase()

    assertEquals(AppMode.NOT_SELECTED, result)
    assertEquals(AppMode.NOT_SELECTED, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }

  @Test
  fun `when mode is Online with both blank then saves NotSelected and returns it`() {
    val (useCase, repository) =
      createUseCase(
        initialMode = AppMode.ONLINE,
        initialCredentials = Credentials(baseUrl = "", token = ""),
      )

    val result = useCase()

    assertEquals(AppMode.NOT_SELECTED, result)
    assertEquals(AppMode.NOT_SELECTED, repository.storedMode)
    assertEquals(1, repository.saveCalls)
  }
}

class ResetAppWithMemosUseCaseTest {
  private fun createUseCase(
    appModeRepository: FakeAppModeRepository = FakeAppModeRepository(initial = AppMode.ONLINE),
    credentialsRepository: FakeCredentialsRepository = FakeCredentialsRepository(),
    preferencesRepository: FakePreferencesRepository = FakePreferencesRepository(),
    onboardingStore: FakeOnboardingStore = FakeOnboardingStore(),
    memoStorageManager: FakeMemoStorageManager = FakeMemoStorageManager(),
    offlineFirstMemoOperations: FakeOfflineFirstMemoOperations = FakeOfflineFirstMemoOperations(),
  ): Pair<ResetAppWithMemosUseCase, FakeMemoStorageManager> {
    val resetAppUseCase =
      ResetAppUseCase(
        appModeRepository,
        credentialsRepository,
        preferencesRepository,
        onboardingStore,
        offlineFirstMemoOperations,
        FakeOnlineAccountStore(),
      )
    val useCase = ResetAppWithMemosUseCase(resetAppUseCase, memoStorageManager)
    return useCase to memoStorageManager
  }

  @Test
  fun `when invoke then calls resetApp`() =
    runTest {
      val appModeRepository = FakeAppModeRepository(initial = AppMode.ONLINE)
      val (useCase, _) = createUseCase(appModeRepository = appModeRepository)

      useCase()

      assertEquals(AppMode.NOT_SELECTED, appModeRepository.storedMode)
    }

  @Test
  fun `when invoke then clears all memos`() =
    runTest {
      val (useCase, memoStorageManager) = createUseCase()

      useCase()

      assertEquals(1, memoStorageManager.clearAllCalls)
    }

  @Test
  fun `when invoke then clears the offline memos and the online data`() =
    runTest {
      val offlineFirstMemoOperations = FakeOfflineFirstMemoOperations().apply { createMemoLocally("Old account memo") }
      val (useCase, memoStorageManager) = createUseCase(offlineFirstMemoOperations = offlineFirstMemoOperations)

      useCase()

      assertEquals(1, memoStorageManager.clearAllCalls)
      assertEquals(emptyList(), offlineFirstMemoOperations.getCachedMemos())
    }

  @Test
  fun `when clearing memos fails then the failure propagates and the app is not reset`() =
    runTest {
      val appModeRepository = FakeAppModeRepository(initial = AppMode.OFFLINE)
      val credentialsRepository = FakeCredentialsRepository()
      val preferencesRepository = FakePreferencesRepository()
      val onboardingStore = FakeOnboardingStore(completed = true)
      val memoStorageManager = FakeMemoStorageManager().apply { clearAllFailure = IllegalStateException("disk full") }
      val (useCase, _) =
        createUseCase(
          appModeRepository = appModeRepository,
          credentialsRepository = credentialsRepository,
          preferencesRepository = preferencesRepository,
          onboardingStore = onboardingStore,
          memoStorageManager = memoStorageManager,
        )

      val error = assertFailsWith<IllegalStateException> { useCase() }

      assertEquals("disk full", error.message)
      assertEquals(AppMode.OFFLINE, appModeRepository.storedMode)
      assertEquals(0, credentialsRepository.saveCount)
      assertEquals(0, preferencesRepository.saveCalls)
      assertEquals(0, onboardingStore.resetCalls)
    }
}
