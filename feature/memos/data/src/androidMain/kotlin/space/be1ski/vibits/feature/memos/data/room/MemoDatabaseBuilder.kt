package space.be1ski.vibits.feature.memos.data.room

import androidx.room.Room
import androidx.room.RoomDatabase
import space.be1ski.vibits.core.platform.app.AndroidContextHolder

internal actual fun memoDatabaseBuilder(): RoomDatabase.Builder<MemoDatabase> {
  check(AndroidContextHolder.isReady()) { "Cannot open memos.db: Android context is not ready" }
  return Room.databaseBuilder(AndroidContextHolder.context, MemoDatabase::class.java, "memos.db")
}
