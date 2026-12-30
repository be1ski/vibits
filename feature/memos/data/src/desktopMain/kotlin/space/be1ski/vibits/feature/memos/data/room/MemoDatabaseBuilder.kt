package space.be1ski.vibits.feature.memos.data.room

import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths

internal actual fun memoDatabaseBuilder(): RoomDatabase.Builder<MemoDatabase> =
  Room
    .databaseBuilder<MemoDatabase>(
      name = DesktopStoragePaths.databasePath(),
      factory = MemoDatabaseConstructor::initialize,
    ).setDriver(BundledSQLiteDriver())
