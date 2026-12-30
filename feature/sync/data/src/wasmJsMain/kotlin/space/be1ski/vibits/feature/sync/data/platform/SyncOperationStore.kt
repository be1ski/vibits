package space.be1ski.vibits.feature.sync.data.platform

import space.be1ski.vibits.feature.sync.data.internal.BrowserSyncOperationStore
import space.be1ski.vibits.feature.sync.data.internal.pageStorage

actual fun createSyncOperationStore(): SyncOperationStore = BrowserSyncOperationStore(pageStorage)
