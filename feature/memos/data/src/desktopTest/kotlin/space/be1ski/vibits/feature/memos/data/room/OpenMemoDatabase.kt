package space.be1ski.vibits.feature.memos.data.room

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File

internal fun openMemoDatabase(file: File): MemoDatabase =
  Room
    .databaseBuilder<MemoDatabase>(name = file.path, factory = MemoDatabaseConstructor::initialize)
    .setDriver(BundledSQLiteDriver())
    .buildWithMigrations()
