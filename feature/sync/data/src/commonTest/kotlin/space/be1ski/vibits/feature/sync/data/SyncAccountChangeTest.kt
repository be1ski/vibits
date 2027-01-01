package space.be1ski.vibits.feature.sync.data

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import space.be1ski.vibits.core.platform.mode.AppMode
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeOnlineAccountStore
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoStorageManager
import space.be1ski.vibits.feature.mode.domain.test.FakeAppModeRepository
import space.be1ski.vibits.feature.mode.domain.usecase.ForgetConnectionUseCase
import space.be1ski.vibits.feature.mode.domain.usecase.ResetAppUseCase
import space.be1ski.vibits.feature.onboarding.domain.test.FakeOnboardingStore
import space.be1ski.vibits.feature.settings.domain.test.FakePreferencesRepository
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.SyncEngine
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class SyncAccountChangeTest {
  private val accountA = Credentials("https://a.example.com", "token-a")
  private val accountB = Credentials("https://b.example.com", "token-b")
  private val memoOfA = memo("memos/a", "note of A")
  private val memoOfB = memo("memos/b", "note of B")

  @Test
  fun `when the credentials change during the first list then this sync keeps the old ones and the next sync has the new ones`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)
      device.memos.createMemo("first")
      device.memos.createMemo("second")
      server.beforeListReturns = { device.credentials.save(accountB) }
      server.writeFailure = { RuntimeException("connection lost").takeIf { server.requests.size == 2 } }

      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("CREATE first", "CREATE second"), server.acceptedWrites)
      assertEquals(List(4) { accountA }, server.requests.toList())

      server.requests.clear()
      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf(accountB), server.requests.toList())
    }

  @Test
  fun `when the online data is cleared during the first list then nothing of the old account is stored or sent`() =
    assertNothingIsLeftOfTheOldAccount(requestsOfA = 1) { server, clear ->
      server.beforeListReturns = clear
    }

  @Test
  fun `when the online data is cleared during the list after a taken name then nothing of the old account is stored or sent`() =
    assertNothingIsLeftOfTheOldAccount(
      requestsOfA = 3,
      prepare = { server, device ->
        device.mark("a")
        server.archived +=
          memo(
            device.queue
              .getAllOperations()
              .single()
              .memoName
              .orEmpty(),
            "archived",
          )
      },
    ) { server, clear ->
      server.beforeListReturns = { server.beforeListReturns = clear }
    }

  @Test
  fun `when the online data is cleared during a CREATE then nothing of the old account is stored or sent`() =
    assertNothingIsLeftOfTheOldAccount(requestsOfA = 2) { server, clear ->
      server.beforeCreateReturns = clear
    }

  @Test
  fun `when the online data is cleared while a CREATE waits for a retry then nothing of the old account is stored or sent`() =
    assertNothingIsLeftOfTheOldAccount(requestsOfA = 2) { server, clear ->
      server.writeFailure = { RuntimeException("connection lost") }
      launch {
        delay(100.milliseconds)
        clear()
      }
    }

  private fun assertNothingIsLeftOfTheOldAccount(
    requestsOfA: Int,
    prepare: suspend (FakeMemosServer, SyncDevice) -> Unit = { _, _ -> },
    clearDuring: TestScope.(FakeMemosServer, clear: suspend () -> Unit) -> Unit,
  ) = runTest {
    val server = FakeMemosServer(memoOfA)
    val device = deviceOfA(server)
    prepare(server, device)
    device.memos.createMemo("first")
    device.memos.createMemo("second")
    clearDuring(server) { device.offlineFirst.clearOnlineData(afterwards = { device.credentials.save(accountB) }) }

    assertIs<SyncResult.Error>(device.engine.performSync())

    assertNull(device.cache.readMemos())
    assertEquals(emptyList(), device.queue.getAllOperations())
    assertEquals(List(requestsOfA) { accountA }, server.requests.toList())

    server.memos.clear()
    server.memos += memoOfB
    server.requests.clear()
    assertEquals(SyncResult.Success(listOf(memoOfB), conflicts = emptyList()), device.engine.performSync())
    assertEquals(listOf(accountB), server.requests.toList())
    assertEquals(listOf(memoOfB), device.cache.readMemos())
  }

  @Test
  fun `when the new account has a note of its own after the clearing then the failed sync of the old one does not report it`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      // The note of B is looked at before the first list of B.
      val device = SyncDevice(server, FakeMemoCache(), credentials = FakeCredentialsRepository(accountA))
      device.memos.createMemo("unsent note of A")
      server.beforeCreateReturns = {
        device.offlineFirst.clearOnlineData(afterwards = { device.credentials.save(accountB) })
        device.memos.createMemo("note of B")
      }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertNull(result.memos)
      assertEquals("The online data was cleared during the sync", result.exception?.message)
      assertEquals(listOf("note of B"), device.memos.cachedMemos().map { it.content })
    }

  @Test
  fun `when nothing can be written after an accepted CREATE and nothing was cleared then the failed sync reports the memos`() =
    runTest {
      var isDiskFull = false
      val transaction =
        object : LocalTransaction {
          override suspend fun <R> invoke(block: suspend () -> R): R = if (isDiskFull) error("disk full") else block()
        }
      val server = FakeMemosServer(memoOfA)
      val device = SyncDevice(server, localWrites = LocalWrites(transaction), credentials = FakeCredentialsRepository(accountA))
      device.memos.createMemo("unsent note of A")
      server.beforeCreateReturns = { isDiskFull = true }

      val result = assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals("disk full", result.exception?.message)
      assertEquals(listOf("CREATE unsent note of A"), server.acceptedWrites)
      assertEquals(setOf("note of A", "unsent note of A"), result.memos?.map { it.content }?.toSet())
    }

  @Test
  fun `when the online data is cleared during a page of the list then the next page is not requested`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val twoPages =
        object : MemosRemoteSource by server {
          override suspend fun listMemos(
            credentials: Credentials,
            pageSize: Int,
            pageToken: String?,
          ): MemosPage = server.listMemos(credentials, pageSize, pageToken).copy(nextPageToken = if (pageToken == null) "2" else null)
        }
      val device = deviceOfA(twoPages)
      server.beforeListReturns = { device.offlineFirst.clearOnlineData(afterwards = { device.credentials.save(accountB) }) }

      assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals(listOf(accountA), server.requests.toList())
    }

  @Test
  fun `when the token changes during a CREATE and nothing is cleared then the note is stored and not sent again`() =
    runTest {
      val server = FakeMemosServer()
      val device = deviceOfA(server)
      val note = device.memos.createMemo("note")
      val renewed = accountA.copy(token = "renewed-token")
      server.beforeCreateReturns = { device.credentials.save(renewed) }

      assertIs<SyncResult.Success>(device.engine.performSync())

      assertEquals(listOf(note.name to "note"), assertNotNull(device.cache.readMemos()).map { it.name to it.content })
      assertEquals(emptyList(), device.queue.getAllOperations())
      server.requests.clear()
      assertIs<SyncResult.Success>(device.engine.performSync())
      assertEquals(listOf("CREATE note"), server.acceptedWrites)
      // The server would answer a second CREATE with "already there" and not count it as accepted.
      assertEquals(listOf(renewed), server.requests.toList())
    }

  @Test
  fun `when a sync starts after the clearing but before the new credentials are saved then it works with the new ones`() =
    runTest {
      val server = FakeMemosServer(memoOfB)
      val device = deviceOfA(server)
      lateinit var sync: Deferred<SyncResult>

      device.offlineFirst.clearOnlineData(
        afterwards = {
          sync = async(start = CoroutineStart.UNDISPATCHED) { device.engine.performSync() }
          device.credentials.save(accountB)
        },
      )

      assertEquals(SyncResult.Success(listOf(memoOfB), conflicts = emptyList()), sync.await())
      assertEquals(listOf(accountB), server.requests.toList())
    }

  @Test
  fun `when the online data is cleared and the credentials stay then a sync that waited asks nothing and stores nothing`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)
      device.memos.createMemo("unsent")

      val result = resultOfWaitingSync(server, device) { device.offlineFirst.clearOnlineData(afterwards = {}) }

      assertEquals(listOf(accountA), server.requests.toList())
      assertNull(device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertClearedDuringTheSync(result)
    }

  @Test
  fun `when the online data is cleared and the account changes then a sync that waited asks nothing with the new credentials`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)

      val result =
        resultOfWaitingSync(server, device) {
          device.offlineFirst.clearOnlineData(afterwards = { device.credentials.save(accountB) })
        }

      assertEquals(listOf(accountA), server.requests.toList())
      assertClearedDuringTheSync(result)
    }

  @Test
  fun `when the online data is cleared then a keep-server sync that waited leaves an operation queued afterwards alone`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)
      // IN_PROGRESS shows that not even the interrupted operations have been reset.
      val queuedAfterwards =
        SyncOperation(
          "op-1",
          SyncOperationType.CREATE,
          memoName = "memos/new",
          content = "note of B",
          createdAt = SERVER_TIME,
          status = SyncOperationStatus.IN_PROGRESS,
        )

      val question = SyncConflict(queuedAfterwards, setOf("op-1"), localMemo = null, serverMemo = null)

      val result =
        resultOfWaitingSync(server, device, waiting = { resolveConflicts(listOf(question), ConflictChoice.KEEP_SERVER) }) {
          device.offlineFirst.clearOnlineData(afterwards = { device.credentials.save(accountB) })
          device.queue.addOperation(queuedAfterwards)
        }

      assertEquals(listOf(queuedAfterwards), device.queue.getAllOperations())
      assertClearedDuringTheSync(result)
    }

  @Test
  fun `when only the token is renewed then a sync that waited succeeds with the new token`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)
      val renewed = accountA.copy(token = "renewed-token")

      val result = resultOfWaitingSync(server, device) { device.credentials.save(renewed) }

      assertEquals(SyncResult.Success(listOf(memoOfA), conflicts = emptyList()), result)
      assertEquals(listOf(accountA, renewed), server.requests.toList())
    }

  /** Holds one sync in its list request, starts [waiting] behind it, makes the [change] and lets the first one go on. */
  private suspend fun TestScope.resultOfWaitingSync(
    server: FakeMemosServer,
    device: SyncDevice,
    waiting: suspend SyncEngine.() -> SyncResult = { performSync() },
    change: suspend () -> Unit,
  ): SyncResult {
    lateinit var waitingSync: Deferred<SyncResult>
    var hasWaited = false
    server.beforeListReturns = {
      waitingSync = async(start = CoroutineStart.UNDISPATCHED) { device.engine.waiting() }
      hasWaited = waitingSync.isActive
      change()
    }
    device.engine.performSync()
    assertTrue(hasWaited)
    return waitingSync.await()
  }

  private fun assertClearedDuringTheSync(result: SyncResult) {
    val error = assertIs<SyncResult.Error>(result)
    assertEquals("The online data was cleared during the sync", error.exception?.message)
    assertNull(error.memos)
  }

  @Test
  fun `when the new credentials cannot be saved then the data stays cleared and the caller gets the failure and the next sync runs`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)
      device.memos.createMemo("unsent")
      lateinit var failure: IllegalStateException
      server.beforeListReturns = {
        failure = assertFailsWith { device.offlineFirst.clearOnlineData(afterwards = { error("keychain locked") }) }
      }

      assertIs<SyncResult.Error>(device.engine.performSync())

      assertEquals("keychain locked", failure.message)
      assertNull(device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(SyncResult.Success(listOf(memoOfA), conflicts = emptyList()), device.engine.performSync())
    }

  @Test
  fun `when the app is reset during a sync then the cache and the queue stay empty and the next sync has no credentials`() =
    runTest {
      val server = FakeMemosServer(memoOfA)
      val device = deviceOfA(server)
      device.memos.createMemo("unsent")
      val resetApp =
        ResetAppUseCase(
          appModeRepository = FakeAppModeRepository(initial = AppMode.ONLINE),
          memoStorageManager = FakeMemoStorageManager(),
          forgetConnection = ForgetConnectionUseCase(device.offlineFirst, device.credentials, FakeOnlineAccountStore()),
          preferencesRepository = FakePreferencesRepository(),
          onboardingStore = FakeOnboardingStore(),
        )
      server.beforeListReturns = { resetApp(everything = false) }

      assertIs<SyncResult.Error>(device.engine.performSync())

      assertNull(device.cache.readMemos())
      assertEquals(emptyList(), device.queue.getAllOperations())
      assertEquals(listOf(accountA), server.requests.toList())
      assertIs<SyncResult.NoCredentials>(device.engine.performSync())
    }

  private fun deviceOfA(server: MemosRemoteSource) = SyncDevice(server, credentials = FakeCredentialsRepository(accountA))
}
