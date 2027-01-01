package space.be1ski.vibits.core.platform.storage

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.readBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask
import platform.Foundation.dataWithContentsOfFile
import platform.posix.ENOENT
import platform.posix.F_OK
import platform.posix.access
import platform.posix.errno

actual fun createOldOfflineData(): OldOfflineData = IosOldOfflineData()

@OptIn(ExperimentalForeignApi::class)
private class IosOldOfflineData : OldOfflineData {
  override suspend fun isThere(): Boolean? =
    withContext(Dispatchers.IO) {
      val path = pathOrNull()
      when {
        path == null -> null
        access(path, F_OK) == 0 -> true
        errno == ENOENT -> false
        else -> null
      }
    }

  override suspend fun text(): String =
    withContext(Dispatchers.IO) {
      val path = checkNotNull(pathOrNull()) { "The folder for documents is not available" }
      val data = checkNotNull(NSData.dataWithContentsOfFile(path)) { "The file does not open" }
      val bytes = data.bytes?.readBytes(data.length.toInt()) ?: ByteArray(0)
      bytes.decodeToString(throwOnInvalidSequence = true)
    }

  private fun pathOrNull(): String? {
    val folders = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
    return (folders.firstOrNull() as? String)?.let { "$it/memos.json" }
  }
}
