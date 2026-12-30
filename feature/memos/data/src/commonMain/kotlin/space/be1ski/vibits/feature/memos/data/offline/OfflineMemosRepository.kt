package space.be1ski.vibits.feature.memos.data.offline

import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import space.be1ski.vibits.core.platform.di.AppScope
import space.be1ski.vibits.feature.memos.data.mapper.parseInstant
import space.be1ski.vibits.feature.memos.data.platform.OfflineMemoStorage
import space.be1ski.vibits.feature.memos.domain.model.Memo
import space.be1ski.vibits.feature.memos.domain.repository.MemosRepository
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

@Inject
@SingleIn(AppScope::class)
class OfflineMemosRepository(
  private val storage: OfflineMemoStorage,
) : MemosRepository {
  override suspend fun listMemos(): List<Memo> = loadMemos()

  override suspend fun cachedMemos(): List<Memo> = loadMemos()

  override suspend fun updateMemo(
    memo: Memo,
    content: String,
  ): Memo {
    val data = storage.load()
    // Deleted while its editor was open: the text the user saves is kept.
    val isDeleted = data.memos.none { it.name == memo.name }
    val storedMemos = if (isDeleted) data.memos + OfflineMemoDto(memo.name, createTime = memo.createTime?.toString()) else data.memos
    val now = Clock.System.now().toString()
    val updatedMemos = storedMemos.map { if (it.name == memo.name) it.copy(content = content, updateTime = now) else it }

    storage.save(data.copy(memos = updatedMemos))

    return toDomain(updatedMemos.first { it.name == memo.name })
  }

  @OptIn(ExperimentalUuidApi::class)
  override suspend fun createMemo(content: String): Memo {
    val data = storage.load()
    val now = Clock.System.now()
    val nowString = now.toString()
    val name = "memos/${now.toEpochMilliseconds()}_${Uuid.random()}"

    val newMemo =
      OfflineMemoDto(
        name = name,
        content = content,
        createTime = nowString,
        updateTime = nowString,
      )

    val updatedMemos = data.memos + newMemo
    storage.save(data.copy(memos = updatedMemos))

    return toDomain(newMemo)
  }

  override suspend fun deleteMemo(memo: Memo): String {
    val data = storage.load()
    val filteredMemos = data.memos.filter { it.name != memo.name }
    storage.save(data.copy(memos = filteredMemos))
    return memo.name
  }

  private fun loadMemos(): List<Memo> {
    val data = storage.load()
    return data.memos.map { toDomain(it) }
  }

  private fun toDomain(dto: OfflineMemoDto): Memo =
    Memo(
      name = dto.name,
      content = dto.content,
      createTime = parseInstant(dto.createTime),
      updateTime = parseInstant(dto.updateTime),
    )
}
