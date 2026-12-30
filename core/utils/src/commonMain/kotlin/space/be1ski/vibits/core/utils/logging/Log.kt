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
      if (throwable != null) {
        "$message: ${throwable.logName()}: ${throwable.message}"
      } else {
        message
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

/**
 * Masks a URL for safe logging, truncating to the specified length.
 */
fun String.maskUrl(maxLength: Int = DEFAULT_URL_MAX_LENGTH): String {
  return take(maxLength) + if (length > maxLength) "..." else ""
}
