package space.be1ski.vibits.core.utils.logging

import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZoneContext
import kotlinx.datetime.toLocalDateTime
import space.be1ski.vibits.core.platform.logging.LogLevel
import space.be1ski.vibits.core.platform.logging.platformLog
import kotlin.time.Clock

/**
 * Thread-safe in-memory log storage for debugging.
 */
object Log : SynchronizedObject() {
  private const val MAX_LOGS = 500

  private val _logs = mutableListOf<LogEntry>()
  val logs: List<LogEntry>
    get() = synchronized(this) { _logs.toList() }

  fun d(
    tag: String,
    message: String,
  ) {
    record(LogLevel.DEBUG, tag, message)
  }

  fun i(
    tag: String,
    message: String,
  ) {
    record(LogLevel.INFO, tag, message)
  }

  fun w(
    tag: String,
    message: String,
  ) {
    record(LogLevel.WARN, tag, message)
  }

  fun e(
    tag: String,
    message: String,
    throwable: Throwable? = null,
  ) {
    val fullMessage =
      when (throwable) {
        null -> message
        is LogSafeMessage -> "$message: ${throwable.logName()}: ${throwable.message}"
        else -> "$message: ${throwable.logName()}"
      }
    record(LogLevel.ERROR, tag, fullMessage)
  }

  private fun record(
    level: LogLevel,
    tag: String,
    message: String,
  ) {
    val timestamp =
      Clock.System
        .now()
        .toLocalDateTime(TimeZoneContext.System.currentTimeZone())
    val entry = LogEntry(timestamp, level, tag, message)

    synchronized(this) {
      _logs.add(0, entry)
      while (_logs.size > MAX_LOGS) {
        _logs.removeLastOrNull()
      }
    }

    platformLog(level, tag, message)
  }

  fun clear() {
    synchronized(this) {
      _logs.clear()
    }
  }

  fun export(): String =
    synchronized(this) {
      _logs.asReversed().joinToString("\n") { entry ->
        "${entry.timestamp} ${entry.level.name.first()}/${entry.tag}: ${entry.message}"
      }
    }
}

data class LogEntry(
  val timestamp: LocalDateTime,
  val level: LogLevel,
  val tag: String,
  val message: String,
)

/**
 * The class name of an exception for the log. The Android release keeps these names, see `proguard-rules.pro`;
 * the name of any other class is obfuscated there.
 */
fun Throwable.logName(): String? = this::class.simpleName

private const val DEFAULT_URL_MAX_LENGTH = 50
private const val QUERY_OR_FRAGMENT = "?#"
private val WEB_SCHEMES = listOf("https://", "http://")

/**
 * Masks a URL for safe logging: drops the user, the password, the query and the fragment, then truncates to the
 * specified length. A password can hold any character, so everything up to the last `@` goes, except for a scheme of the
 * web. With a `?` or `#` before that `@` it is unknown where the host is, and only the scheme is left.
 */
fun String.maskUrl(maxLength: Int = DEFAULT_URL_MAX_LENGTH): String {
  val scheme = WEB_SCHEMES.find { startsWith(it, ignoreCase = true) }.orEmpty()
  val lastAt = lastIndexOf('@')
  val address =
    when {
      indexOfFirst { it in QUERY_OR_FRAGMENT } in 0..<lastAt -> "$scheme..."
      lastAt >= 0 -> scheme + substring(lastAt + 1)
      else -> this
    }.takeWhile { it !in QUERY_OR_FRAGMENT }
  return address.take(maxLength) + if (address.length > maxLength) "..." else ""
}
