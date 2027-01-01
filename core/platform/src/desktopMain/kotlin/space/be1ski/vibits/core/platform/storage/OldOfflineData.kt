package space.be1ski.vibits.core.platform.storage

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.Paths

actual fun createOldOfflineData(): OldOfflineData = DesktopOldOfflineData()

private class DesktopOldOfflineData : OldOfflineData {
  private val file: Path get() = Paths.get(DesktopStoragePaths.offlineMemosPath())

  override suspend fun isThere(): Boolean? =
    withContext(Dispatchers.IO) {
      when {
        Files.exists(file, LinkOption.NOFOLLOW_LINKS) -> true
        Files.notExists(file, LinkOption.NOFOLLOW_LINKS) -> false
        else -> null
      }
    }

  override suspend fun text(): String =
    withContext(Dispatchers.IO) { Files.readAllBytes(file).decodeToString(throwOnInvalidSequence = true) }
}
