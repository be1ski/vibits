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
private const val NOT_FOUND = 404

/**
 * Memos 26.11.3 as MemosApi shows it: a content update leaves updateTime as it is, a delete of a missing memo succeeds.
 * A write is described as "CREATE text", "UPDATE name text" or "DELETE name". A `before…Returns` hook runs once.
 * [requests] has the credentials of every request, the failed ones included.
 */
internal class FakeMemosServer(
  vararg memos: Memo,
) : MemosRemoteSource {
  val memos = memos.toMutableList()
  val requests = mutableListOf<Credentials>()
  val acceptedWrites = mutableListOf<String>()
  var listFailure: () -> Exception? = { null }
  var writeFailure: (String) -> Exception? = { null }
  var beforeListReturns: suspend () -> Unit = {}
  var beforeCreateReturns: suspend () -> Unit = {}
  var beforeUpdateReturns: suspend () -> Unit = {}
  private var createdMemos = 0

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
    content: String,
  ): Memo {
    requests += credentials
    accept("CREATE $content")
    createdMemos += 1
    val memo = Memo("memos/new-$createdMemos", content, createTime = SERVER_TIME, updateTime = SERVER_TIME)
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
    val index = memos.indexOfFirst { it.name == name }
    if (index < 0) throw MemosHttpException(NOT_FOUND)
    accept("UPDATE $name $content")
    val memo = memos[index].copy(content = content)
    memos[index] = memo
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
  }

  private fun accept(write: String) {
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
