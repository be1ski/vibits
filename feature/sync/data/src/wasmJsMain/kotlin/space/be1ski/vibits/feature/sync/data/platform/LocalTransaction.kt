package space.be1ski.vibits.feature.sync.data.platform

import space.be1ski.vibits.feature.memos.data.platform.pageMemoCache
import space.be1ski.vibits.feature.sync.data.internal.BrowserLocalTransaction
import space.be1ski.vibits.feature.sync.data.internal.pageStorage

actual fun createLocalTransaction(): LocalTransaction = BrowserLocalTransaction(pageStorage, pageMemoCache)
