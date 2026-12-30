package space.be1ski.vibits.feature.sync.data

import space.be1ski.vibits.feature.auth.domain.model.Credentials
import space.be1ski.vibits.feature.auth.domain.repository.CredentialsRepository
import space.be1ski.vibits.feature.auth.domain.test.FakeCredentialsRepository
import space.be1ski.vibits.feature.habits.domain.usecase.SaveDailyHabitMemoUseCase
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.model.MemosHttpException
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemosPage
import space.be1ski.vibits.feature.memos.domain.repository.MemosRemoteSource
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import space.be1ski.vibits.feature.memos.domain.test.FakeMemoCache
import space.be1ski.vibits.feature.sync.domain.repository.SyncQueueRepository
import space.be1ski.vibits.feature.sync.domain.test.FakeSyncQueueRepository
import kotlin.time.Instant

internal val SERVER_TIME = Instant.parse("2026-12-01T00:00:00Z")
private const val BAD_REQUEST = 400
private const val NOT_FOUND = 404
private val VALID_NAME = Regex("memos/[a-zA-Z0-9]([a-zA-Z0-9-]{0,34}[a-zA-Z0-9])?")

/**
 * Memos 26.11.3 as MemosApi shows it: a content update leaves updateTime as it is, a delete of a missing memo succeeds,
 * a create of a known name changes nothing and one of an invalid name is refused, the dates of a new memo are cut to whole seconds.
 * A write is described as "CREATE text", "UPDATE name text" or "DELETE name". A `before…Returns` hook runs once.
 * [requests] has the credentials of every request, the failed ones included.
 */
internal class FakeMemosServer(
  vararg memos: Memo,
) : MemosRemoteSource {
  val memos = memos.toMutableList()

  /** Not in the list, but their names are taken, and a change of them is accepted. */
  val archived = mutableListOf<Memo>()
  val requests = mutableListOf<Credentials>()
  val acceptedWrites = mutableListOf<String>()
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
  ): Memo {
    requests += credentials
    val stored = listOf(memos, archived).find { list -> list.any { it.name == name } } ?: throw MemosHttpException(NOT_FOUND)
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
    accept("DELETE $name")
    memos.removeAll { it.name == name }
    archived.removeAll { it.name == name }
  }

  private suspend fun accept(write: String) {
    writeFailure(write)?.let { throw it }
    acceptedWrites += write
  }
}

/** One installation of the app in Online mode. A start of the app is `restarted().engine.performSync()`. */
internal class SyncDevice(
  private val server: MemosRemoteSource,
  val cache: MemoCache = FakeMemoCache(),
  val queue: SyncQueueRepository = FakeSyncQueueRepository(),
  localWrites: LocalWrites = LocalWrites(FakeLocalTransaction),
  val credentials: CredentialsRepository = FakeCredentialsRepository(Credentials("https://memos.example.com", "test-token")),
) {
  val offlineFirst = OfflineFirstMemosRepository(cache, queue, localWrites)
  val memos: MemosRepository =
    object : MemosRepository {
      override suspend fun listMemos(): List<Memo> = error("The start and Refresh are performSync()")

      override suspend fun cachedMemos(): List<Memo> = offlineFirst.getCachedMemos()

      override suspend fun updateMemo(
        name: String,
        content: String,
      ): Memo = offlineFirst.updateMemoLocally(name, content)

      override suspend fun createMemo(content: String): Memo = offlineFirst.createMemoLocally(content)

      override suspend fun deleteMemo(name: String) = offlineFirst.deleteMemoLocally(name)
    }
  val habits = SaveDailyHabitMemoUseCase(memos)
  val engine =
    SyncEngineImpl(
      memosRemoteSource = server,
      credentialsRepository = credentials,
      memoCache = cache,
      syncQueue = queue,
      localWrites = localWrites,
      offlineFirstRepository = offlineFirst,
    )

  fun restarted() = SyncDevice(server, cache, queue)
}
