package space.be1ski.vibits.feature.sync.data.platform

import space.be1ski.vibits.feature.memos.data.room.memoDatabase
import space.be1ski.vibits.feature.sync.data.room.RoomLocalTransaction

actual fun createLocalTransaction(): LocalTransaction = RoomLocalTransaction { memoDatabase }
