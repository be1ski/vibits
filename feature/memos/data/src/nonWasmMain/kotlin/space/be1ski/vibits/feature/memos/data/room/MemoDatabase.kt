package space.be1ski.vibits.feature.memos.data.room

import androidx.room.ConstructedBy
import androidx.room.Database
import androidx.room.RoomDatabase
import space.be1ski.vibits.feature.memos.data.room.sync.SyncOperationDao
import space.be1ski.vibits.feature.memos.data.room.sync.SyncOperationEntity

@Database(
  entities = [MemoEntity::class, SyncOperationEntity::class],
  version = 4,
  exportSchema = true,
)
@ConstructedBy(MemoDatabaseConstructor::class)
abstract class MemoDatabase : RoomDatabase() {
  abstract fun memoDao(): MemoDao

  abstract fun syncOperationDao(): SyncOperationDao
}

val memoDatabase: MemoDatabase by lazy { memoDatabaseBuilder().buildWithMigrations() }

internal fun RoomDatabase.Builder<MemoDatabase>.buildWithMigrations(): MemoDatabase =
  addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
