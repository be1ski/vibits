package space.be1ski.vibits.feature.memos.domain.test

import kotlinx.coroutines.yield
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Keeps the memos and lists them like the database: by update time, the latest first, those without one at the end.
 *
 * @param stored Memos that are there before the first write, kept as they are
 */
class FakeStatefulMemosRepository(
  vararg stored: Memo,
) : MemosRepository {
  var memos: List<Memo> = stored.sortedByDescending { it.updateTime }
    private set

  /** Name of the memo whose update fails. */
  var failingUpdate: String? = null

  /** Name of the memo whose delete fails. */
  var failingDelete: String? = null
  var updateMemoCalls: Int = 0
    private set
  var createMemoCalls: Int = 0
    private set
  private var nextId = stored.size + 1

  override suspend fun listMemos(): List<Memo> = memos

  /** Suspends after the snapshot, so that writes without a lock overlap. */
  override suspend fun cachedMemos(): List<Memo> = listMemos().also { yield() }

  override suspend fun createMemo(content: String): Memo {
    createMemoCalls += 1
    val now = nextWriteTime()
    return store(Memo("memos/${nextId++}", content, createTime = now, updateTime = now))
  }

  /** A memo that is gone comes back, as in the local store. */
  override suspend fun updateMemo(
    memo: Memo,
    content: String,
  ): Memo {
    updateMemoCalls += 1
    if (memo.name == failingUpdate) error("Disk full")
    return store(memo.copy(content = content, updateTime = nextWriteTime()))
  }

  override suspend fun deleteMemo(memo: Memo): String {
    if (memo.name == failingDelete) error("Disk full")
    memos = memos.filter { it.name != memo.name }
    return memo.name
  }

  private fun store(memo: Memo): Memo {
    memos = listOf(memo) + memos.filter { it.name != memo.name }
    return memo
  }

  /** Later than every stored memo, also when the clock has not moved since the last write. */
  private fun nextWriteTime(): Instant {
    val latest = memos.firstOrNull()?.updateTime ?: Instant.DISTANT_PAST
    return maxOf(Clock.System.now(), latest + 1.milliseconds)
  }
}
