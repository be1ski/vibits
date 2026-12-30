package space.be1ski.vibits.feature.memos.data.room

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUserDomainMask

internal actual fun memoDatabaseBuilder(): RoomDatabase.Builder<MemoDatabase> =
  Room
    .databaseBuilder<MemoDatabase>(
      name = databasePath(),
      factory = MemoDatabaseConstructor::initialize,
    ).setDriver(BundledSQLiteDriver())

private fun databasePath(): String {
  val paths = NSSearchPathForDirectoriesInDomains(NSDocumentDirectory, NSUserDomainMask, true)
  val documentsDir = paths.firstOrNull() as? String ?: ""
  return "$documentsDir/memos.db"
}
