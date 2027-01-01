package space.be1ski.vibits.core.platform.storage

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.posix.ENOENT
import platform.posix.errno
import platform.posix.unlink

@OptIn(ExperimentalForeignApi::class)
actual fun deleteOldStores() {
  val documents = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true).firstOrNull() as? String
  if (documents != null) {
    OLD_DATABASE_FILES.forEach { name ->
      deleteOld(name) { check(unlink("$documents/$name") == 0 || errno == ENOENT) { "errno $errno" } }
    }
  }
  (OLD_SETTINGS_KEYS + listOf("base_url", "token", "app_mode")).forEach { key ->
    deleteOld(key) { NSUserDefaults.standardUserDefaults.removeObjectForKey(key) }
  }
}
