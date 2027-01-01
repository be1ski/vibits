package space.be1ski.vibits.core.platform.storage

import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path

actual fun createOldOfflineData(): OldOfflineData = AndroidOldOfflineData()

private class AndroidOldOfflineData : OldOfflineData {
  override suspend fun isThere(): Boolean? =
    withContext(Dispatchers.IO) {
      val file = fileOrNull()
      when {
        file == null -> null
        Files.exists(file, LinkOption.NOFOLLOW_LINKS) -> true
        Files.notExists(file, LinkOption.NOFOLLOW_LINKS) -> false
        else -> null
      }
    }

  override suspend fun text(): String =
    withContext(Dispatchers.IO) {
      val file = checkNotNull(fileOrNull()) { "The folder for documents is not available" }
      Files.readAllBytes(file).decodeToString(throwOnInvalidSequence = true)
    }

  /** Null while the shared storage of the device is not mounted. */
  private fun fileOrNull(): Path? {
    if (!AndroidContextHolder.isReady()) return null
    val documents = AndroidContextHolder.context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
    return documents?.resolve("memos.json")?.toPath()
  }
}
