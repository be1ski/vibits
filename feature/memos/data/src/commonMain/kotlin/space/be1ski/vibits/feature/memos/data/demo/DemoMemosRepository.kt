package space.be1ski.vibits.feature.memos.data.demo

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Inject
@SingleIn(AppScope::class)
class DemoMemosRepository : MemosRepository {
  private val memos = mutableListOf<Memo>()
  private var initialized = false

  fun reset() {
    memos.clear()
    memos.addAll(DemoDataGenerator.generateDemoMemos())
    initialized = true
  }

  private fun ensureInitialized() {
    if (!initialized) {
      reset()
    }
  }

  override suspend fun listMemos(): List<Memo> {
    ensureInitialized()
    return memos.toList()
  }

  override suspend fun cachedMemos(): List<Memo> {
    ensureInitialized()
    return memos.toList()
  }

  override suspend fun updateMemo(
    memo: Memo,
    content: String,
  ): Memo {
    ensureInitialized()
    val now = Clock.System.now()
    val index = memos.indexOfFirst { it.name == memo.name }
    return if (index >= 0) {
      val updated = memos[index].copy(content = content, updateTime = now)
      memos[index] = updated
      updated
    } else {
      val added = Memo(name = memo.name, content = content, createTime = now, updateTime = now)
      memos.add(0, added)
      added
    }
  }

  @OptIn(ExperimentalUuidApi::class)
  override suspend fun createMemo(content: String): Memo {
    ensureInitialized()
    val now = Clock.System.now()
    val name = "memos/demo_${now.toEpochMilliseconds()}_${Uuid.random()}"
    val memo =
      Memo(
        name = name,
        content = content,
        createTime = now,
        updateTime = now,
      )
    memos.add(0, memo)
    return memo
  }

  override suspend fun deleteMemo(memo: Memo): String {
    ensureInitialized()
    memos.removeAll { it.name == memo.name }
    return memo.name
  }
}
