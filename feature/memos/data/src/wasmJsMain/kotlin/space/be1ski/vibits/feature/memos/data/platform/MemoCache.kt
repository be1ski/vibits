package space.be1ski.vibits.feature.memos.data.platform

import space.be1ski.vibits.feature.memos.data.internal.InMemoryMemoCache
import space.be1ski.vibits.feature.memos.domain.repository.MemoCache

/** One per page: a failed write to the queue puts the list back in the same cache that the app reads. */
val pageMemoCache: MemoCache = InMemoryMemoCache()

actual fun createMemoCache(): MemoCache = pageMemoCache
