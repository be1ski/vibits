package space.be1ski.vibits.feature.journal.data.platform

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import space.be1ski.vibits.core.platform.app.AndroidContextHolder
import space.be1ski.vibits.feature.journal.data.DocumentName
import space.be1ski.vibits.feature.journal.data.Documents
import space.be1ski.vibits.feature.journal.data.storedName
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption

actual fun createDocuments(): Documents = FileDocuments(AndroidContextHolder.context.filesDir)

private class FileDocuments(
  private val folder: File,
) : Documents {
  private val DocumentName.file: File get() = File(folder, "$storedName.json")

  /** A crash can leave it behind, with everything the person wrote in it. */
  private val DocumentName.newFile: File get() = File(folder, "$storedName.json.tmp")

  override suspend fun read(name: DocumentName): String? =
    withContext(Dispatchers.IO) {
      try {
        Files.readAllBytes(name.file.toPath()).decodeToString(throwOnInvalidSequence = true)
      } catch (_: NoSuchFileException) {
        null
      }
    }

  override suspend fun write(
    name: DocumentName,
    text: String,
  ) {
    val bytes = text.encodeToByteArray(throwOnInvalidSequence = true)
    withContext(Dispatchers.IO) {
      Files.createDirectories(folder.toPath())
      try {
        FileOutputStream(name.newFile).use {
          it.write(bytes)
          // Renamed before it is on the disk, a power cut would leave an empty file under the right name
          it.fd.sync()
        }
        Files.move(
          name.newFile.toPath(),
          name.file.toPath(),
          StandardCopyOption.ATOMIC_MOVE,
          StandardCopyOption.REPLACE_EXISTING,
        )
      } finally {
        Files.deleteIfExists(name.newFile.toPath())
      }
    }
  }

  override suspend fun delete(name: DocumentName) {
    withContext(Dispatchers.IO) {
      Files.deleteIfExists(name.newFile.toPath())
      Files.deleteIfExists(name.file.toPath())
    }
  }
}
