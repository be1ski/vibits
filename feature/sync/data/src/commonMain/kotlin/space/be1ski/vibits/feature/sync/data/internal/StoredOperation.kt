package space.be1ski.vibits.feature.sync.data.internal

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import space.be1ski.vibits.feature.sync.domain.model.SyncOperation
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationStatus
import space.be1ski.vibits.feature.sync.domain.model.SyncOperationType
import kotlin.time.Instant

/**
 * A [SyncOperation] in the storage of the browser, without its ID, which is in the key.
 * The names of the fields and types and the letters of the status are in the browsers of the users: after a change of
 * one of them the app cannot read what it has stored before.
 * @property place in the queue; [createdAt] cannot give the order, it is the device clock, which can repeat or go back
 * @property createdAt in epoch milliseconds
 */
@Serializable
internal data class StoredOperation(
  @SerialName("place") val place: Long,
  @SerialName("type") val type: SyncOperationType,
  @SerialName("memoName") val memoName: String?,
  @SerialName("content") val content: String?,
  @SerialName("baseContent") val baseContent: String?,
  @SerialName("createdAt") val createdAt: Long,
  @Serializable(with = StatusLetterSerializer::class)
  @SerialName("status")
  val status: SyncOperationStatus,
) {
  constructor(operation: SyncOperation, place: Long) : this(
    place = place,
    type = operation.type,
    memoName = operation.memoName,
    content = operation.content,
    baseContent = operation.baseContent,
    createdAt = operation.createdAt.toEpochMilliseconds(),
    status = operation.status,
  )

  fun toOperation(id: String) =
    SyncOperation(
      id = id,
      type = type,
      memoName = memoName,
      content = content,
      baseContent = baseContent,
      createdAt = Instant.fromEpochMilliseconds(createdAt),
      status = status,
    )

  fun toValue(): String = Json.encodeToString(this)
}

/**
 * @return null for a damaged value, and for one with anything unknown in it: a newer version of the app wrote that
 */
internal fun readStoredOperation(value: String): StoredOperation? =
  runCatching { Json.decodeFromString<StoredOperation>(value) }.getOrNull()

/**
 * One letter each: a full storage has room for every change of the status, so that a sync can still empty it.
 */
internal object StatusLetterSerializer : KSerializer<SyncOperationStatus> {
  override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("StatusLetter", PrimitiveKind.STRING)

  override fun serialize(
    encoder: Encoder,
    value: SyncOperationStatus,
  ) = encoder.encodeString(value.letter)

  override fun deserialize(decoder: Decoder): SyncOperationStatus {
    val letter = decoder.decodeString()
    return SyncOperationStatus.entries.find { it.letter == letter } ?: throw SerializationException("Unknown status: $letter")
  }

  private val SyncOperationStatus.letter: String
    get() =
      when (this) {
        SyncOperationStatus.PENDING -> "P"
        SyncOperationStatus.IN_PROGRESS -> "I"
        SyncOperationStatus.FAILED -> "F"
        SyncOperationStatus.TOO_LONG -> "L"
        SyncOperationStatus.SYNCED -> "S"
      }
}
