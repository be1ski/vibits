package space.be1ski.vibits.feature.memos.data.platform

import space.be1ski.vibits.feature.memos.data.room.RoomMemoCache
import space.be1ski.vibits.feature.memos.data.room.memoDatabase
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache

actual fun createMemoCache(): MemoCache = RoomMemoCache { memoDatabase.memoDao() }
