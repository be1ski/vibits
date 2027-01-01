package space.be1ski.vibits.server

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import space.be1ski.vibits.contract.ApiError
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.channels.NonReadableChannelException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.appendText
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.fileSize
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.time.Clock
import kotlin.time.Instant

private const val COMMAND = "e81b5f0c-2a47-4c6d-b3f9-5d0e7a9c1b33"
private const val THOUGHT = "41f7c2a8-9d3b-4e60-a1c5-7b8e2f6d0a94"

internal fun clockAt(now: String): Clock =
  object : Clock {
    override fun now() = Instant.parse(now)
  }

@OptIn(ExperimentalPathApi::class)
class OldTextsTest {
  private val folder: Path = createTempDirectory("old-texts")
  private val record = record(THOUGHT, "The river was high.\nAnd \"cold\".", Instant.parse("2027-01-05T17:20:00Z"))

  @AfterTest
  fun cleanUp() = folder.deleteRecursively()

  private fun keep(
    vararg writes: Write,
    now: String = "2027-01-05T17:21:03.987Z",
  ) = OldTexts(folder, clockAt(now)).keep("phone", COMMAND, writes.toList())

  private fun lines(month: String = "2027-01"): List<JsonElement> =
    folder
      .resolve("$month.jsonl")
      .readLines()
      .filter { it.isNotEmpty() }
      .map(Json::parseToJsonElement)

  private fun line(fields: String): JsonElement =
    Json.parseToJsonElement("""{"at": "2027-01-05T17:21:03Z", "key": "phone", "command": "$COMMAND", $fields}""")

  @Test
  fun `when a text is replaced then the line has both texts`() {
    keep(Write.Edit(record, "The river was low."))

    assertEquals(
      listOf(
        line(
          """"memo": "$THOUGHT", "createTime": "2027-01-05T17:20:00Z",
            "before": "The river was high.\nAnd \"cold\".", "after": "The river was low."""",
        ),
      ),
      lines(),
    )
  }

  @Test
  fun `when a record is made or deleted then what is not there is null`() {
    keep(
      Write.Create("a", "The river was high.", Instant.parse("2027-01-04T12:00:00Z")),
      Write.Create("b", "#habits/daily 2027-01-05", null),
      Write.Delete(record),
    )

    assertEquals(
      listOf(
        line(""""memo": "a", "createTime": "2027-01-04T12:00:00Z", "before": null, "after": "The river was high.""""),
        line(""""memo": "b", "createTime": null, "before": null, "after": "#habits/daily 2027-01-05""""),
        line(""""memo": "$THOUGHT", "createTime": "2027-01-05T17:20:00Z", "before": "The river was high.\nAnd \"cold\".", "after": null"""),
      ),
      lines(),
    )
  }

  @Test
  fun `when the month changes in UTC then a new file begins`() {
    keep(Write.Delete(record), now = "2027-01-31T23:59:59Z")
    keep(Write.Delete(record), now = "2027-02-01T00:00:00Z")

    assertEquals(listOf("2027-01.jsonl", "2027-02.jsonl"), Files.list(folder).use { files -> files.map { it.name }.sorted().toList() })
    assertEquals(listOf(1, 1), listOf(lines("2027-01").size, lines("2027-02").size))
  }

  @Test
  fun `when the last line was cut off then the next one is whole`() {
    keep(Write.Delete(record))
    folder.resolve("2027-01.jsonl").appendText("\n{\"at\": \"2027-01-05T17:2")
    keep(Write.Edit(record, "The river was low."))

    val lines = folder.resolve("2027-01.jsonl").readLines().filter { it.isNotEmpty() }

    assertEquals(3, lines.size)
    listOf(lines.first(), lines.last()).forEach { assertIs<JsonObject>(Json.parseToJsonElement(it)) }
  }

  @Test
  fun `when a file is made then its owner alone can read it`() {
    keep(Write.Delete(record))

    assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(folder.resolve("2027-01.jsonl"))))
  }

  @Test
  fun `when the file cannot be written then the disk is the reason`() {
    folder.deleteExisting()

    val refusal = assertFailsWith<Refusal> { keep(Write.Delete(record)) }

    assertEquals("disk", assertIs<ApiError.Unavailable>(refusal.error).reason)
  }

  @Test
  fun `when lines are kept then the file and then its folder go to the disk`() {
    val file = folder.resolve("2027-01.jsonl")
    val forced = mutableListOf<Pair<String, Long>>()

    OldTexts(folder, clockAt("2027-01-05T17:21:03Z")) {
      forced += kindOf(it) to file.fileSize()
    }.keep("phone", COMMAND, listOf(Write.Delete(record)))

    assertEquals(listOf("file" to file.fileSize(), "folder" to file.fileSize()), forced)
  }

  @Test
  fun `when the disk does not take the lines or the name of the file then that is the reason`() {
    listOf("file", "folder").forEach { kind ->
      val oldTexts = OldTexts(folder, clockAt("2027-01-05T17:21:03Z")) { if (kindOf(it) == kind) throw IOException("full") }

      val refusal = assertFailsWith<Refusal>(kind) { oldTexts.keep("phone", COMMAND, listOf(Write.Delete(record))) }

      assertEquals("disk", assertIs<ApiError.Unavailable>(refusal.error).reason)
    }
  }

  /** The channel of the file is open for writing alone; that of a folder is open for reading and still has nothing to read. */
  private fun kindOf(channel: FileChannel): String =
    try {
      "${channel.read(ByteBuffer.allocate(1))} bytes"
    } catch (_: NonReadableChannelException) {
      "file"
    } catch (_: IOException) {
      "folder"
    }

  @Test
  fun `when lines are kept then each begins with a line feed`() {
    keep(Write.Delete(record), Write.Delete(record))

    val text = folder.resolve("2027-01.jsonl").readText()

    assertEquals(listOf(true, false, 2), listOf(text.startsWith("\n{"), text.endsWith("\n"), text.count { it == '\n' }))
  }
}
