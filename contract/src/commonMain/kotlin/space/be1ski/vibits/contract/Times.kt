package space.be1ski.vibits.contract

import kotlinx.datetime.LocalDate
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.format
import kotlinx.datetime.format.DateTimeComponents
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlin.time.Instant

private val MOMENT_SHAPE = Regex("""\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(Z|[+-]\d\d:\d\d)""")
private val DATE_SHAPE = Regex("""\d{4}-\d\d-\d\d""")

/** A moment with whole seconds. Two of them are equal when they are the same second, whatever their [offset]. */
@Serializable(with = MomentSerializer::class)
class Moment(
  val instant: Instant,
  val offset: UtcOffset = UtcOffset.ZERO,
) : Comparable<Moment> {
  init {
    require(instant.nanosecondsOfSecond == 0) { "A moment has whole seconds" }
  }

  override fun equals(other: Any?): Boolean = other is Moment && instant == other.instant

  override fun hashCode(): Int = instant.hashCode()

  override fun compareTo(other: Moment): Int = instant.compareTo(other.instant)

  override fun toString(): String = instant.format(DateTimeComponents.Formats.ISO_DATE_TIME_OFFSET, offset)

  companion object {
    /** Null also when the year in UTC has more than four digits or is negative: answers are in UTC and could not be read back. */
    fun parseOrNull(text: String): Moment? {
      val offset =
        MOMENT_SHAPE
          .matchEntire(text)
          ?.groupValues
          ?.get(1)
          ?.let(UtcOffset.Formats.ISO::parseOrNull)
      val instant = Instant.parseOrNull(text)?.takeIf { MOMENT_SHAPE.matches(it.toString()) }
      return if (offset == null || instant == null) null else Moment(instant, offset)
    }
  }
}

/** The date of a command or of a parameter: `YYYY-MM-DD` and nothing else. */
fun parseDateOrNull(text: String): LocalDate? = text.takeIf(DATE_SHAPE::matches)?.let(LocalDate.Formats.ISO::parseOrNull)

typealias Date =
  @Serializable(with = DateSerializer::class)
  LocalDate

internal object MomentSerializer : KSerializer<Moment> {
  override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("space.be1ski.vibits.contract.Moment", PrimitiveKind.STRING)

  override fun serialize(
    encoder: Encoder,
    value: Moment,
  ) = encoder.encodeString(value.toString())

  override fun deserialize(decoder: Decoder): Moment =
    Moment.parseOrNull(decoder.decodeString()) ?: throw SerializationException("A moment has the form 2027-01-05T08:00:00Z")
}

internal object DateSerializer : KSerializer<LocalDate> {
  override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("space.be1ski.vibits.contract.Date", PrimitiveKind.STRING)

  override fun serialize(
    encoder: Encoder,
    value: LocalDate,
  ) = encoder.encodeString(value.toString())

  override fun deserialize(decoder: Decoder): LocalDate =
    parseDateOrNull(decoder.decodeString()) ?: throw SerializationException("A date has the form 2027-01-05")
}
