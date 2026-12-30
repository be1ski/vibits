package space.be1ski.vibits.feature.sync.data

import kotlinx.datetime.LocalDate
import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.memos.data.internal.InMemoryMemoCache
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.data.internal.BrowserLocalTransaction
import space.be1ski.vibits.feature.sync.data.internal.BrowserSyncOperationStore
import space.be1ski.vibits.feature.sync.data.internal.FakeBrowserStorage
import space.be1ski.vibits.feature.sync.data.internal.UndoableStorage
import space.be1ski.vibits.feature.sync.data.platform.LocalTransaction
import space.be1ski.vibits.feature.sync.domain.model.ConflictChoice
import space.be1ski.vibits.feature.sync.domain.model.SyncConflict
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncResult
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.time.Instant

internal val SERVER_TIME = Instant.parse("2026-12-01T00:00:00Z")
internal const val BAD_REQUEST = 400
private val VALID_NAME = Regex("memos/[a-zA-Z0-9]([a-zA-Z0-9-]{0,34}[a-zA-Z0-9])?")

/**
 * Memos 26.11.3 as MemosApi shows it: a content update leaves updateTime as it is, one of a missing memo changes nothing,
 * a delete of a missing memo succeeds,
 * a create of a known name changes nothing and one of an invalid name is refused, the dates of a new memo are cut to whole seconds.
 * A write is described as "CREATE text", "UPDATE name text" or "DELETE name". A `before…Returns` hook runs once.
 * [requests] has the credentials of every request, the failed ones included, [triedWrites] every write request.
 */
internal class FakeMemosServer(
  vararg memos: Memo,
) : MemosRemoteSource {
  val memos = memos.toMutableList()

  /** Not in the list, but their names are taken, and a change of them is accepted. */
  val archived = mutableListOf<Memo>()
  val requests = mutableListOf<Credentials>()
  val triedWrites = mutableListOf<String>()
  val acceptedWrites = mutableListOf<String>()
  var fetches = 0
    private set
  var listFailure: () -> Exception? = { null }
  var writeFailure: suspend (String) -> Exception? = { null }
  var beforeListReturns: suspend () -> Unit = {}
  var beforeCreateReturns: suspend () -> Unit = {}
  var beforeUpdateReturns: suspend () -> Unit = {}

  override suspend fun listMemos(
    credentials: Credentials,
    pageSize: Int,
    pageToken: String?,
  ): MemosPage {
    requests += credentials
    fetches += 1
    listFailure()?.let { throw it }
    val page = MemosPage(memos.toList(), nextPageToken = null)
    beforeListReturns.also { beforeListReturns = {} }()
    return page
  }

  override suspend fun createMemo(
    credentials: Credentials,
    name: String,
    content: String,
    createdAt: Instant,
  ): Memo? {
    requests += credentials
    triedWrites += "CREATE $content"
    writeFailure("CREATE $content")?.let { throw it }
    if ((memos + archived).any { it.name == name }) return null
    if (!VALID_NAME.matches(name)) throw MemosHttpException(BAD_REQUEST)
    acceptedWrites += "CREATE $content"
    val storedTime = Instant.fromEpochSeconds(createdAt.epochSeconds)
    val memo = Memo(name, content, createTime = storedTime, updateTime = storedTime)
    memos.add(0, memo)
    beforeCreateReturns.also { beforeCreateReturns = {} }()
    return memo
  }

  override suspend fun updateMemo(
    credentials: Credentials,
    name: String,
    content: String,
  ): Memo? {
    requests += credentials
    triedWrites += "UPDATE $name $content"
    val stored = listOf(memos, archived).find { list -> list.any { it.name == name } } ?: return null
    accept("UPDATE $name $content")
    val index = stored.indexOfFirst { it.name == name }
    val memo = stored[index].copy(content = content)
    stored[index] = memo
    beforeUpdateReturns.also { beforeUpdateReturns = {} }()
    return memo
  }

  override suspend fun deleteMemo(
    credentials: Credentials,
    name: String,
  ) {
    requests += credentials
    triedWrites += "DELETE $name"
    accept("DELETE $name")
    memos.removeAll { it.name == name }
    archived.removeAll { it.name == name }
  }

  private suspend fun accept(write: String) {
    writeFailure(write)?.let { throw it }
    acceptedWrites += write
  }
}

