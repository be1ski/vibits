package space.be1ski.vibits.feature.memos.data.platform

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.memos.data.internal.decodeOfflineMemos
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Paths
import java.nio.file.StandardCopyOption
import kotlin.io.path.createTempFile

actual fun createOfflineMemoStorage(): OfflineMemoStorage = DesktopOfflineMemoStorage()

private class DesktopOfflineMemoStorage : OfflineMemoStorage {
  private val fileName = "memos.json"

  @OptIn(ExperimentalSerializationApi::class)
  private val json =
    Json {
      ignoreUnknownKeys = true
      prettyPrint = true
      exceptionsWithDebugInfo = false
    }

  override fun load(): OfflineMemosFileDto {
    val file = getFile()
    if (Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
      return OfflineMemosFileDto()
    }
    return json.decodeOfflineMemos(Files.newBufferedReader(file.toPath(), Charsets.UTF_8).use { it.readText() })
  }

  override fun save(data: OfflineMemosFileDto) {
    val file = getFile().resolveSymbolicLink()
    file.parentFile?.mkdirs()
    val tempFile = createTempFile(file.parentFile?.toPath(), "memos", ".tmp").toFile()
    runCatching {
      tempFile.writeText(json.encodeToString(OfflineMemosFileDto.serializer(), data))
      copyPosixPermissions(file, tempFile)
      Files.move(tempFile.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }.onFailure { tempFile.delete() }
      .getOrThrow()
  }

  private fun File.resolveSymbolicLink(): File = if (Files.isSymbolicLink(toPath())) toPath().toRealPath().toFile() else this

  private fun copyPosixPermissions(
    source: File,
    target: File,
  ) {
    val sourcePath = source.toPath()
    if (Files.exists(sourcePath) && "posix" in sourcePath.fileSystem.supportedFileAttributeViews()) {
      Files.setPosixFilePermissions(target.toPath(), Files.getPosixFilePermissions(sourcePath))
    }
  }

  private fun getFile(): File {
    val home = System.getProperty("user.home")
    val documentsDir = Paths.get(home, "Documents", "Vibits").toFile()
    return File(documentsDir, fileName)
  }
}
