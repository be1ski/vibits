package space.be1ski.vibits.desktop

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

private val RETRY_DELAY = 50.milliseconds

/** Held until the process ends. Without this reference the garbage collector would close the file, and the lock with it. */
private var heldLock: FileLock? = null

/**
 * Takes [folder] for this process, or returns false if another one still works on it after [patience]. An app that
 * restarts itself starts the new process first and ends after that.
 */
internal fun lockDataFolder(
  folder: Path,
  patience: Duration,
): Boolean {
  val channel = FileChannel.open(folder.resolve("vibits.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
  val deadline = TimeSource.Monotonic.markNow() + patience
  var lock = channel.tryLock()
  while (lock == null && deadline.hasNotPassedNow()) {
    Thread.sleep(RETRY_DELAY.inWholeMilliseconds)
    lock = channel.tryLock()
  }
  if (lock == null) channel.close()
  heldLock = lock
  return lock != null
}