/** The server answers the writes that [isRefused] names with [failure], the first [times] of them. */
internal fun FakeMemosServer.refuse(
  times: Int = Int.MAX_VALUE,
  failure: () -> Exception = { MemosHttpException(BAD_REQUEST) },
  isRefused: (String) -> Boolean = { true },
) {
  var left = times
  writeFailure = { write -> if (isRefused(write) && left-- > 0) failure() else null }
}

internal fun FakeMemosServer.acceptAll() {
  writeFailure = { null }
}

/** What an installation stores. */
internal open class DeviceStores(
  val cache: MemoCache,
  val queue: SyncQueueRepository,
  val transaction: LocalTransaction,
)

/** The stores of one page of the Web build. All pages over one [storage] share the queue and nothing else. */
internal class WebStores private constructor(
  val storage: FakeBrowserStorage,
  page: UndoableStorage,
  cache: MemoCache,
) : DeviceStores(cache, SyncQueueRepositoryImpl(BrowserSyncOperationStore(page)), BrowserLocalTransaction(page, cache)) {
  constructor(storage: FakeBrowserStorage = FakeBrowserStorage()) : this(storage, UndoableStorage(storage), InMemoryMemoCache())
}

/** One installation of the app in Online mode. A start of the app is `restarted().engine.performSync()`. */
internal class SyncDevice(
  private val server: MemosRemoteSource,
  private val stores: DeviceStores,
  localWrites: LocalWrites = LocalWrites(stores.transaction),
  val credentials: CredentialsRepository = onlineCredentials(),
) {
  /** Without stores of its own it is the Web build. Room has its own tests of the same contract. */
  constructor(server: MemosRemoteSource) : this(server, WebStores())

  constructor(server: MemosRemoteSource, credentials: CredentialsRepository) : this(server, WebStores(), credentials = credentials)

  constructor(
    server: MemosRemoteSource,
    cache: MemoCache = FakeMemoCache(),
    queue: SyncQueueRepository = FakeSyncQueueRepository(),
    localWrites: LocalWrites = LocalWrites(FakeLocalTransaction),
    credentials: CredentialsRepository = onlineCredentials(),
  ) : this(server, DeviceStores(cache, queue, FakeLocalTransaction), localWrites, credentials)

  val cache: MemoCache get() = stores.cache
  val queue: SyncQueueRepository get() = stores.queue

  /** Of the Web build only. */
  val storage: FakeBrowserStorage get() = assertIs<WebStores>(stores).storage

  /** Runs once, between a click on a habit and its write. */
  var beforeChangeIsQueued: suspend () -> Unit = {}
  val offlineFirst = OfflineFirstMemosRepository(cache, queue, localWrites)
  val memos: MemosRepository =
    object : MemosRepository {
      override suspend fun listMemos(): List<Memo> = error("The start and Refresh are performSync()")

      override suspend fun cachedMemos(): List<Memo> = offlineFirst.getCachedMemos()

      override suspend fun updateMemo(
        memo: Memo,
        content: String,
      ): Memo = offlineFirst.updateMemoLocally(memo, content)

      override suspend fun createMemo(content: String): Memo = offlineFirst.createMemoLocally(content)

      override suspend fun deleteMemo(memo: Memo) = offlineFirst.deleteMemoLocally(memo)
    }
  val habits =
    SaveDailyHabitMemoUseCase(memos) { date, marks, isDeleteConfirmed ->
      beforeChangeIsQueued.also { beforeChangeIsQueued = {} }()
      offlineFirst.queueMarks(date, marks, isDeleteConfirmed)
    }
  val engine =
    SyncEngineImpl(
      memosRemoteSource = server,
      credentialsRepository = credentials,
      memoCache = cache,
      syncQueue = queue,
      localWrites = localWrites,
      offlineFirstRepository = offlineFirst,
    )

  /** With the list at once, as the platforms with a database have it. */
  fun restarted() = SyncDevice(server, stores, credentials = credentials)

  /** The page of the Web build is loaded again: without a list. */
  fun reloaded() = SyncDevice(server, WebStores(storage), credentials = credentials)

  /** A second page, while this one lives on. */
  fun otherTab() = reloaded()
}

