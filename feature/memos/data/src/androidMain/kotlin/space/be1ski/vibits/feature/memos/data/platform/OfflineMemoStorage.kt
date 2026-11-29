package space.be1ski.vibits.feature.memos.data.platform

import android.os.Environment
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.feature.memos.data.internal.decodeOfflineMemos
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempFile

actual fun createOfflineMemoStorage(): OfflineMemoStorage = AndroidOfflineMemoStorage()

private class AndroidOfflineMemoStorage : OfflineMemoStorage {
  private val fileName = "memos.json"

  @OptIn(ExperimentalSerializationApi::class)
  private val json =
    Json {
      ignoreUnknownKeys = true
      prettyPrint = true
      exceptionsWithDebugInfo = false
    }

  override fun load(): OfflineMemosFileDto {
    val file = requireFile()
    if (Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
      return OfflineMemosFileDto()
    }
    return json.decodeOfflineMemos(Files.newBufferedReader(file.toPath(), Charsets.UTF_8).use { it.readText() })
  }

  override fun save(data: OfflineMemosFileDto) {
    val file = requireFile().resolveSymbolicLink()
    file.parentFile?.mkdirs()
    val tempFile = createTempFile(file.parentFile?.toPath(), "memos", ".tmp").toFile()
    runCatching {
      tempFile.writeText(json.encodeToString(OfflineMemosFileDto.serializer(), data))
      Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }.onFailure { tempFile.delete() }
      .getOrThrow()
  }

  private fun File.resolveSymbolicLink(): File = if (Files.isSymbolicLink(toPath())) toPath().toRealPath().toFile() else this

  private fun requireFile(): File {
    check(AndroidContextHolder.isReady()) { "Android context is not ready" }
    val documentsDir =
      checkNotNull(AndroidContextHolder.context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)) {
        "External documents directory is unavailable"
      }
    return File(documentsDir, fileName)
  }
}
