package space.be1ski.vibits.feature.memos.data.room

import androidx.room.RoomDatabase

internal expect fun memoDatabaseBuilder(): RoomDatabase.Builder<MemoDatabase>