private fun onlineCredentials() = FakeCredentialsRepository(Credentials("https://memos.example.com", "test-token"))

/** An edit of the memo as the device shows it now. An editor that was open before passes the memo it was opened with. */
internal suspend fun MemosRepository.updateMemo(
  name: String,
  content: String,
): Memo = updateMemo(shownMemo(name), content)

/** A delete of the memo as the device shows it now. */
internal suspend fun MemosRepository.deleteMemo(name: String) = deleteMemo(shownMemo(name))

private suspend fun MemosRepository.shownMemo(name: String): Memo = cachedMemos().first { it.name == name }

// ========== Steps of the scenarios ==========

/** Two installations of one account that have loaded the memos of the server. */
internal suspend fun FakeMemosServer.twoDevices(): Pair<SyncDevice, SyncDevice> =
  SyncDevice(this).also { it.syncedMemos() } to SyncDevice(this).also { it.syncedMemos() }

/** The texts that the next sync sends: a failed one leaves what it has sent in the queue as well. */
internal suspend fun SyncDevice.waitingTexts(): List<String?> =
  queue.getAllOperations().filter { it.status == SyncOperationStatus.PENDING }.map { it.content }

/** A sync that ends without a question. */
internal suspend fun SyncDevice.syncedMemos(): List<Memo> = engine.performSync().settledMemos()

/** A sync that ends with questions and no failure. */
internal suspend fun SyncDevice.questions(): List<SyncConflict> {
  val conflicts = assertIs<SyncResult.Success>(engine.performSync()).conflicts
  assertNotEquals(emptyList(), conflicts)
  return conflicts
}

internal suspend fun SyncDevice.keepLocal(questions: List<SyncConflict>): SyncResult =
  engine.resolveConflicts(questions, ConflictChoice.KEEP_LOCAL)

internal suspend fun SyncDevice.keepServer(questions: List<SyncConflict>): SyncResult =
  engine.resolveConflicts(questions, ConflictChoice.KEEP_SERVER)

/** The memos of a sync that has nothing to ask. */
internal fun SyncResult.settledMemos(): List<Memo> {
  val result = assertIs<SyncResult.Success>(this)
  assertEquals(emptyList(), result.conflicts)
  return result.memos
}

/** The server stores the next POST or PATCH, its answer does not arrive, and the retries of this sync do not reach the server. */
internal suspend fun SyncDevice.loseAnswerAndEndSync(
  server: FakeMemosServer,
  meanwhile: suspend () -> Unit = {},
) {
  val loseAnswer =
    suspend {
      meanwhile()
      server.writeFailure = { RuntimeException("offline") }
      throw RuntimeException("answer lost")
    }
  server.beforeCreateReturns = loseAnswer
  server.beforeUpdateReturns = loseAnswer
  assertIs<SyncResult.Error>(engine.performSync())
  assertEquals(SyncOperationStatus.PENDING, queue.getAllOperations().first { it.isUnsent }.status)
  server.beforeCreateReturns = {}
  server.beforeUpdateReturns = {}
  server.writeFailure = { null }
  server.triedWrites.clear()
  server.acceptedWrites.clear()
}

/**
 * A device whose last sync ended with the refusal of [change]. After it the server takes everything again.
 * @param hasArrived a first try was stored by the server, its answer was lost, the retry was refused and the list after it not loaded
 */
