package space.be1ski.vibits.feature.memos.data.platform

import kotlinx.browser.localStorage
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.memos.data.internal.decodeOfflineMemos
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto

actual fun createOfflineMemoStorage(): OfflineMemoStorage = WasmOfflineMemoStorage()

private class WasmOfflineMemoStorage : OfflineMemoStorage {
  private val storageKey = "memos_offline_data"

  @OptIn(ExperimentalSerializationApi::class)
  private val json =
    Json {
      ignoreUnknownKeys = true
      prettyPrint = true
      exceptionsWithDebugInfo = false
    }

  override fun load(): OfflineMemosFileDto {
    val content = localStorage.getItem(storageKey) ?: return OfflineMemosFileDto()
    return json.decodeOfflineMemos(content)
  }

  override fun save(data: OfflineMemosFileDto) {
    val content = json.encodeToString(OfflineMemosFileDto.serializer(), data)
    localStorage.setItem(storageKey, content)
  }
}
