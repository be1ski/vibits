package space.be1ski.vibits.feature.memos.data.internal

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecodingException
import space.be1ski.vibits.feature.memos.data.offline.OfflineMemosFileDto

private val offsetInMessage = Regex("""at offset (\d+)""")
private val emptyObject = Regex("""[ \t\r\n]*\{[ \t\r\n]*\}[ \t\r\n]*""")

internal fun Json.decodeOfflineMemos(content: String): OfflineMemosFileDto =
  try {
    // Versions up to 1.8.1 write an empty list as {}: who deleted the last memo or reset the app has such a file.
    if (emptyObject.matches(content)) OfflineMemosFileDto() else decodeFromString<OfflineMemosFileDto>(content)
  } catch (e: SerializationException) {
    throw e.withoutInput()
  }

@OptIn(ExperimentalSerializationApi::class)
internal fun SerializationException.withoutInput(): SerializationException {
  val offset =
    (this as? JsonDecodingException)?.offset?.takeIf { it >= 0 }
      ?: offsetInMessage
        .find(message.orEmpty())
        ?.groupValues
        ?.get(1)
        ?.toIntOrNull()
  return SerializationException(
    if (offset == null) "Offline storage cannot be decoded" else "Offline storage cannot be decoded at offset $offset",
  )
}
