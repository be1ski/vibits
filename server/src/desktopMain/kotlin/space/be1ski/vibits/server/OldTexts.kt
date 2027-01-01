package space.be1ski.vibits.server

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.datetime.yearMonth
import kotlinx.serialization.json.JsonObjectBuilder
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
    keyName: String,
    command: String,
    writes: List<Write>,
  ) {
    val at = Instant.fromEpochSeconds(clock.now().epochSeconds)
    // The line feed comes first, so that a line that was cut off spoils only itself.
    val lines = writes.joinToString("") { "\n" + line(at, keyName, command, it) }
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
    keyName: String,
    command: String,
    write: Write,
  ): String =
    buildJsonObject {
      put("at", at.toString())
      put("key", keyName)
      put("command", command)
      when (write) {
        is Write.Create -> putMemo(write.id, write.createTime, before = null, after = write.content)
        is Write.Edit -> putMemo(write.record.id, write.record.createTime, before = write.record.content, after = write.content)
        is Write.Delete -> putMemo(write.record.id, write.record.createTime, before = write.record.content, after = null)
      }
    }.toString()

  private fun JsonObjectBuilder.putMemo(
    id: String,
    createTime: Instant?,
    before: String?,
    after: String?,
  ) {
    put("memo", id)
    put("createTime", createTime?.toString())
    put("before", before)
    put("after", after)
  }
}