internal suspend fun deviceWithRefused(
  server: FakeMemosServer,
  hasArrived: Boolean = false,
  change: suspend SyncDevice.() -> Unit,
): SyncDevice {
  val device = SyncDevice(server)
  device.syncedMemos()
  if (hasArrived) {
    server.loseAnswerAndRefuseRetry { server.listFailure = { RuntimeException("connection lost") } }
    device.change()
    assertIs<SyncResult.Error>(device.engine.performSync())
    server.listFailure = { null }
    server.forgetRefusals()
  } else {
    device.refusedAgain(server, change)
  }
  assertEquals(listOf(SyncOperationStatus.FAILED), device.statuses())
  return device
}

/** One more change of a device that waits for an answer already, refused by the next sync. */
internal suspend fun SyncDevice.refusedAgain(
  server: FakeMemosServer,
  change: suspend SyncDevice.() -> Unit,
) {
  change()
  server.refuse()
  syncedMemos()
  assertEquals(SyncOperationStatus.FAILED, statuses().last())
  server.forgetRefusals()
}

/** The server stores the next POST or PATCH, its answer does not arrive and the retry is refused. */
internal fun FakeMemosServer.loseAnswerAndRefuseRetry(meanwhile: suspend () -> Unit = {}) {
  val loseAnswer =
    suspend {
      beforeCreateReturns = {}
      beforeUpdateReturns = {}
      meanwhile()
      refuse(times = 1)
      throw RuntimeException("answer lost")
    }
  beforeCreateReturns = loseAnswer
  beforeUpdateReturns = loseAnswer
}

internal fun FakeMemosServer.forgetRefusals() {
  acceptAll()
  triedWrites.clear()
  acceptedWrites.clear()
}

internal suspend fun SyncDevice.statuses(): List<SyncOperationStatus> = queue.getAllOperations().map { it.status }

/** These texts are here and on the server and nothing is in the queue. It does not sync: that would send what was left waiting. */
internal suspend fun SyncDevice.assertSettledWith(
  server: FakeMemosServer,
  vararg texts: String,
) {
  assertEquals(texts.toList().sorted(), server.memos.map { it.content }.sorted())
  assertEquals(emptyList(), queue.getAllOperations())
  assertEquals(texts.toList().sorted(), memos.cachedMemos().map { it.content }.sorted())
}

internal fun FakeMemosServer.failSecondFetch() {
  beforeListReturns = { listFailure = { RuntimeException("connection lost") } }
}

internal val DAY = LocalDate(2026, 12, 30)
internal val NEXT_DAY = LocalDate(2026, 12, 31)

internal suspend fun SyncDevice.mark(
  habit: String,
  date: LocalDate = DAY,
) = habits(date, mapOf("#habits/$habit" to true), isDeleteConfirmed = false)

internal suspend fun SyncDevice.unmark(habit: String) = habits(DAY, mapOf("#habits/$habit" to false), isDeleteConfirmed = true)

internal fun dailyText(
  marks: String,
  date: LocalDate = DAY,
) = "#habits/daily $date\n\n" + marks.toList().joinToString("") { "#habits/$it\n" }

internal fun dailyMemo(marks: String) = memo("memos/daily", dailyText(marks))

internal fun memo(
  name: String,
  content: String,
) = Memo(name, content, createTime = SERVER_TIME, updateTime = SERVER_TIME)

/** The marks of every daily memo, "ab" for the habits a and b. */
internal fun List<Memo>.marks(): List<String> =
  filter { it.content.startsWith("#habits/daily") }.map { memo ->
    memo.content
      .lines()
      .drop(1)
      .filter { it.startsWith("#habits/") }
      .map { it.removePrefix("#habits/") }
      .sorted()
      .joinToString("")
  }

internal fun List<Memo>.texts(): Set<String> = map { it.content }.toSet()

internal fun List<Memo>.textsByName(): Map<String, String> = associate { it.name to it.content }

/** "CREATE", "UPDATE" or "DELETE" of each write. */
internal fun List<String>.kinds(): List<String> = map { it.substringBefore(' ') }
