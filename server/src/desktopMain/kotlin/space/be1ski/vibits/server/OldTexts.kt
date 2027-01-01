package space.be1ski.vibits.server

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import space.be1ski.vibits.contract.ApiError
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.READ
import java.nio.file.attribute.PosixFilePermissions
import kotlin.time.Clock
import kotlin.time.Instant

private val ONLY_THE_OWNER = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))

/** The texts that writes replace, one file for each month: Memos keeps none, so a mistake could not be taken back. */
internal class OldTexts(
  private val folder: Path,
  private val clock: Clock,
  private val force: (FileChannel) -> Unit = { it.force(true) },
) {
  /** Returns when the lines are on the disk. */
  fun keep(
    key: String,
    command: String,
    writes: List<Write>,
  ) {
    val at = Instant.fromEpochSeconds(clock.now().epochSeconds)
    // The line feed comes first, so that a line that was cut off spoils only itself.
    val lines = writes.joinToString("") { "\n" + line(at, key, command, it) }
    val file = folder.resolve("${at.toLocalDateTime(TimeZone.UTC).date.yearMonth}.jsonl")
    try {
      FileChannel.open(file, setOf(CREATE, APPEND), ONLY_THE_OWNER).use { channel ->
        val bytes = ByteBuffer.wrap(lines.encodeToByteArray())
        while (bytes.hasRemaining()) channel.write(bytes)
        force(channel)
      }
      // The name of a new file is in the folder, which goes to the disk by itself.
      FileChannel.open(folder, READ).use(force)
    } catch (_: IOException) {
      throw Refusal(ApiError.Unavailable("The server cannot keep the old text", "disk"), "the file of old texts cannot be written")
    }
  }

  private fun line(
    at: Instant,
    key: String,
    command: String,
    write: Write,
  ): String {
    val record =
      when (write) {
        is Write.Create -> null
        is Write.Edit -> write.record
        is Write.Delete -> write.record
      }
    val made = write as? Write.Create
    return buildJsonObject {
      put("at", at.toString())
      put("key", key)
      put("command", command)
      put("memo", record?.id ?: made?.id)
      put("createTime", (record?.createTime ?: made?.createTime)?.toString())
      put("before", record?.content)
      put("after", made?.content ?: (write as? Write.Edit)?.content)
    }.toString()
  }
}
