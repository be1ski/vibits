package space.be1ski.vibits.feature.journal.data.platform

import space.be1ski.vibits.core.platform.storage.createKeyValueStore
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.WebDocuments

actual fun createDocuments(): Documents = WebDocuments(createKeyValueStore())
