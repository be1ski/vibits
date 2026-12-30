package space.be1ski.vibits.feature.memos.domain.model

import kotlinx.datetime.LocalDate

private val DAILY_MARKERS = listOf(PostTags.HABITS_DAILY, PostTags.DAILY)
private val CONFIG_MARKERS = listOf(PostTags.HABITS_CONFIG, PostTags.HABITS_CONFIG_ALT)
private val LINE_BREAKS = charArrayOf('\n', '\r')
private val HEADER_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}\\b")

/**
 * Service header of a habits memo: a marker that starts the first non-blank line and ends at whitespace.
 * Only the header decides the memo type; tags below it are habit tags, even `#habits/daily` or `#habits/config`.
 * A daily marker without a valid date after it is not a header: such a memo is a regular note.
 */
sealed interface MemoHeader {
  /** Content after the header: the habit tags of a daily memo, the habit lines of a config memo. */
  val body: String

  /** [marker] is the matched `#habits/daily` or `#daily` as spelled in [PostTags]; [date] follows it on the same line. */
  data class Daily(
    val marker: String,
    val date: LocalDate,
    override val body: String,
  ) : MemoHeader

  /** `#habits/config` or `#habits_config`; the rest of the header line is not part of the body. */
  data class Config(
    override val body: String,
  ) : MemoHeader

  companion object {
    fun parse(content: String): MemoHeader? {
      val start = content.indexOfFirst { !it.isWhitespace() }
      if (start < 0) return null
      val end = (start until content.length).firstOrNull { content[it].isWhitespace() } ?: content.length
      val marker = content.substring(start, end)
      val dailyMarker = DAILY_MARKERS.firstOrNull { it.equals(marker, ignoreCase = true) }
      return when {
        dailyMarker != null -> {
          val afterMarker = content.substring(end)
          parseHeaderDate(afterMarker.substring(0, afterMarker.lineEnd()))
            ?.let { date -> Daily(marker = dailyMarker, date = date, body = afterMarker) }
        }
        CONFIG_MARKERS.any { it.equals(marker, ignoreCase = true) } ->
          Config(body = content.substring(end).let { it.substring(it.lineEnd()) })
        else -> null
      }
    }
  }
}

private fun String.lineEnd(): Int = indexOfAny(LINE_BREAKS).takeIf { it >= 0 } ?: length

private fun parseHeaderDate(lineAfterMarker: String): LocalDate? =
  HEADER_DATE_REGEX.find(lineAfterMarker.trimStart())?.let { LocalDate.Formats.ISO.parseOrNull(it.value) }
