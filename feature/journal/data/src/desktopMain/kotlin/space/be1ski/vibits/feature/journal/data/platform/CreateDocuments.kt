package space.be1ski.vibits.feature.journal.data.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.app.DesktopStoragePaths
import space.be1ski.vibits.feature.journal.data.DocumentName
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.storedName
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.Phaser

/**
 * The writes that were asked for, and as the first party the process: whoever ends it, it waits for them. A write leaves this on the
 * thread of the disk, because the one its coroutine goes on in can be the one that ends the process.
 */
private val writes = Phaser(1).also { Runtime.getRuntime().addShutdownHook(Thread { it.arriveAndAwaitAdvance() }) }

actual fun createDocuments(): Documents = FileDocuments(DesktopStoragePaths.appDataDir())

internal class FileDocuments(
  private val folder: Path,
) : Documents {
  private val DocumentName.file: Path get() = folder.resolve("$storedName.json")

  /** A crash or a failure leaves it behind, until the next write or deletion. */
  private val DocumentName.newFile: Path get() = folder.resolve("$storedName.json.tmp")

  override suspend fun read(name: DocumentName): String? =
    withContext(Dispatchers.IO) {
      try {
        Files.readAllBytes(name.file).decodeToString(throwOnInvalidSequence = true)
      } catch (_: NoSuchFileException) {
        null
      }
    }

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    val bytes = ByteBuffer.wrap(text.encodeToByteArray(throwOnInvalidSequence = true))
    writes.register()
    // Cancelled before it begins, it would never leave
    withContext(NonCancellable + Dispatchers.IO) {
      try {
        Files.createDirectories(folder)
        FileChannel
          .open(name.newFile, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)
          .use { channel ->
            while (bytes.hasRemaining()) channel.write(bytes)
            // Renamed before it is on the disk, a power cut would leave an empty file under the right name
            channel.force(true)
          }
        Files.move(name.newFile, name.file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
      } finally {
        writes.arriveAndDeregister()
      }
    }
  }

  override suspend fun delete(name: DocumentName) {
    withContext(Dispatchers.IO) {
      Files.deleteIfExists(name.newFile)
      Files.deleteIfExists(name.file)
    }
  }
}
