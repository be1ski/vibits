package space.be1ski.vibits.core.platform.storage

import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import java.nio.file.Files

actual fun deleteOldStores() {
  if (!AndroidContextHolder.isReady()) return
  val context = AndroidContextHolder.context
  OLD_DATABASE_FILES.forEach { name ->
    deleteOld(name) { Files.deleteIfExists(context.getDatabasePath(name).toPath()) }
  }
  // The open helper of SQLite keeps its lock file here and not beside the database
  deleteOld("memos.db.lck") { Files.deleteIfExists(context.cacheDir.resolve("memos.db.lck").toPath()) }
  listOf("memos_prefs", "memos_credentials", "memos_app_mode").forEach { name ->
    deleteOld(name) { check(context.deleteSharedPreferences(name)) { "the file is still there" } }
  }
}
